import java.util.List;
import java.util.Map;

/** What one instruction does to an {@link UnreachablePathState}. */
final class UnreachablePathOps {
    private static final int LT = UnreachablePathFact.LT, EQ = UnreachablePathFact.EQ, GT = UnreachablePathFact.GT;
    /** The orders in which a comparison jumps: eq, ne, lt, ge, gt, le. */
    private static final int[] JUMPS = {EQ, LT | GT, LT, EQ | GT, GT, LT | EQ};
    /** An origin: the text asked for its start; its second value is minus the length asked for. */
    private static final int STARTS = 1;

    private UnreachablePathOps() { }

    /** Takes one side of a comparison; false when this state never goes there. */
    static boolean side(UnreachablePathState s, UnreachableClassFile.Insn ins, boolean jump) {
        int op = ins.op();
        if (op == 198 || op == 199) {
            int value = s.pop();
            boolean isNull = (op == 198) == jump;
            char kind = s.fact(value).kind();
            if (kind != '?') return (kind == '0') == isNull;
            s.facts.put(value, isNull ? UnreachablePathFact.NULL : UnreachablePathFact.REF);
            return true;
        }
        if (op == 165 || op == 166) {
            int b = s.pop(), a = s.pop();
            char kindA = s.fact(a).kind(), kindB = s.fact(b).kind();
            boolean same = (op == 165) == jump, known = a == b || kindA == '0' && kindB == '0';
            boolean apart = kindA != '?' && kindB != '?' && (kindA == '0') != (kindB == '0');
            return known ? same : !apart || !same;
        }
        int b = op >= 159 ? s.pop() : s.make(UnreachablePathFact.ints(0, 0)), a = s.pop();
        int wanted = JUMPS[op >= 159 ? op - 159 : op - 153];
        if (!jump) wanted = 7 & ~wanted;
        UnreachablePathState.Sum origin = op < 159 ? s.origins.get(a) : null;
        if (origin != null && origin.op() != STARTS && !compared(s, origin, wanted)) return false;
        if (origin != null && origin.op() == STARTS && (wanted & EQ) == 0) {
            UnreachablePathFact text = s.fact(origin.a());
            s.facts.put(origin.a(), UnreachablePathFact.ref(text.kind() == 's' ? 's' : 'r',
                    (int) Math.max(text.lo(), -origin.b()), text.text()));
        }
        int kept = s.order(a, b) & wanted;
        if (kept == 0) return false;
        if (a != b) s.keep(a, b, kept);
        return true;
    }

    /** The result of a float comparison is -1, 0 or 1, and one of these when either is no number. */
    private static boolean compared(UnreachablePathState s, UnreachablePathState.Sum origin, int wanted) {
        int nan = origin.op() == 149 ? LT : GT;
        int orders = wanted | ((wanted & nan) != 0 ? UnreachablePathFact.NAN : 0);
        UnreachablePathFact a = s.fact(origin.a()), b = s.fact(origin.b());
        int kept = UnreachablePathFact.floatOrders(a, b) & orders;
        if (kept == 0) return false;
        if (origin.a() == origin.b()) return (kept & (EQ | UnreachablePathFact.NAN)) != 0;
        int turned = UnreachablePathState.turned(kept & 7) | kept & UnreachablePathFact.NAN;
        s.facts.put(origin.a(), a.floatWithin(kept, b));
        s.facts.put(origin.b(), b.floatWithin(turned, a));
        return true;
    }

    static void apply(UnreachablePathState s, UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (starts(s, ins, classes)) s.heap.keySet().removeIf(place -> place.of() == 0);
        int op = ins.op(), load = op == 132 ? -1 : UnreachablePathCode.loads(ins);
        int store = op == 132 ? -1 : UnreachablePathCode.stores(ins);
        int[] locals = s.top().locals;
        boolean wide = UnreachablePathCode.wide(op);
        if (load >= 0) {
            s.push(value(s, locals, load));
            if (wide) s.push(value(s, locals, load + 1));
        } else if (store >= 0) {
            if (wide) locals[store + 1] = s.pop();
            locals[store] = s.pop();
        } else if (constant(s, ins) || numbers(s, ins, locals) || UnreachablePathOps.places(s, ins, classes)) {
            return;
        } else if (op >= 89 && op <= 95) {
            rearrange(op, s.top().stack);
        } else if (op >= 182 && op <= 185) {
            call(s, ins);
        } else {
            UnreachablePathCode.require(pops(ins) >= 0, "an instruction with no known size: " + op);
            for (int i = 0; i < pops(ins); i++) s.pop();
            for (int i = 0; i < pushes(ins); i++) s.push(s.make(UnreachablePathFact.ANY));
        }
    }

