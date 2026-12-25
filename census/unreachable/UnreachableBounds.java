import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural bytecode range proofs over official JAR methods: bounded
 * {@code Random.nextInt(K)} dispatch, non-negative loop counters against constant {@code 0.0D}
 * locals, plus shared CFG dominance and interval-comparison helpers.
 */
final class UnreachableBounds {
    private UnreachableBounds() { }

    static Map<Integer, UnreachableCfg.GuardReason> analyzeMethod(UnreachableClassFile.Mth m) {
        Map<Integer, UnreachableCfg.GuardReason> out = new LinkedHashMap<>();
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.isEmpty() || hasWide(insns)) return out;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        findNextIntRanges(m, insns, targets, pcToIdx, out);
        findNonNegLoopVsConstDouble(m, insns, targets, pcToIdx, out);
        UnreachableFieldRangeProofs.findClampedIntGuards(m, insns, targets, pcToIdx, out);
        UnreachableLoopBounds.findAll(m, insns, targets, pcToIdx, out);
        UnreachableDoubleBounds.findLocalBounds(m, insns, targets, pcToIdx, out);
        UnreachableBitmaskProofs.findAll(m, insns, targets, pcToIdx, out);
        UnreachableRangeTautologyProofs.findAll(insns, targets, out);
        return out;
    }

    static boolean hasWide(List<UnreachableClassFile.Insn> insns) {
        for (UnreachableClassFile.Insn ins : insns) if (ins.op() == 196) return true;
        return false;
    }

    private static void findNextIntRanges(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        Map<Integer, Integer> slotK = new LinkedHashMap<>();
        for (int i = 2; i < insns.size(); i++) {
            Integer slot = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (slot == null || targets.contains(insns.get(i).pc())) continue;
            UnreachableClassFile.Insn call = insns.get(i - 1);
            if (call.op() == 182 && "java/util/Random".equals(call.owner())
                    && "nextInt".equals(call.name()) && "(I)I".equals(call.desc())
                    && !targets.contains(call.pc())) {
                Integer k = UnreachableHierarchy.intConstOf(insns.get(i - 2));
                if (k != null && k >= 2 && k <= 64) slotK.merge(slot, k, Math::max);
            }
        }
        for (Map.Entry<Integer, Integer> entry : slotK.entrySet()) {
            analyzeNextIntSlot(m, insns, targets, pcToIdx, entry.getKey(), entry.getValue(), out);
        }
    }

    private static void analyzeNextIntSlot(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, int slot, int maxK,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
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
                mergeSet(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                continue;
            }
            if (op == 170 || op == 171) {
                for (int tpc : ins.branchTargets()) {
                    mergeSet(pcToIdx.get(tpc), isTop, cur, seen, top, states, q);
                }
                continue;
            }
            if (op >= 153 && op <= 164) {
                Integer cmpConst = matchSlotCmpConst(insns, i, slot, targets);
                if (!isTop && cur != null && cmpConst != null) {
                    BitSet taken = new BitSet(maxK), fall = new BitSet(maxK);
                    for (int v = cur.nextSetBit(0); v >= 0; v = cur.nextSetBit(v + 1)) {
                        if (evalIntCmp(op, v, cmpConst)) taken.set(v); else fall.set(v);
                    }
                    if (!taken.isEmpty()) {
                        mergeSet(pcToIdx.get(ins.branchTargets()[0]), false, taken, seen, top, states, q);
                    }
                    if (!fall.isEmpty() && i + 1 < n) {
                        mergeSet(i + 1, false, fall, seen, top, states, q);
                    }
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                mergeSet(pcToIdx.get(ins.branchTargets()[0]), isTop, cur, seen, top, states, q);
                if (i + 1 < n) mergeSet(i + 1, isTop, cur, seen, top, states, q);
                continue;
            }
            Integer store = UnreachableHierarchy.intStoreSlot(ins);
            if ((store != null && store == slot) || (op == 132 && ins.intVal() == slot)) {
                BitSet init = matchNextIntInit(insns, i, store, maxK, targets);
                if (i + 1 < n) mergeSet(i + 1, init == null, init, seen, top, states, q);
                continue;
            }
            if (i + 1 < n) mergeSet(i + 1, isTop, cur, seen, top, states, q);
        }
        for (int i = 0; i < n; i++) {
            if (!seen[i] || top[i] || states[i] == null) continue;
            int op = insns.get(i).op();
            if (op < 153 || op > 164) continue;
            Integer c = matchSlotCmpConst(insns, i, slot, targets);
            if (c == null) continue;
            boolean canTake = false, canFall = false;
            for (int v = states[i].nextSetBit(0); v >= 0; v = states[i].nextSetBit(v + 1)) {
                if (evalIntCmp(op, v, c)) canTake = true; else canFall = true;
            }
            if (canTake != canFall) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "nextint-range", "nextInt(" + maxK + ")", canTake));
            }
        }
    }

    private static BitSet matchNextIntInit(List<UnreachableClassFile.Insn> insns, int i,
            Integer store, int maxK, Set<Integer> targets) {
        if (store == null || i < 2 || targets.contains(insns.get(i).pc())
                || targets.contains(insns.get(i - 1).pc())) return null;
        UnreachableClassFile.Insn call = insns.get(i - 1);
        if (call.op() != 182 || !"java/util/Random".equals(call.owner())
                || !"nextInt".equals(call.name()) || !"(I)I".equals(call.desc())) return null;
        Integer k = UnreachableHierarchy.intConstOf(insns.get(i - 2));
        if (k == null || k < 2 || k > maxK) return null;
        BitSet init = new BitSet(maxK);
        init.set(0, k);
        return init;
    }

    static void mergeSet(Integer idx, boolean isTop, BitSet set, boolean[] seen,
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

    private static void findNonNegLoopVsConstDouble(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        int paramSlots = paramSlotCount(m);
        Map<Integer, Double> constDoubles = findSingleConstDoubles(insns, targets, paramSlots);
        if (constDoubles.isEmpty()) return;
        for (int i = 0; i + 3 < insns.size(); i++) {
            Integer loopSlot = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (loopSlot == null || loopSlot < paramSlots) continue;
            if (UnreachableHierarchy.intLoadSlot(insns.get(i + 1)) == null
                    && UnreachableHierarchy.intConstOf(insns.get(i + 1)) == null) continue;
            UnreachableClassFile.Insn br = insns.get(i + 2);
            if (br.op() != 162) continue;
            Integer exitIdx = pcToIdx.get(br.branchTargets()[0]);
            if (exitIdx == null || exitIdx <= i + 4) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167
                    || insns.get(backIdx).branchTargets()[0] != insns.get(i).pc()) continue;
            UnreachableClassFile.Insn inc = insns.get(backIdx - 1);
            if (inc.op() != 132 || inc.intVal() != loopSlot || inc.aux() != 1) continue;
            if (!onlyZeroInitAndSingleInc(insns, targets, loopSlot, backIdx - 1)
                    || hasExternalEntry(m, insns, pcToIdx, i + 3, backIdx - 1)) continue;
            for (int j = i + 3; j + 4 < backIdx; j++) {
                Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(j));
                if (ls == null || ls != loopSlot || insns.get(j + 1).op() != 135) continue;
                Integer ds = UnreachableHierarchy.doubleLoadSlot(insns.get(j + 2));
                if (ds == null || !constDoubles.containsKey(ds)) continue;
                int cmpOp = insns.get(j + 3).op(), jOp = insns.get(j + 4).op();
                if ((cmpOp != 151 && cmpOp != 152) || (jOp != 155 && jOp != 156)) continue;
                if (anyTarget(insns, targets, j + 1, j + 4)) continue;
                double dv = constDoubles.get(ds);
                if (dv <= 0.0 && !Double.isNaN(dv)) {
                    out.putIfAbsent(j + 4, new UnreachableCfg.GuardReason(
                            "int-range", "slot" + loopSlot + ">=0:vs:" + dv, jOp == 156));
                }
            }
        }
    }

    static Integer matchSlotCmpConst(List<UnreachableClassFile.Insn> insns, int i,
            int slot, Set<Integer> targets) {
        if (i == 0 || targets.contains(insns.get(i).pc())) return null;
        int op = insns.get(i).op();
        if (op >= 153 && op <= 158) {
            Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
            return (ls != null && ls == slot) ? 0 : null;
        }
        if (op >= 159 && op <= 164 && i >= 2 && !targets.contains(insns.get(i - 1).pc())) {
            Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(i - 2));
            Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
            return (ls != null && ls == slot && cv != null) ? cv : null;
        }
        return null;
    }

    static boolean evalIntCmp(int op, int v, int c) {
        return switch (op) {
            case 153, 159 -> v == c; case 154, 160 -> v != c; case 155, 161 -> v < c;
            case 156, 162 -> v >= c; case 157, 163 -> v > c; case 158, 164 -> v <= c;
            default -> false;
        };
    }

    private static Map<Integer, Double> findSingleConstDoubles(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int paramSlots) {
        Map<Integer, Double> vals = new HashMap<>();
        Set<Integer> bad = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            Integer ds = UnreachableHierarchy.doubleStoreSlot(insns.get(i));
            if (ds == null) continue;
            if (ds < paramSlots || i == 0 || targets.contains(insns.get(i).pc())) { bad.add(ds); continue; }
            Double cv = UnreachableHierarchy.doubleConstOf(insns.get(i - 1));
            if (cv == null || (vals.containsKey(ds) && Double.compare(vals.get(ds), cv) != 0)) bad.add(ds);
            else vals.put(ds, cv);
        }
        vals.keySet().removeAll(bad);
        return vals;
    }

    private static boolean onlyZeroInitAndSingleInc(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int slot, int incIdx) {
        int inits = 0, incs = 0;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 132 && ins.intVal() == slot) {
                if (i != incIdx || ins.aux() != 1) return false;
                incs++;
            }
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null && st == slot) {
                if (i == 0 || targets.contains(ins.pc()) || insns.get(i - 1).op() != 3) return false;
                inits++;
            }
        }
        return inits > 0 && incs == 1;
    }

    static boolean anyTarget(List<UnreachableClassFile.Insn> insns, Set<Integer> targets, int lo, int hi) {
        for (int i = lo; i <= hi; i++) if (targets.contains(insns.get(i).pc())) return true;
        return false;
    }

    static boolean hasExternalEntry(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Map<Integer, Integer> pcToIdx, int bodyStart, int bodyEnd) {
        return hasJumpFromRange(m, insns, pcToIdx, 0, insns.size(), bodyStart, bodyEnd, true);
    }

    static boolean hasJumpFromBefore(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Map<Integer, Integer> pcToIdx, int guardStart, int bodyStart, int bodyEnd) {
        return hasJumpFromRange(m, insns, pcToIdx, 0, guardStart, bodyStart, bodyEnd, false);
    }

    private static boolean hasJumpFromRange(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Map<Integer, Integer> pcToIdx, int from, int to, int bodyStart, int bodyEnd, boolean skipBody) {
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            Integer hi = pcToIdx.get(ex.handlerPc());
            if (hi != null && hi >= bodyStart && hi <= bodyEnd) return true;
        }
        for (int i = from; i < to; i++) {
            if (skipBody && i >= bodyStart && i <= bodyEnd) continue;
            int[] bt = insns.get(i).branchTargets();
            if (bt == null) continue;
            for (int tpc : bt) {
                Integer ti = pcToIdx.get(tpc);
                if (ti != null && ti >= bodyStart && ti <= bodyEnd) return true;
            }
        }
        return false;
    }

    static int paramSlotCount(UnreachableClassFile.Mth m) {
        int slots = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        String d = m.desc();
        for (int i = 1; d.charAt(i) != ')'; i++) {
            char ch = d.charAt(i);
            if (ch == 'L') i = d.indexOf(';', i);
            else if (ch == '[') {
                while (d.charAt(i) == '[') i++;
                if (d.charAt(i) == 'L') i = d.indexOf(';', i);
            }
            slots += (ch == 'J' || ch == 'D') ? 2 : 1;
        }
        return slots;
    }
}
