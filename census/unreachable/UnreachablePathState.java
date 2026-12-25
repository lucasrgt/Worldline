import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * One way to stand before an instruction: which locals, stack places, fields and array places hold the same
 * value, what is known of each value, and how pairs of numbers compare. Values are numbers above 0 that
 * mean nothing by themselves; 0 is a local nobody reads again.
 */
final class UnreachablePathState {
    /** One running method: the one asked about, or a short one it calls. */
    static final class Frame {
        final UnreachablePathCode code;
        final int[] locals;
        final List<Integer> stack = new ArrayList<>();
        int at;

        Frame(UnreachablePathCode code) {
            this.code = code;
            this.locals = new int[code.slots];
        }

        Frame copy() {
            Frame copy = new Frame(code);
            System.arraycopy(locals, 0, copy.locals, 0, locals.length);
            copy.stack.addAll(stack);
            copy.at = at;
            return copy;
        }
    }

    private static final int PLACES = 200;

    /** A field of a value, a static field (of 0), or a place of an array. */
    record Place(int of, String name, int index) { }

    record Sum(int op, int a, int b) { }

    final List<Frame> frames = new ArrayList<>();
    final Map<Integer, UnreachablePathFact> facts = new HashMap<>();
    final Map<Place, Integer> heap = new HashMap<>();
    /** Sums of floats since the last meeting of two ways. */
    final Map<Sum, Integer> sums = new HashMap<>();
    /** The orders a pair can have, the smaller value first. */
    final Map<List<Integer>, Integer> orders = new HashMap<>();
    /** What a number just made tells: the result of a float comparison, or of asking a text for its start. */
    final Map<Integer, Sum> origins = new HashMap<>();
    /** Objects made here that nothing else has seen, and those of them whose unset places are still empty. */
    final Set<Integer> own = new HashSet<>(), empty = new HashSet<>();
    private int last;

    Frame top() { return frames.get(frames.size() - 1); }

    UnreachablePathState copy() {
        UnreachablePathState copy = new UnreachablePathState();
        for (Frame frame : frames) copy.frames.add(frame.copy());
        copy.facts.putAll(facts);
        copy.heap.putAll(heap);
        copy.sums.putAll(sums);
        copy.orders.putAll(orders);
        copy.origins.putAll(origins);
        copy.own.addAll(own);
        copy.empty.addAll(empty);
        copy.last = last;
        return copy;
    }

    int make(UnreachablePathFact fact) {
        last++;
        if (fact != UnreachablePathFact.ANY) facts.put(last, fact);
        return last;
    }

    UnreachablePathFact fact(int value) { return facts.getOrDefault(value, UnreachablePathFact.ANY); }

    void push(int value) { top().stack.add(value); }

    int pop() { return top().stack.remove(top().stack.size() - 1); }

    int order(int a, int b) {
        if (a == b) return UnreachablePathFact.EQ;
        int known = orders.getOrDefault(List.of(Math.min(a, b), Math.max(a, b)), 7);
        if (a > b) known = turned(known);
        return known & UnreachablePathFact.orders(fact(a), fact(b));
    }

    static int turned(int orders) { return orders & 2 | (orders & 1) << 2 | orders >> 2 & 1; }

    /** Keeps only these orders of two different numbers. */
    void keep(int a, int b, int kept) {
        UnreachablePathFact before = fact(a), other = fact(b);
        facts.put(a, before.within(kept, other));
        facts.put(b, other.within(turned(kept), before));
        if (!before.isConst() && !other.isConst()) {
            orders.put(List.of(Math.min(a, b), Math.max(a, b)), a < b ? kept : turned(kept));
        }
    }

    /** A use that would have thrown on null: from here on the value is not null. */
    void used(int value) {
        if (fact(value).kind() == '?') facts.put(value, UnreachablePathFact.REF);
    }

    /** Something else may hold the value now, and change what is in it. */
    void escape(int value) {
        own.remove(value);
        empty.remove(value);
    }

    /** Code from elsewhere ran: only the objects nobody else knows are as they were. */
    void clobber() { heap.keySet().removeIf(place -> !own.contains(place.of())); }

    int read(Place place, String desc) {
        Integer known = heap.get(place);
        if (known != null) return known;
        boolean ref = desc.startsWith("L") || desc.startsWith("[");
        int made = make(!empty.contains(place.of()) || place.name().equals("[") && place.index() < 0
                ? UnreachablePathFact.ANY : ref ? UnreachablePathFact.NULL
                : desc.equals("F") ? UnreachablePathFact.floats(0, 0, false) : UnreachablePathFact.ints(0, 0));
        heap.put(place, made);
        return made;
    }

    void write(Place place, int value) {
        boolean array = place.name().equals("[");
        heap.keySet().removeIf(old -> old.name().equals(place.name()) && !apart(old, place, array));
        if (array && place.index() < 0) empty.remove(place.of());
        escape(value);
        heap.put(place, value);
    }

    /** Two places that cannot be one: of an object made here and another, or two fixed places of one array. */
    private boolean apart(Place a, Place b, boolean array) {
        if (a.of() != b.of()) return own.contains(a.of()) || own.contains(b.of());
        return array && a.index() >= 0 && b.index() >= 0 && a.index() != b.index();
    }

    /** The place of an array: by its number when that is fixed and small, else by the value that names it. */
    Place place(int array, int index) {
        UnreachablePathFact at = fact(index);
        return new Place(array, "[", at.isConst() && at.lo() >= 0 && at.lo() < 1 << 20 ? (int) at.lo() : -index);
    }