    /** Whether the instruction may run the first code of another class, which sets static fields. */
    private static boolean starts(UnreachablePathState s, UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        if (op != 178 && op != 179 && op != 184 && op != 187) return false;
        UnreachableClassFile.Cls other = classes.get(ins.owner());
        return other != null && other.bySig().containsKey("<clinit>()V")
                && s.frames.stream().noneMatch(frame -> other.methods().contains(frame.code.method));
    }

    private static int pops(UnreachableClassFile.Insn ins) { return UnreachableVirtualGuardStepper.popCount(ins); }

    private static int pushes(UnreachableClassFile.Insn ins) { return UnreachableVirtualGuardStepper.pushCount(ins); }

    private static int value(UnreachablePathState s, int[] locals, int slot) {
        if (locals[slot] == 0) locals[slot] = s.make(UnreachablePathFact.ANY);
        return locals[slot];
    }

    private static boolean constant(UnreachablePathState s, UnreachableClassFile.Insn ins) {
        int op = ins.op();
        Integer number = UnreachableHierarchy.intConstOf(ins);
        if (number != null) s.push(s.make(UnreachablePathFact.ints(number, number)));
        else if (op == 1) s.push(s.make(UnreachablePathFact.NULL));
        else if (op >= 11 && op <= 13) s.push(s.make(UnreachablePathFact.floats(op - 11, op - 11, false)));
        else if ((op == 18 || op == 19) && ins.aux() == 4) {
            float one = (float) ins.dblVal();
            s.push(s.make(one == one ? UnreachablePathFact.floats(one, one, false) : UnreachablePathFact.ANY));
        } else if ((op == 18 || op == 19) && ins.strConst() != null) {
            s.push(s.make(UnreachablePathFact.ref('s', ins.strConst().length(), ins.strConst())));
        } else if (op == 18 || op == 19) s.push(s.make(UnreachablePathFact.REF));
        else return false;
        return true;
    }

    private static boolean numbers(UnreachablePathState s, UnreachableClassFile.Insn ins, int[] locals) {
        int op = ins.op();
        if (op == 132) {
            UnreachablePathFact old = s.fact(value(s, locals, ins.intVal()));
            long low = old.lo() + ins.aux(), high = old.hi() + ins.aux();
            // a count past 3 stands for every later one, or a loop would meet a new state each time round
            boolean later = old.isConst() && ins.aux() > 0 && low > 3;
            locals[ins.intVal()] = s.make(UnreachablePathFact.ints(low, later ? Integer.MAX_VALUE : high));
        } else if (op == 96 || op == 100 || op == 104 || op == 126) {
            int b = s.pop(), a = s.pop();
            UnreachablePathFact made = UnreachablePathFact.math(op, s.fact(a), s.fact(b));
            s.push(s.make(op == 100 && (s.order(a, b) & EQ) == 0 ? made.without0() : made));
        } else if (op == 98 || op == 102 || op == 106 || op == 110 || op == 134) {
            int b = op == 134 ? 0 : s.pop(), a = s.pop();
            s.push(sum(s, op, a, b));
        } else if (op == 149 || op == 150) {
            int b = s.pop(), a = s.pop(), made = s.make(UnreachablePathFact.ints(-1, 1));
            s.origins.put(made, new UnreachablePathState.Sum(op, a, b));
            s.push(made);
        } else {
            return false;
        }
        return true;
    }

    /** The same sum of the same floats is the same float. */
    private static int sum(UnreachablePathState s, int op, int a, int b) {
        for (Map.Entry<UnreachablePathState.Sum, Integer> old : s.sums.entrySet()) {
            if (old.getKey().op() == op && equal(s, old.getKey().a(), a) && equal(s, old.getKey().b(), b)) {
                return old.getValue();
            }
        }
        UnreachablePathFact one = s.fact(a);
        int made = s.make(op == 134 ? UnreachablePathFact.floats((float) one.lo(), (float) one.hi(), false)
                : UnreachablePathFact.math(op, one, s.fact(b)));
        s.sums.put(new UnreachablePathState.Sum(op, a, b), made);
        return made;
    }

