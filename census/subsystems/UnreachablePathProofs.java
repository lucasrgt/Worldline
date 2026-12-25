import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Follows every way through one method with values that stand for all numbers and objects, and reports the
 * comparisons whose other side no way takes. Parameters, fields and the answers of calls may be anything, but
 * the same local or field read twice, with no unknown code between, is the same value. So a question asked
 * again has the answer it had. Short methods that a call can only mean are followed too. Where too many ways
 * meet, first the orders of pairs and the float ranges are given up, then one that knows nothing stands for all.
 *
 * <p>The game changes these fields from one thread; a field that another thread writes between two reads is
 * outside this rule, as it is outside the game.
 */
final class UnreachablePathProofs {
    private static final int STEP_LIMIT = 400_000, BLUR_LIMIT = 96, SHORT_LIMIT = 800, DEEPEST = 3;
    /** A second look at a short method whose states were too many: more states, fewer steps. */
    private static final int LONG_LIMIT = 4000, LONG_STEPS = 120_000, SHORT_METHOD = 350;

    private final Map<String, UnreachableClassFile.Cls> classes;
    private final Map<UnreachableClassFile.Mth, UnreachablePathCode> codes;
    private final Map<List<Object>, Set<String>> seen = new HashMap<>();
    private final Deque<UnreachablePathState> work = new ArrayDeque<>();
    private final UnreachablePathCode start;
    private final boolean follow;
    private final int stateLimit, stepLimit;
    private boolean gaveUp;
    /** Per comparison: bit 1 = some way falls through, bit 2 = some way jumps. */
    private final int[] sides;

    private UnreachablePathProofs(UnreachablePathCode start, Map<String, UnreachableClassFile.Cls> classes,
            Map<UnreachableClassFile.Mth, UnreachablePathCode> codes, boolean follow, int stateLimit, int stepLimit) {
        this.start = start;
        this.classes = classes;
        this.codes = codes;
        this.follow = follow;
        this.stateLimit = stateLimit;
        this.stepLimit = stepLimit;
        this.sides = new int[start.insns.size()];
    }

    /** Dead sides by instruction index: true when the comparison always jumps. */
    static Map<Integer, Boolean> analyze(UnreachableClassFile.Mth method,
            Map<String, UnreachableClassFile.Cls> classes, Map<UnreachableClassFile.Mth, UnreachablePathCode> codes) {
        boolean asks = false;
        for (UnreachableClassFile.Insn ins : method.insns()) {
            if (UnreachablePathCode.unknown(ins)) return Map.of();
            asks |= UnreachableClassFile.branchOutcomes(ins) == 2;
        }
        if (!asks) return Map.of();
        UnreachablePathCode code = codes.computeIfAbsent(method, m -> new UnreachablePathCode(m, classes));
        int size = method.insns().size(), states = size > 450 ? BLUR_LIMIT : SHORT_LIMIT;
        UnreachablePathProofs first = new UnreachablePathProofs(code, classes, codes, false, states, STEP_LIMIT);
        Map<Integer, Boolean> out = new LinkedHashMap<>(first.run());
        if (size <= 1200) {
            new UnreachablePathProofs(code, classes, codes, true, states, STEP_LIMIT).run().forEach(out::putIfAbsent);
        }
        if (first.gaveUp && size <= SHORT_METHOD) {
            new UnreachablePathProofs(code, classes, codes, false, LONG_LIMIT, LONG_STEPS).run()
                    .forEach(out::putIfAbsent);
        }
        return out;
    }

    private Map<Integer, Boolean> run() {
        UnreachablePathState first = new UnreachablePathState();
        UnreachablePathState.Frame frame = new UnreachablePathState.Frame(start);
        first.frames.add(frame);
        int given = UnreachablePathCode.arguments(start.method);
        boolean self = (start.method.access() & UnreachableClassFile.ACC_STATIC) == 0;
        for (int i = 0; i < given; i++) {
            frame.locals[i] = first.make(i == 0 && self ? UnreachablePathFact.REF : UnreachablePathFact.ANY);
        }
        work.push(first);
        int steps = 0;
        while (!work.isEmpty()) {
            UnreachablePathState s = work.pop();
            while (s != null && fresh(s)) {
                if (++steps > stepLimit) return Map.of();
                s = step(s);
            }
        }
        Map<Integer, Boolean> guards = new LinkedHashMap<>();
        for (int i = 0; i < sides.length; i++) if (sides[i] == 1 || sides[i] == 2) guards.put(i, sides[i] == 2);
        return guards;
    }

