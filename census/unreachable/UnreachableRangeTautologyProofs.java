import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural proof for sequential single-slot integer-range tautologies: when a
 * fallthrough edge from {@code iload s [push C1] br1} narrows local {@code s} to {@code [lo, hi]}
 * and the immediately following comparison on the same local {@code s} (with no intervening branch
 * target) is always true or always false across every 32-bit integer in {@code [lo, hi]}, the
 * second branch is provably one-sided (e.g. {@code x >= 0 || x < 128} compiles to
 * {@code iload x; ifge T; iload x; sipush 128; if_icmpge E}).
 */
final class UnreachableRangeTautologyProofs {
    private UnreachableRangeTautologyProofs() { }

    static void findAll(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        for (int i = 1; i + 2 < n; i++) {
            Cmp first = matchCmp(insns, i, targets);
            if (first == null) continue;
            long[] range = fallthroughInterval(first.op, first.rhs);
            if (range == null) continue;
            int nextStart = i + 1;
            if (targets.contains(insns.get(nextStart).pc())) continue;
            Cmp second = matchCmpStartingAt(insns, nextStart, targets);
            if (second == null || second.slot != first.slot) continue;
            Boolean alwaysTaken = evalConstant(second.op, range[0], range[1], second.rhs);
            if (alwaysTaken == null) continue;
            String detail = "seq-slot" + first.slot + "in[" + range[0] + "," + range[1] + "]";
            out.putIfAbsent(second.brIdx,
                    new UnreachableCfg.GuardReason("int-range", detail, alwaysTaken));
        }
    }

    private static Cmp matchCmp(List<UnreachableClassFile.Insn> insns, int brIdx,
            Set<Integer> targets) {
        UnreachableClassFile.Insn br = insns.get(brIdx);
        int op = br.op();
        if (op >= 153 && op <= 158) {
            if (targets.contains(br.pc())) return null;
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(brIdx - 1));
            return slot == null ? null : new Cmp(slot, op, 0L, brIdx);
        }
        if (op >= 159 && op <= 164 && brIdx >= 2) {
            if (targets.contains(br.pc()) || targets.contains(insns.get(brIdx - 1).pc())) {
                return null;
            }
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(brIdx - 2));
            Integer rhs = UnreachableHierarchy.intConstOf(insns.get(brIdx - 1));
            return (slot == null || rhs == null) ? null : new Cmp(slot, op, rhs.longValue(), brIdx);
        }
        return null;
    }

    private static Cmp matchCmpStartingAt(List<UnreachableClassFile.Insn> insns, int start,
            Set<Integer> targets) {
        int n = insns.size();
        Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(start));
        if (slot == null) return null;
        if (start + 1 < n) {
            UnreachableClassFile.Insn b1 = insns.get(start + 1);
            if (b1.op() >= 153 && b1.op() <= 158 && !targets.contains(b1.pc())) {
                return new Cmp(slot, b1.op(), 0L, start + 1);
            }
        }
        if (start + 2 < n && !targets.contains(insns.get(start + 1).pc())
                && !targets.contains(insns.get(start + 2).pc())) {
            Integer rhs = UnreachableHierarchy.intConstOf(insns.get(start + 1));
            int op = insns.get(start + 2).op();
            if (rhs != null && op >= 159 && op <= 164) {
                return new Cmp(slot, op, rhs.longValue(), start + 2);
            }
        }
        return null;
    }

    /** Returns inclusive [lo, hi] satisfied by local s when branch (op, rhs) is NOT taken. */
    private static long[] fallthroughInterval(int op, long c) {
        long min = Integer.MIN_VALUE, max = Integer.MAX_VALUE;
        return switch (op) {
            case 154, 160 -> new long[] { c, c };                                  // != -> ==
            case 155, 161 -> new long[] { c, max };                                // <  -> >=
            case 156, 162 -> c > min ? new long[] { min, c - 1 } : null;           // >= -> <
            case 157, 163 -> new long[] { min, c };                                // >  -> <=
            case 158, 164 -> c < max ? new long[] { c + 1, max } : null;           // <= -> >
            default -> null;
        };
    }

    /** Returns TRUE if branch always taken on [lo, hi], FALSE if never taken, null if mixed. */
    private static Boolean evalConstant(int op, long lo, long hi, long c) {
        return switch (op) {
            case 153, 159 -> (lo == c && hi == c) ? Boolean.TRUE
                    : ((hi < c || lo > c) ? Boolean.FALSE : null);                 // ==
            case 154, 160 -> (hi < c || lo > c) ? Boolean.TRUE
                    : ((lo == c && hi == c) ? Boolean.FALSE : null);               // !=
            case 155, 161 -> hi < c ? Boolean.TRUE : (lo >= c ? Boolean.FALSE : null); // <
            case 156, 162 -> lo >= c ? Boolean.TRUE : (hi < c ? Boolean.FALSE : null); // >=
            case 157, 163 -> lo > c ? Boolean.TRUE : (hi <= c ? Boolean.FALSE : null); // >
            case 158, 164 -> hi <= c ? Boolean.TRUE : (lo > c ? Boolean.FALSE : null); // <=
            default -> null;
        };
    }

    private record Cmp(int slot, int op, long rhs, int brIdx) { }
}