    private static boolean equal(UnreachablePathState s, int a, int b) {
        UnreachablePathFact one = s.fact(a);
        return a == b || a != 0 && b != 0 && one.kind() == 'f' && !one.nan() && one.from() == one.to()
                && one.from() != 0 && one.equals(s.fact(b));
    }

    /** Fields, arrays, and new objects. */
    private static boolean places(UnreachablePathState s, UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        boolean two = op >= 178 && op <= 181 && (ins.desc().equals("J") || ins.desc().equals("D"));
        if ((op == 178 || op == 180) && !two) {
            int of = op == 178 ? 0 : s.pop();
            if (of != 0) s.used(of);
            String field = UnreachablePathCode.field(ins, classes);
            s.push(s.read(new UnreachablePathState.Place(of, field, 0), ins.desc()));
        } else if ((op == 179 || op == 181) && !two) {
            int value = s.pop(), of = op == 179 ? 0 : s.pop();
            if (of != 0) s.used(of);
            s.write(new UnreachablePathState.Place(of, UnreachablePathCode.field(ins, classes), 0), value);
        } else if (op == 46 || op == 48 || op >= 50 && op <= 53) {
            int index = s.pop(), array = s.pop();
            s.used(array);
            s.push(s.read(s.place(array, index), op == 50 ? "L" : op == 48 ? "F" : "I"));
        } else if (op == 79 || op == 81 || op >= 83 && op <= 86) {
            int value = s.pop(), index = s.pop(), array = s.pop();
            s.used(array);
            // a byte, char or short is cut to its size: only what is read back is known
            s.write(s.place(array, index), op >= 84 ? s.make(UnreachablePathFact.ANY) : value);
            if (op >= 84) s.escape(value);
        } else if (op == 187 || op == 188 || op == 189) {
            if (op != 187) s.pop();
            int made = s.make(UnreachablePathFact.REF);
            s.own.add(made);
            s.empty.add(made);
            s.push(made);
        } else if (op == 190) {
            s.used(s.pop());
            s.push(s.make(UnreachablePathFact.ints(0, Integer.MAX_VALUE)));
        } else if (op == 192) {
            return true; // the same object
        } else {
            return false;
        }
        return true;
    }

    private static void call(UnreachablePathState s, UnreachableClassFile.Insn ins) {
        int given = pops(ins);
        List<Integer> stack = s.top().stack;
        List<Integer> values = List.copyOf(stack.subList(stack.size() - given, stack.size()));
        for (int i = 0; i < given; i++) s.pop();
        if (ins.op() != 184) s.used(values.get(0));
        if (!UnreachablePathCode.pure(ins)) {
            for (int value : values) s.escape(value);
            s.clobber();
        }
        for (int i = 0; i < pushes(ins); i++) s.push(s.make(UnreachablePathFact.ANY));
        if (!ins.owner().equals("java/lang/String") || ins.op() != 182) return;
        UnreachablePathFact text = s.fact(values.get(0));
        int made = stack.isEmpty() ? 0 : stack.get(stack.size() - 1);
        if (ins.name().equals("length")) {
            s.facts.put(made, UnreachablePathFact.ints(text.lo(), Integer.MAX_VALUE));
        } else if (ins.name().equals("indexOf") && text.kind() == 's') {
            int most = text.text().length() - (ins.desc().contains("(I") ? 1 : 0);
            s.facts.put(made, UnreachablePathFact.ints(-1, most));
        } else if (ins.name().equals("startsWith") && given == 2 && s.fact(values.get(1)).kind() == 's') {
            s.origins.put(made, new UnreachablePathState.Sum(STARTS, values.get(0),
                    -s.fact(values.get(1)).text().length()));
        }
    }

    private static void rearrange(int op, List<Integer> stack) {
        if (op == 95) {
            stack.add(stack.remove(stack.size() - 2));
            return;
        }
        int moved = op >= 92 ? 2 : 1, below = (op - 89) % 3, from = stack.size() - moved;
        stack.addAll(from - below, List.copyOf(stack.subList(from, stack.size())));
    }
}
