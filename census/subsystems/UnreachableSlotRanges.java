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
 * Whole-method integer ranges: runs one method over intervals instead of numbers, until nothing changes,
 * and reports each comparison whose other side no state can take. Values may be counted from an unknown
 * start ({@code x * 16}), so {@code for (i = x * 16 + 15; i >= x * 16; --i)} gives {@code i - x * 16} the
 * range 0 to 15. States that differ in a local that only holds 0 or 1 are kept apart. Anything the method
 * does not compute itself (parameters, fields, arrays, calls) may be any number.
 */
final class UnreachableSlotRanges {
    private static final int STEP_LIMIT = 60_000;
    private static final int STATE_LIMIT = 64;
    private static final int JOINS_BEFORE_JUMP = 3;

    private final UnreachableClassFile.Mth method;
    private final List<UnreachableClassFile.Insn> insns;
    private final Map<Integer, Integer> index = new HashMap<>();
    private final Set<Integer> loopHeads = new HashSet<>();
    private final Set<Integer> flags = new TreeSet<>();
    private final TreeSet<Long> steps = new TreeSet<>();
    private final List<Map<String, State>> states = new ArrayList<>();
    private final TreeMap<Integer, Set<String>> work = new TreeMap<>();
    /** Per comparison: bit 1 = some state falls through, bit 2 = some state jumps. */
    private final int[] sides;
    private boolean fromStart, tooMany;

    private UnreachableSlotRanges(UnreachableClassFile.Mth method) {
        this.method = method;
        this.insns = method.insns();
        this.sides = new int[insns.size()];
    }

    /** Dead sides by instruction index: true when the comparison always jumps. */
    record Result(Map<Integer, Boolean> guards, boolean fromStart) {
        static final Result NONE = new Result(Map.of(), false);
    }

    static Result analyze(UnreachableClassFile.Mth method) {
        if (method.insns().isEmpty()) return Result.NONE;
        for (UnreachableClassFile.Insn ins : method.insns()) {
            int op = ins.op();
            if (op == 168 || op == 169 || op == 196 || op == 201) return Result.NONE;
        }
        return new UnreachableSlotRanges(method).run();
    }

    private Result run() {
        for (int i = 0; i < insns.size(); i++) {
            index.put(insns.get(i).pc(), i);
            states.add(new HashMap<>());
        }
        prepare();
        State first = new State();
        merge(0, first);
        int count = 0;
        while (!work.isEmpty()) {
            Map.Entry<Integer, Set<String>> next = work.pollFirstEntry();
            for (String key : next.getValue()) {
                if (++count > STEP_LIMIT || tooMany
                        || !step(next.getKey(), states.get(next.getKey()).get(key).copy())) {
                    return Result.NONE;
                }
            }
        }
        if (tooMany) return Result.NONE;
        Map<Integer, Boolean> guards = new LinkedHashMap<>();
        for (int i = 0; i < sides.length; i++) if (sides[i] == 1 || sides[i] == 2) guards.put(i, sides[i] == 2);
        return new Result(guards, fromStart);
    }

