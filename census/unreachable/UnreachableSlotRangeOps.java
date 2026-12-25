/** What one instruction does to the ranges of {@link UnreachableSlotRanges}. */
final class UnreachableSlotRangeOps {
    /** The factor of a start number: {@code x * 16}. */
    static final long UNIT = 16;

    private UnreachableSlotRangeOps() { }

    /** False when the instruction is not known here. */
    static boolean apply(int at, UnreachableClassFile.Insn ins, UnreachableSlotRanges.State s, boolean inLoop) {
        int op = ins.op();
        Integer constant = UnreachableHierarchy.intConstOf(ins);
        Integer load = UnreachableHierarchy.intLoadSlot(ins), store = UnreachableHierarchy.intStoreSlot(ins);
        if (constant != null) {
            s.push(UnreachableSlotRanges.Range.of(constant));
        } else if (load != null) {
            s.push(s.local(load).at(load));
        } else if (store != null) {
            s.store(store, s.pop());
        } else if (op == 132) {
            s.store(ins.intVal(), shift(s.local(ins.intVal()), ins.aux(), ins.aux()));
        } else if (op == 89) {
            UnreachableSlotRanges.Range top = s.pop();
            s.push(top);
            s.push(top);
        } else if (op >= 90 && op <= 95) {
            return rearrange(op, s);
        } else if (op >= 96 && op <= 124 && op != 116 && op % 4 == 0 || op == 126) {
            UnreachableSlotRanges.Range b = s.pop(), a = s.pop();
            s.push(math(at, op, a, b, inLoop, s));
        } else if (op == 116) {
            UnreachableSlotRanges.Range a = s.pop();
            s.push(a.start() == 0 ? UnreachableSlotRanges.Range.between(-a.hi(), -a.lo())
                    : UnreachableSlotRanges.Range.ANY);
        } else if (op == 190) {
            s.pop();
            s.push(UnreachableSlotRanges.Range.between(0, Integer.MAX_VALUE));
        } else {
            return other(ins, s);
        }
        return true;
    }

    private static boolean other(UnreachableClassFile.Insn ins, UnreachableSlotRanges.State s) {
        int op = ins.op();
        int pops = op == 42 ? 0 : UnreachableVirtualGuardStepper.popCount(ins);
        int pushes = UnreachableVirtualGuardStepper.pushCount(ins);
        if (pops < 0 || s.stack.size() < pops) return false;
        for (int i = 0; i < pops; i++) s.pop();
        for (int i = 0; i < pushes; i++) s.push(UnreachableSlotRanges.Range.ANY);
        int slot = otherStoreSlot(ins);
        if (slot >= 0) {
            s.store(slot, UnreachableSlotRanges.Range.ANY);
            if (op == 55 || op == 57 || op >= 63 && op <= 66 || op >= 71 && op <= 74) {
                s.store(slot + 1, UnreachableSlotRanges.Range.ANY);
            }
        }
        return true;
    }

    /** The local a long, float, double or reference store writes, or -1. */
    private static int otherStoreSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op >= 55 && op <= 58) return ins.intVal();
        return op >= 63 && op <= 78 ? (op - 63) % 4 : -1;
    }

    private static boolean rearrange(int op, UnreachableSlotRanges.State s) {
        int moved = op >= 92 && op <= 94 ? 2 : 1, below = op == 95 ? 1 : (op - 89) % 3;
        if (s.stack.size() < moved + below) return false;
        int from = s.stack.size() - moved;
        java.util.List<UnreachableSlotRanges.Range> top =
                new java.util.ArrayList<>(s.stack.subList(from, s.stack.size()));
        if (op == 95) for (int i = 0; i < moved; i++) s.pop();
        s.stack.addAll(from - below, top);
        return true;
    }

    private static UnreachableSlotRanges.Range shift(UnreachableSlotRanges.Range a, long lo, long hi) {
        return a.start() == 0 ? UnreachableSlotRanges.Range.between(a.lo() + lo, a.hi() + hi)
                : UnreachableSlotRanges.Range.from(a.start(), a.lo() + lo, a.hi() + hi);
    }

    private static UnreachableSlotRanges.Range math(int at, int op, UnreachableSlotRanges.Range a,
            UnreachableSlotRanges.Range b, boolean inLoop, UnreachableSlotRanges.State s) {
        UnreachableSlotRanges.Range any = UnreachableSlotRanges.Range.ANY;
        if (op == 96 && b.start() == 0) return shift(a, b.lo(), b.hi());
        if (op == 96) return a.start() == 0 ? shift(b, a.lo(), a.hi()) : any;
        if (op == 100) {
            if (b.start() == 0) return shift(a, -b.hi(), -b.lo());
            return a.start() != b.start() ? any
                    : UnreachableSlotRanges.Range.between(a.lo() - b.hi(), a.hi() - b.lo());
        }
        if (op == 104 && b.isConst(UNIT) && !inLoop && a.lo() != a.hi()) {
            s.usedStart = true;
            return UnreachableSlotRanges.Range.from(insnStart(at), 0, 0);
        }
        if (a.start() != 0 || b.start() != 0) return any;
        if (op == 126) {
            long most = a.lo() >= 0 && b.lo() >= 0 ? Math.min(a.hi(), b.hi())
                    : a.lo() >= 0 ? a.hi() : b.lo() >= 0 ? b.hi() : -1;
            return most < 0 ? any : UnreachableSlotRanges.Range.between(0, most);
        }
        if (op == 104) {
            long[] p = {a.lo() * b.lo(), a.lo() * b.hi(), a.hi() * b.lo(), a.hi() * b.hi()};
            java.util.Arrays.sort(p);
            return UnreachableSlotRanges.Range.between(p[0], p[3]);
        }
        if (b.lo() != b.hi() || b.lo() <= 0) return any;
        long by = b.lo();
        if (op == 108) return UnreachableSlotRanges.Range.between(a.lo() / by, a.hi() / by);
        if (op == 112) {
            return UnreachableSlotRanges.Range.between(a.lo() >= 0 ? 0 : Math.max(a.lo(), 1 - by),
                    a.hi() <= 0 ? 0 : Math.min(a.hi(), by - 1));
        }
        return any;
    }

    private static int insnStart(int at) { return at + 1; }
}
