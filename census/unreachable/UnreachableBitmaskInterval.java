import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural integer interval dataflow for arbitrary non-negative bitmasks
 * {@code x & M} (and {@code (x & M) >> k}) and bounded integer parameters.
 */
final class UnreachableBitmaskInterval {
    private UnreachableBitmaskInterval() { }

    static void analyzeIntervalSlot(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, int slot, Integer initLo,
            Integer initHi, String label, Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        if (n == 0) return;
        int[] lo = new int[n], hi = new int[n];
        boolean[] top = new boolean[n], seen = new boolean[n];
        Deque<Integer> q = new ArrayDeque<>();
        seen[0] = true;
        if (initLo != null && initHi != null) { lo[0] = initLo; hi[0] = initHi; } else top[0] = true;
        q.add(0);
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            Integer hIdx = pcToIdx.get(ex.handlerPc());
            if (hIdx != null && !seen[hIdx]) { seen[hIdx] = true; top[hIdx] = true; q.add(hIdx); }
        }
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op(), cLo = lo[i], cHi = hi[i];
            boolean isTop = top[i];
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) {
                mergeIntv(pcToIdx.get(ins.branchTargets()[0]), isTop, cLo, cHi, seen, top, lo, hi, q);
                continue;
            }
            if (op == 170 || op == 171) {
                int st = (op == 170 && !isTop && UnreachableBitmaskProofs.isIntervalSwitchDead(
                        insns, i, slot, targets, cLo, cHi)) ? 1 : 0;
                int[] bt = ins.branchTargets();
                for (int k = st; k < bt.length; k++) {
                    mergeIntv(pcToIdx.get(bt[k]), isTop, cLo, cHi, seen, top, lo, hi, q);
                }
                continue;
            }
            if (op >= 153 && op <= 164) {
                Integer c = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (!isTop && c != null) {
                    long[] tr = refineEdge(op, cLo, cHi, c, true);
                    long[] fr = refineEdge(op, cLo, cHi, c, false);
                    if (tr != null) {
                        mergeIntv(pcToIdx.get(ins.branchTargets()[0]), false, (int) tr[0], (int) tr[1],
                                seen, top, lo, hi, q);
                    }
                    if (fr != null && i + 1 < n) {
                        mergeIntv(i + 1, false, (int) fr[0], (int) fr[1], seen, top, lo, hi, q);
                    }
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                mergeIntv(pcToIdx.get(ins.branchTargets()[0]), isTop, cLo, cHi, seen, top, lo, hi, q);
                if (i + 1 < n) mergeIntv(i + 1, isTop, cLo, cHi, seen, top, lo, hi, q);
                continue;
            }
            Integer store = UnreachableHierarchy.intStoreSlot(ins);
            if ((store != null && store == slot) || (op == 132 && ins.intVal() == slot)) {
                Integer up = store != null && !targets.contains(ins.pc())
                        ? UnreachableBitmaskProofs.bitmaskUpperAt(insns, i - 1, targets) : null;
                if (i + 1 < n) {
                    mergeIntv(i + 1, up == null, 0, up == null ? 0 : up, seen, top, lo, hi, q);
                }
                continue;
            }
            if (i + 1 < n) mergeIntv(i + 1, isTop, cLo, cHi, seen, top, lo, hi, q);
        }
        emitIntervalGuards(insns, targets, slot, seen, top, lo, hi, label, out);
    }

    private static void emitIntervalGuards(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int slot, boolean[] seen, boolean[] top, int[] lo, int[] hi, String label,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i < insns.size(); i++) {
            if (!seen[i] || top[i]) continue;
            int op = insns.get(i).op();
            if (op == 170 && UnreachableBitmaskProofs.isIntervalSwitchDead(
                    insns, i, slot, targets, lo[i], hi[i])) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason("bitmask-switch", label, false));
                continue;
            }
            if (op < 153 || op > 164) continue;
            Integer c = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
            if (c == null) continue;
            Boolean fixed = evalIntervalFixed(op, lo[i], hi[i], c);
            if (fixed != null) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason("bitmask-range", label, fixed));
            }
        }
    }

    static Boolean evalIntervalFixed(int op, int lo, int hi, int c) {
        long[] tr = refineEdge(op, lo, hi, c, true);
        long[] fr = refineEdge(op, lo, hi, c, false);
        if (tr == null && fr != null) return Boolean.FALSE;
        if (fr == null && tr != null) return Boolean.TRUE;
        return null;
    }

    private static long[] refineEdge(int op, int lo, int hi, int c, boolean taken) {
        int eff = taken ? op : ((op & 1) == 1 ? op + 1 : op - 1);
        long nLo = lo, nHi = hi;
        switch (eff) {
            case 153, 159 -> { nLo = Math.max(nLo, c); nHi = Math.min(nHi, c); }
            case 154, 160 -> {
                if (nLo == c && nHi == c) return null;
                if (nLo == c) nLo++;
                if (nHi == c) nHi--;
            }
            case 155, 161 -> nHi = Math.min(nHi, (long) c - 1L);
            case 156, 162 -> nLo = Math.max(nLo, c);
            case 157, 163 -> nLo = Math.max(nLo, (long) c + 1L);
            case 158, 164 -> nHi = Math.min(nHi, c);
            default -> { }
        }
        return nLo <= nHi ? new long[] { nLo, nHi } : null;
    }

    private static void mergeIntv(Integer idx, boolean isTop, int nLo, int nHi, boolean[] seen,
            boolean[] top, int[] lo, int[] hi, Deque<Integer> q) {
        if (idx == null) return;
        if (!seen[idx]) {
            seen[idx] = true;
            top[idx] = isTop;
            if (!isTop) { lo[idx] = nLo; hi[idx] = nHi; }
            q.add(idx);
        } else if (!top[idx]) {
            if (isTop) { top[idx] = true; q.add(idx); }
            else {
                int mLo = Math.min(lo[idx], nLo), mHi = Math.max(hi[idx], nHi);
                if (mLo != lo[idx] || mHi != hi[idx]) { lo[idx] = mLo; hi[idx] = mHi; q.add(idx); }
            }
        }
    }
}
