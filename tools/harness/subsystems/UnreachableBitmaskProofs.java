import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural bitmask finite-set proofs: {@code x & M} for power-of-two minus one
 * masks {@code M in {1, 3, 7, 15, 31, 63}} yields values strictly in {@code [0, M]}, proving
 * exhaustive {@code if/else-if} chains and exhaustive {@code tableswitch} defaults dead.
 */
final class UnreachableBitmaskProofs {
    private UnreachableBitmaskProofs() { }

    static void findAll(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        Map<Integer, Integer> slotMask = new LinkedHashMap<>();
        for (int i = 2; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (targets.contains(ins.pc()) || targets.contains(insns.get(i - 1).pc())) continue;
            if (insns.get(i - 1).op() != 126) continue;
            Integer mask = validMask(UnreachableHierarchy.intConstOf(insns.get(i - 2)));
            if (mask == null) continue;
            Integer slot = UnreachableHierarchy.intStoreSlot(ins);
            if (slot != null) {
                slotMask.merge(slot, mask, Math::max);
            } else if (ins.op() == 170 && deadSwitchDefault(ins, 0, mask)) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "bitmask-switch", "mask=" + mask, false));
            }
        }
        for (Map.Entry<Integer, Integer> e : slotMask.entrySet()) {
            analyzeSlot(m, insns, targets, pcToIdx, e.getKey(), e.getValue(), out);
        }
    }

    private static void analyzeSlot(UnreachableClassFile.Mth m,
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
                merge(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                continue;
            }
            if (op == 170 || op == 171) {
                int start = (op == 170 && !isTop && cur != null
                        && isSlotSwitchDead(insns, i, slot, targets, cur)) ? 1 : 0;
                int[] bt = ins.branchTargets();
                for (int k = start; k < bt.length; k++) {
                    merge(pcToIdx.get(bt[k]), isTop, cur, seen, top, states, q);
                }
                continue;
            }
            if (op >= 153 && op <= 164) {
                Integer c = matchSlotCmpConst(insns, i, slot, targets);
                if (!isTop && cur != null && c != null) {
                    BitSet taken = new BitSet(bound), fall = new BitSet(bound);
                    for (int v = cur.nextSetBit(0); v >= 0; v = cur.nextSetBit(v + 1)) {
                        if (UnreachableBounds.evalIntCmp(op, v, c)) taken.set(v); else fall.set(v);
                    }
                    if (!taken.isEmpty()) {
                        merge(pcToIdx.get(ins.branchTargets()[0]), false, taken, seen, top, states, q);
                    }
                    if (!fall.isEmpty() && i + 1 < n) {
                        merge(i + 1, false, fall, seen, top, states, q);
                    }
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                merge(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                if (i + 1 < n) merge(i + 1, isTop, cur, seen, top, states, q);
                continue;
            }
            Integer store = UnreachableHierarchy.intStoreSlot(ins);
            if ((store != null && store == slot) || (op == 132 && ins.intVal() == slot)) {
                BitSet init = matchMaskInit(insns, i, store, maxMask, targets);
                if (i + 1 < n) merge(i + 1, init == null, init, seen, top, states, q);
                continue;
            }
            if (i + 1 < n) merge(i + 1, isTop, cur, seen, top, states, q);
        }
        for (int i = 0; i < n; i++) {
            if (!seen[i] || top[i] || states[i] == null) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 170 && isSlotSwitchDead(insns, i, slot, targets, states[i])) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "bitmask-switch", "mask=" + maxMask, false));
                continue;
            }
            if (op < 153 || op > 164) continue;
            Integer c = matchSlotCmpConst(insns, i, slot, targets);
            if (c == null) continue;
            boolean canTake = false, canFall = false;
            for (int v = states[i].nextSetBit(0); v >= 0; v = states[i].nextSetBit(v + 1)) {
                if (UnreachableBounds.evalIntCmp(op, v, c)) canTake = true; else canFall = true;
            }
            if (canTake != canFall) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "bitmask-range", "mask=" + maxMask, canTake));
            }
        }
    }

    private static BitSet matchMaskInit(List<UnreachableClassFile.Insn> insns, int i,
            Integer store, int maxMask, Set<Integer> targets) {
        if (store == null || i < 2 || targets.contains(insns.get(i).pc())
                || targets.contains(insns.get(i - 1).pc())
                || insns.get(i - 1).op() != 126) return null;
        Integer mask = validMask(UnreachableHierarchy.intConstOf(insns.get(i - 2)));
        if (mask == null || mask > maxMask) return null;
        BitSet init = new BitSet(maxMask + 1);
        init.set(0, mask + 1);
        return init;
    }

    private static boolean isSlotSwitchDead(List<UnreachableClassFile.Insn> insns, int i,
            int slot, Set<Integer> targets, BitSet vals) {
        if (i < 1 || targets.contains(insns.get(i).pc())) return false;
        Integer loaded = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
        if (loaded == null || loaded != slot) return false;
        int lo = vals.nextSetBit(0), hi = vals.length() - 1;
        return lo >= 0 && deadSwitchDefault(insns.get(i), lo, hi);
    }

    private static boolean deadSwitchDefault(UnreachableClassFile.Insn sw, int lo, int hi) {
        if (sw.intVal() > lo || sw.aux() < hi) return false;
        int[] bt = sw.branchTargets();
        if (bt == null || bt.length < 2) return false;
        int defPc = bt[0];
        for (int k = 1; k < bt.length; k++) if (bt[k] == defPc) return false;
        return true;
    }

    private static Integer validMask(Integer m) {
        if (m == null || m < 1 || m > 63) return null;
        return (m & (m + 1)) == 0 ? m : null;
    }

    private static Integer matchSlotCmpConst(List<UnreachableClassFile.Insn> insns, int i,
            int slot, Set<Integer> targets) {
        int op = insns.get(i).op();
        if (targets.contains(insns.get(i).pc())) return null;
        if (op <= 158) {
            if (i < 1) return null;
            Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
            return (ls != null && ls == slot) ? 0 : null;
        }
        if (i < 2 || targets.contains(insns.get(i - 1).pc())) return null;
        Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(i - 2));
        return (ls != null && ls == slot) ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
    }

    private static void merge(Integer idx, boolean isTop, BitSet set, boolean[] seen,
            boolean[] top, BitSet[] states, Deque<Integer> q) {
        if (idx == null) return;
        if (!seen[idx]) {
            seen[idx] = true;
            top[idx] = isTop;
            if (!isTop) states[idx] = (BitSet) set.clone();
            q.add(idx);
        } else if (!top[idx]) {
            if (isTop) { top[idx] = true; states[idx] = null; q.add(idx); }
            else {
                int before = states[idx].cardinality();
                states[idx].or(set);
                if (states[idx].cardinality() != before) q.add(idx);
            }
        }
    }
}