    /** False when a state like this one was here before. */
    private boolean fresh(UnreachablePathState s) {
        UnreachablePathState.Frame top = s.top();
        if (!top.code.meetings.contains(top.at)) return true;
        List<Object> point = new java.util.ArrayList<>();
        for (UnreachablePathState.Frame frame : s.frames) {
            point.add(frame.code);
            point.add(frame.at);
        }
        Set<String> here = seen.computeIfAbsent(point, k -> new HashSet<>());
        if (here.contains("all")) return false;
        if (here.size() > BLUR_LIMIT) {
            gaveUp = true;
            s.blur(stateLimit != LONG_LIMIT || here.size() > stateLimit - BLUR_LIMIT);
        }
        boolean added = here.add(s.tidy(start.marks, start.floatMarks));
        if (added && here.size() > stateLimit) {
            s.forget();
            here.add("all");
        }
        return added;
    }

    private UnreachablePathState step(UnreachablePathState s) {
        UnreachablePathState.Frame top = s.top();
        UnreachableClassFile.Insn ins = top.code.insns.get(top.at);
        int op = ins.op();
        catches(s);
        if (op >= 153 && op <= 166 || op == 198 || op == 199) return compare(s, top, ins);
        if (op == 170 || op == 171) {
            s.pop();
            for (int pc : ins.branchTargets()) {
                UnreachablePathState next = s.copy();
                next.top().at = top.code.index.get(pc);
                work.push(next);
            }
            return null;
        }
        if (op == 167 || op == 200) {
            top.at = top.code.index.get(ins.branchTargets()[0]);
            return s;
        }
        if (op == 191) return null;
        if (op >= 172 && op <= 177) return leave(s, top, op);
        if (op >= 182 && op <= 185 && follow && s.frames.size() < DEEPEST && !UnreachablePathCode.pure(ins)) {
            UnreachableClassFile.Mth method = UnreachablePathCode.called(ins, classes);
            if (method != null) return enter(s, top, method);
        }
        top.at++;
        UnreachablePathOps.apply(s, ins, classes);
        return s;
    }

    private UnreachablePathState leave(UnreachablePathState s, UnreachablePathState.Frame top, int op) {
        if (s.frames.size() == 1) return null;
        int size = top.stack.size(), values = op == 177 ? 0 : op == 173 || op == 175 ? 2 : 1;
        List<Integer> answer = List.copyOf(top.stack.subList(size - values, size));
        s.frames.remove(s.frames.size() - 1);
        s.top().stack.addAll(answer);
        return s;
    }

    /** The caller stands after its call while the called method runs. */
    private UnreachablePathState enter(UnreachablePathState s, UnreachablePathState.Frame top,
            UnreachableClassFile.Mth method) {
        UnreachablePathCode code = codes.computeIfAbsent(method, m -> new UnreachablePathCode(m, classes));
        UnreachablePathState.Frame frame = new UnreachablePathState.Frame(code);
        for (int i = UnreachablePathCode.arguments(method) - 1; i >= 0; i--) frame.locals[i] = s.pop();
        if ((method.access() & UnreachableClassFile.ACC_STATIC) == 0) s.used(frame.locals[0]);
        top.at++;
        s.frames.add(frame);
        return s;
    }

    /** What a handler of the method asked about would find: the locals as they are, and any field changed. */
    private void catches(UnreachablePathState s) {
        UnreachablePathState.Frame bottom = s.frames.get(0);
        if (bottom.code.method.handlers().isEmpty()) return;
        int at = s.frames.size() > 1 ? bottom.at - 1 : bottom.at, pc = bottom.code.insns.get(at).pc();
        for (UnreachableClassFile.ExEntry ex : bottom.code.method.handlers()) {
            if (pc < ex.startPc() || pc >= ex.endPc()) continue;
            UnreachablePathState caught = s.copy();
            while (caught.frames.size() > 1) caught.frames.remove(caught.frames.size() - 1);
            caught.heap.clear();
            caught.empty.clear();
            caught.own.clear();
            caught.top().stack.clear();
            caught.push(caught.make(UnreachablePathFact.REF));
            caught.top().at = bottom.code.index.get(ex.handlerPc());
            work.push(caught);
        }
    }

    private UnreachablePathState compare(UnreachablePathState s, UnreachablePathState.Frame top,
            UnreachableClassFile.Insn ins) {
        int at = top.at, jump = top.code.index.get(ins.branchTargets()[0]);
        UnreachablePathState other = s.copy();
        boolean falls = UnreachablePathOps.side(s, ins, false), jumps = UnreachablePathOps.side(other, ins, true);
        if (s.frames.size() == 1) sides[at] |= (falls ? 1 : 0) | (jumps ? 2 : 0);
        top.at = at + 1;
        other.top().at = jump;
        if (!falls) return jumps ? other : null;
        if (jumps) work.push(other);
        return s;
    }
}
