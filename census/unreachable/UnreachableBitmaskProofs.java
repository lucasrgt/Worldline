import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural bitmask range proofs: exact finite-set tracking for small power-of-two
 * masks {@code M in {1, 3, 7, 15, 31, 63}} plus delegation to {@link UnreachableBitmaskInterval}
 * for arbitrary non-negative masks {@code x & M} and {@code (x & M) >> k}.
 */
final class UnreachableBitmaskProofs {
    private UnreachableBitmaskProofs() { }

    static void findAll(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        Map<Integer, Integer> bitSetSlots = new LinkedHashMap<>();
        Map<Integer, Integer> intervalSlots = new LinkedHashMap<>();
        for (int i = 2; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            Integer bound = bitmaskUpperAt(insns, i - 1, targets);
            if (bound == null || targets.contains(ins.pc())) continue;
            Integer slot = UnreachableHierarchy.intStoreSlot(ins);
            if (slot != null) {
                Integer small = validSmallMask(bound);
                if (small != null && insns.get(i - 1).op() == 126) {
                    bitSetSlots.merge(slot, small, Math::max);
                }
                intervalSlots.merge(slot, bound, Math::max);
            } else if (ins.op() == 170 && deadSwitchDefault(ins, 0, bound)) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "bitmask-switch", "mask=" + bound, false));
            } else if (ins.op() >= 153 && ins.op() <= 158) {
                emitDirectCmp(i, ins.op(), 0, bound, out);
            } else if (i + 1 < insns.size() && !targets.contains(insns.get(i + 1).pc())) {
                Integer rhs = UnreachableHierarchy.intConstOf(ins);
                int op2 = insns.get(i + 1).op();
                if (rhs != null && op2 >= 159 && op2 <= 164) emitDirectCmp(i + 1, op2, rhs, bound, out);
            }
        }
        for (Map.Entry<Integer, Integer> e : bitSetSlots.entrySet()) {
            analyzeBitSetSlot(m, insns, targets, pcToIdx, e.getKey(), e.getValue(), out);
        }
        for (Map.Entry<Integer, Integer> e : intervalSlots.entrySet()) {
            UnreachableBitmaskInterval.analyzeIntervalSlot(m, insns, targets, pcToIdx,
                    e.getKey(), null, null, "mask=" + e.getValue(), out);
        }
    }

    static Integer bitmaskUpperAt(List<UnreachableClassFile.Insn> insns, int idx, Set<Integer> targets) {
        if (idx < 1) return null;
        UnreachableClassFile.Insn ins = insns.get(idx);
        if (ins.op() == 126 && !targets.contains(ins.pc())) {
            Integer m = UnreachableHierarchy.intConstOf(insns.get(idx - 1));
            if (m != null && m >= 0) return m;
            if (idx >= 2 && !targets.contains(insns.get(idx - 1).pc())
                    && UnreachableHierarchy.intLoadSlot(insns.get(idx - 1)) != null) {
                Integer m2 = UnreachableHierarchy.intConstOf(insns.get(idx - 2));
                if (m2 != null && m2 >= 0) return m2;
            }
            return null;
        }
        if ((ins.op() == 122 || ins.op() == 124) && idx >= 3
                && !targets.contains(ins.pc()) && !targets.contains(insns.get(idx - 1).pc())) {
            Integer shift = UnreachableHierarchy.intConstOf(insns.get(idx - 1));
            Integer inner = shift != null && shift >= 0 && shift <= 30
                    ? bitmaskUpperAt(insns, idx - 2, targets) : null;
            return inner != null ? (inner >>> shift) : null;
        }
        return null;
    }

    private static void analyzeBitSetSlot(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, int slot, int maxMask,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size(), bound = maxMask + 1;
        BitSet[] states = new BitSet[n];
        boolean[] top = new boolean[n], seen = new boolean[n];
        Deque<Integer> q = new ArrayDeque<>();
        seen[0] = true;
        top[0] = true;
        q.add(0);
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            Integer hi = pcToIdx.get(ex.handlerPc());
            if (hi != null && !seen[hi]) { seen[hi] = true; top[hi] = true; q.add(hi); }
        }
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            boolean isTop = top[i];
            BitSet cur = states[i];
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) {
                UnreachableBounds.mergeSet(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                continue;
            }
            if (op == 170 || op == 171) {
                int st = (op == 170 && !isTop && cur != null
                        && isBitSetSwitchDead(insns, i, slot, targets, cur)) ? 1 : 0;
                int[] bt = ins.branchTargets();
                for (int k = st; k < bt.length; k++) {
                    UnreachableBounds.mergeSet(pcToIdx.get(bt[k]), isTop, cur, seen, top, states, q);
                }
                continue;
            }
            if (op >= 153 && op <= 164) {
                Integer c = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (!isTop && cur != null && c != null) {
                    BitSet taken = new BitSet(bound), fall = new BitSet(bound);
                    for (int v = cur.nextSetBit(0); v >= 0; v = cur.nextSetBit(v + 1)) {
                        if (UnreachableBounds.evalIntCmp(op, v, c)) taken.set(v); else fall.set(v);
                    }
                    if (!taken.isEmpty()) {
                        UnreachableBounds.mergeSet(
                                pcToIdx.get(ins.branchTargets()[0]), false, taken, seen, top, states, q);
                    }
                    if (!fall.isEmpty() && i + 1 < n) {
                        UnreachableBounds.mergeSet(i + 1, false, fall, seen, top, states, q);
                    }
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                UnreachableBounds.mergeSet(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                if (i + 1 < n) UnreachableBounds.mergeSet(i + 1, isTop, cur, seen, top, states, q);
                continue;
            }
            Integer store = UnreachableHierarchy.intStoreSlot(ins);
            if ((store != null && store == slot) || (op == 132 && ins.intVal() == slot)) {
                BitSet init = matchSmallMaskInit(insns, i, store, maxMask, targets);
                if (i + 1 < n) UnreachableBounds.mergeSet(i + 1, init == null, init, seen, top, states, q);
                continue;
            }
            if (i + 1 < n) UnreachableBounds.mergeSet(i + 1, isTop, cur, seen, top, states, q);
        }
        emitBitSetGuards(insns, targets, slot, maxMask, seen, top, states, out);
    }

    private static void emitBitSetGuards(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int slot, int maxMask, boolean[] seen, boolean[] top, BitSet[] states,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i < insns.size(); i++) {
            if (!seen[i] || top[i] || states[i] == null) continue;
            int op = insns.get(i).op();
            if (op == 170 && isBitSetSwitchDead(insns, i, slot, targets, states[i])) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason("bitmask-switch", "mask=" + maxMask, false));
                continue;
            }
            if (op < 153 || op > 164) continue;
            Integer c = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
            if (c == null) continue;
            boolean canTake = false, canFall = false;
            for (int v = states[i].nextSetBit(0); v >= 0; v = states[i].nextSetBit(v + 1)) {
                if (UnreachableBounds.evalIntCmp(op, v, c)) canTake = true; else canFall = true;
            }
            if (canTake != canFall) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason("bitmask-range", "mask=" + maxMask, canTake));
            }
        }
    }

    private static void emitDirectCmp(int brIdx, int op, int rhs, int bound,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        Boolean fixed = UnreachableBitmaskInterval.evalIntervalFixed(op, 0, bound, rhs);
        if (fixed != null) {
            out.putIfAbsent(brIdx, new UnreachableCfg.GuardReason("bitmask-range", "mask=" + bound, fixed));
        }
    }

    private static BitSet matchSmallMaskInit(List<UnreachableClassFile.Insn> insns, int i,
            Integer store, int maxMask, Set<Integer> targets) {
        if (store == null || i < 2 || targets.contains(insns.get(i).pc())
                || targets.contains(insns.get(i - 1).pc()) || insns.get(i - 1).op() != 126) return null;
        Integer mask = validSmallMask(UnreachableHierarchy.intConstOf(insns.get(i - 2)));
        if (mask == null || mask > maxMask) return null;
        BitSet init = new BitSet(maxMask + 1);
        init.set(0, mask + 1);
        return init;
    }

    private static boolean isBitSetSwitchDead(List<UnreachableClassFile.Insn> insns, int i,
            int slot, Set<Integer> targets, BitSet vals) {
        int lo = vals.nextSetBit(0), hi = vals.length() - 1;
        return lo >= 0 && isIntervalSwitchDead(insns, i, slot, targets, lo, hi);
    }

    static boolean isIntervalSwitchDead(List<UnreachableClassFile.Insn> insns, int i,
            int slot, Set<Integer> targets, int lo, int hi) {
        if (i < 1 || targets.contains(insns.get(i).pc())) return false;
        Integer loaded = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
        return loaded != null && loaded == slot && deadSwitchDefault(insns.get(i), lo, hi);
    }

    private static boolean deadSwitchDefault(UnreachableClassFile.Insn sw, int lo, int hi) {
        if (sw.intVal() > lo || sw.aux() < hi) return false;
        int[] bt = sw.branchTargets();
        if (bt == null || bt.length < 2) return false;
        int defPc = bt[0];
        for (int k = 1; k < bt.length; k++) if (bt[k] == defPc) return false;
        return true;
    }

    private static Integer validSmallMask(Integer m) {
        if (m == null || m < 1 || m > 63) return null;
        return (m & (m + 1)) == 0 ? m : null;
    }
}