    /**
     * This state with its values numbered in the order they are met, and without what nothing here can reach;
     * the text names it.
     */
    String tidy(TreeSet<Long> marks, TreeSet<Float> floatMarks) {
        if (heap.size() > PLACES) { // a loop that builds a longer list each time round
            heap.clear();
            own.clear();
            empty.clear();
        }
        Map<Integer, Integer> names = new LinkedHashMap<>();
        StringBuilder text = new StringBuilder();
        for (Frame frame : frames) {
            text.append(frame.at).append(':');
            boolean[] live = frame.code.live[Math.min(frame.at, frame.code.live.length - 1)];
            for (int i = 0; i < frame.locals.length; i++) {
                if (!live[i]) frame.locals[i] = 0;
                text.append(rename(names, frame.locals, i)).append(',');
            }
            for (int i = 0; i < frame.stack.size(); i++) {
                int named = name(names, frame.stack.get(i));
                frame.stack.set(i, named);
                text.append(named).append(';');
            }
        }
        Map<Place, Integer> kept = new HashMap<>();
        TreeMap<String, Place> open = new TreeMap<>();
        for (boolean more = true; more; ) {
            open.clear();
            for (Place place : heap.keySet()) {
                boolean known = place.of() == 0 || names.containsKey(place.of());
                known &= place.index() >= 0 || names.containsKey(-place.index());
                if (known && !kept.containsKey(place) && readLater(place)) {
                    open.put(names.getOrDefault(place.of(), 0) + place.name() + "@" + (place.index() >= 0
                            ? place.index() : -names.get(-place.index())), place);
                }
            }
            more = !open.isEmpty();
            for (Map.Entry<String, Place> each : open.entrySet()) {
                int value = name(names, heap.get(each.getValue()));
                kept.put(each.getValue(), value);
                text.append(each.getKey()).append('=').append(value).append(' ');
            }
        }
        for (Place place : heap.keySet()) if (!kept.containsKey(place)) empty.remove(place.of());
        renumber(names, kept, marks, floatMarks, text);
        return text.toString();
    }

    private boolean readLater(Place place) {
        if (frames.size() > 1 || own.contains(place.of())) return true;
        Frame top = top();
        return top.code.reads.get(Math.min(top.at, top.code.reads.size() - 1)).contains(place.name());
    }

    private int rename(Map<Integer, Integer> names, int[] locals, int i) {
        return locals[i] = locals[i] == 0 ? 0 : name(names, locals[i]);
    }

    private static int name(Map<Integer, Integer> names, int value) {
        return names.computeIfAbsent(value, k -> names.size() + 1);
    }

    private void renumber(Map<Integer, Integer> names, Map<Place, Integer> kept, TreeSet<Long> marks,
            TreeSet<Float> floatMarks, StringBuilder text) {
        Map<Integer, UnreachablePathFact> oldFacts = new HashMap<>(facts);
        facts.clear();
        TreeMap<Integer, String> lines = new TreeMap<>();
        Set<Integer> oldOwn = new HashSet<>(own), oldEmpty = new HashSet<>(empty);
        own.clear();
        empty.clear();
        for (Map.Entry<Integer, Integer> each : names.entrySet()) {
            UnreachablePathFact fact = oldFacts.get(each.getKey());
            if (fact != null) {
                fact = fact.rounded(marks, floatMarks);
                facts.put(each.getValue(), fact);
            }
            boolean mine = oldOwn.contains(each.getKey()), bare = oldEmpty.contains(each.getKey());
            if (mine) own.add(each.getValue());
            if (bare) empty.add(each.getValue());
            lines.put(each.getValue(), fact + (mine ? "o" : "") + (bare ? "e" : ""));
        }
        text.append(lines);
        Map<Place, Integer> places = new HashMap<>();
        kept.forEach((place, value) -> places.put(new Place(names.getOrDefault(place.of(), 0), place.name(),
                place.index() >= 0 ? place.index() : -names.get(-place.index())), value));
        heap.clear();
        heap.putAll(places);
        TreeSet<String> rest = new TreeSet<>();
        Map<List<Integer>, Integer> oldOrders = new HashMap<>(orders);
        orders.clear();
        oldOrders.forEach((pair, mask) -> {
            Integer a = names.get(pair.get(0)), b = names.get(pair.get(1));
            if (a == null || b == null) return;
            int turned = a < b ? mask : turned(mask);
            orders.put(List.of(Math.min(a, b), Math.max(a, b)), turned);
            rest.add(Math.min(a, b) + "?" + Math.max(a, b) + "=" + turned);
        });
        sums.clear();
        origins.clear();
        text.append(rest);
        last = names.size();
    }

    /** Gives up what tells the most states apart and proves the least: how pairs compare, and float ranges. */
    void blur(boolean floats) {
        orders.clear();
        if (floats) facts.values().removeIf(fact -> fact.kind() == 'f');
    }

    /** The same places with nothing known of any value: what stands for all states when there are too many. */
    void forget() {
        facts.clear();
        heap.clear();
        sums.clear();
        orders.clear();
        origins.clear();
        own.clear();
        empty.clear();
        for (Frame frame : frames) {
            for (int i = 0; i < frame.locals.length; i++) {
                frame.locals[i] = frame.locals[i] == 0 ? 0 : make(UnreachablePathFact.ANY);
            }
            for (int i = 0; i < frame.stack.size(); i++) frame.stack.set(i, make(UnreachablePathFact.ANY));
        }
    }
}