    private void prepare() {
        Set<Integer> zero = new HashSet<>(), one = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.branchTargets() != null) {
                for (int pc : ins.branchTargets()) if (pc <= ins.pc()) loopHeads.add(index.get(pc));
            }
            Integer constant = UnreachableHierarchy.intConstOf(ins);
            if (constant != null) for (int near = -1; near <= 1; near++) steps.add((long) constant + near);
            Integer slot = i > 0 ? UnreachableHierarchy.intStoreSlot(ins) : null;
            Integer stored = slot == null ? null : UnreachableHierarchy.intConstOf(insns.get(i - 1));
            if (stored != null && stored == 0) zero.add(slot);
            if (stored != null && stored == 1) one.add(slot);
        }
        steps.addAll(List.of(-1L, 0L, 1L));
        zero.retainAll(one);
        flags.addAll(zero);
    }

    /** Runs one instruction; false when the method is beyond this rule. */
    private boolean step(int at, State s) {
        UnreachableClassFile.Insn ins = insns.get(at);
        int op = ins.op();
        for (UnreachableClassFile.ExEntry ex : method.handlers()) {
            if (ins.pc() < ex.startPc() || ins.pc() >= ex.endPc()) continue;
            State caught = s.copy();
            caught.stack.clear();
            caught.push(Range.ANY);
            merge(index.get(ex.handlerPc()), caught);
        }
        if (op >= 153 && op <= 166 || op == 198 || op == 199) return compare(at, ins, s);
        if (op == 170 || op == 171) {
            s.pop();
            for (int pc : ins.branchTargets()) merge(index.get(pc), s.copy());
            return true;
        }
        if (op == 167 || op == 200) {
            merge(index.get(ins.branchTargets()[0]), s);
            return true;
        }
        if (op >= 172 && op <= 177 || op == 191) return true;
        if (!UnreachableSlotRangeOps.apply(at, ins, s, inLoop(at))) return false;
        fromStart |= s.usedStart;
        merge(at + 1, s);
        return true;
    }

    private boolean inLoop(int at) {
        for (int i = at; i < insns.size(); i++) {
            int[] targets = insns.get(i).branchTargets();
            if (targets != null) for (int pc : targets) if (pc <= insns.get(at).pc()) return true;
        }
        for (UnreachableClassFile.ExEntry ex : method.handlers()) {
            if (ex.handlerPc() <= insns.get(at).pc()) return true;
        }
        return false;
    }

    private boolean compare(int at, UnreachableClassFile.Insn ins, State s) {
        int op = ins.op(), jump = index.get(ins.branchTargets()[0]);
        if (op >= 165) {
            s.pop();
            if (op <= 166) s.pop();
            sides[at] = 3;
            merge(at + 1, s.copy());
            merge(jump, s);
            return true;
        }
        Range b = op >= 159 ? s.pop() : Range.of(0), a = s.pop();
        int kind = op >= 159 ? op - 159 : op - 153;
        for (int side = 1; side <= 2; side++) {
            // kinds come in pairs: eq/ne, lt/ge, gt/le
            Range[] kept = Range.where(side == 2 ? kind : kind ^ 1, a, b);
            if (kept == null) continue;
            sides[at] |= side;
            State next = s.copy();
            next.refine(a, kept[0]);
            next.refine(b, kept[1]);
            merge(side == 2 ? jump : at + 1, next);
        }
        return true;
    }

    private void merge(int at, State s) {
        StringBuilder name = new StringBuilder();
        for (int slot : flags) {
            Range r = s.local(slot);
            name.append(r.isConst(0) ? '0' : r.isConst(1) ? '1' : '-');
        }
        String key = name.toString();
        Map<String, State> here = states.get(at);
        if (here.size() >= STATE_LIMIT && !here.containsKey(key)) {
            tooMany = true;
            return;
        }
        State old = here.get(key);
        if (old == null) {
            here.put(key, s);
        } else if (!old.join(s, loopHeads.contains(at) && ++old.joins > JOINS_BEFORE_JUMP ? steps : null)) {
            return;
        }
        work.computeIfAbsent(at, k -> new TreeSet<>()).add(key);
    }

    /** The ranges of the locals and of the operand stack before one instruction. */
    static final class State {
        final Map<Integer, Range> locals = new HashMap<>();
        final List<Range> stack = new ArrayList<>();
        int joins;
        boolean usedStart;

        State copy() {
            State copy = new State();
            copy.locals.putAll(locals);
            copy.stack.addAll(stack);
            return copy;
        }

        Range local(int slot) { return locals.getOrDefault(slot, Range.ANY); }

        void push(Range r) { stack.add(r); }

        Range pop() { return stack.remove(stack.size() - 1); }

        void store(int slot, Range r) {
            stack.replaceAll(x -> x.slot() == slot ? x.at(-1) : x);
            locals.put(slot, r.at(-1));
        }

        void refine(Range before, Range after) {
            if (before.slot() < 0) return;
            locals.put(before.slot(), after.at(-1));
            stack.replaceAll(x -> x.slot() == before.slot() ? after : x);
        }

        boolean join(State other, TreeSet<Long> steps) {
            boolean changed = false;
            for (Integer slot : List.copyOf(locals.keySet())) {
                Range old = locals.get(slot), now = old.join(other.local(slot), steps);
                if (!now.equals(old)) { locals.put(slot, now); changed = true; }
            }
            for (int i = 0; i < stack.size(); i++) {
                Range old = stack.get(i), now = old.join(other.stack.get(i), steps);
                if (!now.equals(old)) { stack.set(i, now); changed = true; }
            }
            return changed;
        }
    }

    /**
     * Numbers from {@code lo} to {@code hi}, counted from the unknown start number {@code start} (0 = from
     * zero), without zero when {@code notZero}; {@code slot} is the local a stack value was read from.
     */
    record Range(int start, long lo, long hi, boolean notZero, int slot) {
        static final long FAR = 1L << 40;
        static final Range ANY = new Range(0, Integer.MIN_VALUE, Integer.MAX_VALUE, false, -1);

        static Range of(long value) { return between(value, value); }

        static Range between(long lo, long hi) {
            return lo < Integer.MIN_VALUE || hi > Integer.MAX_VALUE ? ANY : new Range(0, lo, hi, false, -1);
        }

        /** A number counted from a start; only the first few steps around it are known not to overflow. */
        static Range from(int start, long lo, long hi) {
            return lo < -UnreachableSlotRangeOps.UNIT || hi >= 2 * UnreachableSlotRangeOps.UNIT ? ANY
                    : new Range(start, lo, hi, false, -1);
        }

        boolean isConst(long value) { return start == 0 && lo == value && hi == value; }

        Range at(int newSlot) { return new Range(start, lo, hi, notZero, newSlot); }

        Range join(Range other, TreeSet<Long> steps) {
            int kept = slot == other.slot ? slot : -1;
            if (start != other.start) return ANY.at(kept);
            long low = Math.min(lo, other.lo), high = Math.max(hi, other.hi);
            if (steps != null && low < lo) low = steps.floor(low) == null ? floorOf(start) : steps.floor(low);
            if (steps != null && high > hi)
                high = steps.ceiling(high) == null ? -floorOf(start) - 1 : steps.ceiling(high);
            if (start == 0) { low = Math.max(low, Integer.MIN_VALUE); high = Math.min(high, Integer.MAX_VALUE); }
            return new Range(start, low, high, avoidsZero() && other.avoidsZero(), kept);
        }

        private static long floorOf(int start) { return start == 0 ? Integer.MIN_VALUE : -FAR; }

        private boolean avoidsZero() { return notZero || start == 0 && (lo > 0 || hi < 0); }

        /** Both values where {@code a kind b} holds (0 eq, 1 ne, 2 lt, 3 ge, 4 gt, 5 le), null when never. */
        static Range[] where(int kind, Range a, Range b) {
            if (a.start != b.start) return new Range[] {a, b};
            if (kind == 4 || kind == 5) {
                Range[] turned = where(kind == 4 ? 2 : 3, b, a);
                if (kind == 5) turned = whereAtMost(a, b);
                return turned == null ? null : kind == 5 ? turned : new Range[] {turned[1], turned[0]};
            }
            if (kind == 2) return cut(a, a.lo, Math.min(a.hi, b.hi - 1), b, Math.max(b.lo, a.lo + 1), b.hi);
            if (kind == 3) return cut(a, Math.max(a.lo, b.lo), a.hi, b, b.lo, Math.min(b.hi, a.hi));
            if (kind == 0) {
                if (a.notZero && b.isConst(0) || b.notZero && a.isConst(0)) return null;
                long lo = Math.max(a.lo, b.lo), hi = Math.min(a.hi, b.hi);
                return cut(a, lo, hi, b, lo, hi);
            }
            if (a.lo == a.hi && b.lo == b.hi && a.lo == b.lo) return null;
            return new Range[] {a.without(b), b.without(a)};
        }

        private static Range[] whereAtMost(Range a, Range b) {
            return cut(a, a.lo, Math.min(a.hi, b.hi), b, Math.max(b.lo, a.lo), b.hi);
        }

        private Range without(Range other) {
            if (other.lo != other.hi) return this;
            long low = lo == other.lo ? lo + 1 : lo, high = hi == other.lo ? hi - 1 : hi;
            return new Range(start, low, high, notZero || other.isConst(0), slot);
        }

        private static Range[] cut(Range a, long alo, long ahi, Range b, long blo, long bhi) {
            if (alo > ahi || blo > bhi) return null;
            return new Range[] {new Range(a.start, alo, ahi, a.notZero, a.slot),
                    new Range(b.start, blo, bhi, b.notZero, b.slot)};
        }
    }
}
