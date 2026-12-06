import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound forward dataflow proof for local int variables whose only live stores after CFG pruning
 * write the same constant literal.
 */
final class UnreachableLocalConstProofs {
    private UnreachableLocalConstProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            if (!cfg.guardReasons().isEmpty()) {
                int ps = UnreachableBounds.paramSlotCount(m);
                Map<Integer, Set<Integer>> liveKs = new HashMap<>();
                Set<Integer> hasDead = new HashSet<>();
                for (int i = 0; i < insns.size(); i++) {
                    UnreachableClassFile.Insn ins = insns.get(i);
                    int op = ins.op();
                    Integer st = op == 132 ? Integer.valueOf(ins.intVal())
                            : UnreachableHierarchy.intStoreSlot(ins);
                    if (st == null || st < ps) continue;
                    if (!cfg.live().get(i)) { hasDead.add(st); continue; }
                    if (op != 132 && i > 0 && !targets.contains(ins.pc()) && cfg.live().get(i - 1)) {
                        Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                        if (cv != null) liveKs.computeIfAbsent(st, x -> new HashSet<>()).add(cv);
                    }
                }
                hasDead.retainAll(liveKs.keySet());
                if (!hasDead.isEmpty()) {
                    Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
                    for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
                    Map<Integer, UnreachableCfg.GuardReason> found =
                            out.computeIfAbsent(mkey, x -> new LinkedHashMap<>());
                    for (int s : hasDead) {
                        for (int k : liveKs.get(s)) {
                            propConst(m, insns, targets, pcToIdx, cfg, s, k, found);
                        }
                    }
                }
            }
            UnreachableLocalConstOnly.find(m, insns, targets, cfg,
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()));
            findImpliedEqReturns(m, insns, targets,
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()));
            if ("([DIIIIII)[D".equals(m.desc())) {
                findLoopFracClamps(mkey, m, insns, targets, classes, reachable, cfgs, out);
            }
            if (out.get(mkey).isEmpty()) out.remove(mkey);
        }
    }

    static void propConst(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            int slot, int kVal, Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        int[] mask = new int[n];
        mask[0] = 1;
        Deque<Integer> q = new ArrayDeque<>();
        q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            int outM = nextMask(insns, targets, cfg, i, slot, kVal, mask[i]);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    pushM(pcToIdx.get(ex.handlerPc()), outM, mask, q);
                }
            }
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) {
                pushM(pcToIdx.get(ins.branchTargets()[0]), outM, mask, q);
            } else if (op == 170 || op == 171) {
                int s = (op == 170 && cfg.guardReasons().containsKey(i)) ? 1 : 0;
                for (int k = s; k < ins.branchTargets().length; k++) {
                    pushM(pcToIdx.get(ins.branchTargets()[k]), outM, mask, q);
                }
            } else if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                UnreachableCfg.GuardReason g = cfg.guardReasons().get(i);
                if (g == null || g.taken()) {
                    pushM(pcToIdx.get(ins.branchTargets()[0]), outM, mask, q);
                }
                if ((g == null || !g.taken()) && i + 1 < n) pushM(i + 1, outM, mask, q);
            } else if (i + 1 < n) {
                pushM(i + 1, outM, mask, q);
            }
        }
        for (int i = 1; i < n; i++) {
            int op = insns.get(i).op();
            Integer rhs = (cfg.live().get(i) && op >= 153 && op <= 164)
                    ? UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets) : null;
            if (rhs != null && mask[op <= 158 ? i - 1 : i - 2] == 2) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason(
                        "int-range", "local-const:" + kVal,
                        UnreachableFieldRangeProofs.evalCmp(op, kVal, rhs)));
            }
        }
    }

    private static int nextMask(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int i, int slot, int kVal, int cur) {
        UnreachableClassFile.Insn ins = insns.get(i);
        int op = ins.op();
        if ((op >= 55 && op <= 58 && ins.intVal() == slot)
                || (op >= 63 && op <= 78 && (op - 63) % 4 == slot)
                || (op == 132 && ins.intVal() == slot)) {
            return 1;
        }
        Integer st = UnreachableHierarchy.intStoreSlot(ins);
        if (st == null || st != slot) return cur;
        if (i == 0 || targets.contains(ins.pc()) || !cfg.live().get(i - 1)) return 1;
        Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
        return (cv != null && cv == kVal) ? 2 : 1;
    }

    private static void findImpliedEqReturns(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        if (insns.size() < 16 || !m.handlers().isEmpty()) return;
        Map<Integer, Integer> extTargets = new HashMap<>();
        for (int i = 0; i < insns.size(); i++) {
            int[] bt = insns.get(i).branchTargets();
            if (bt != null) for (int t : bt) extTargets.merge(t, 1, Integer::sum);
        }
        Set<String> seen = new HashSet<>();
        int chainEnd = -1, chainStart = -1;
        for (int i = 0; i + 8 < insns.size(); i++) {
            Integer a = UnreachableHierarchy.intLoadSlot(insns.get(i));
            Integer b = UnreachableHierarchy.intLoadSlot(insns.get(i + 1));
            Integer c = UnreachableHierarchy.intLoadSlot(insns.get(i + 3));
            Integer d = UnreachableHierarchy.intLoadSlot(insns.get(i + 4));
            if (a == null || b == null || c == null || d == null
                    || insns.get(i + 2).op() != 160 || insns.get(i + 5).op() != 159
                    || UnreachableHierarchy.intLoadSlot(insns.get(i + 6)) == null
                    || insns.get(i + 7).op() != 172) { seen.clear(); continue; }
            int nextPc = insns.get(i + 8).pc();
            if (insns.get(i + 2).branchTargets()[0] != nextPc
                    || insns.get(i + 5).branchTargets()[0] != nextPc
                    || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 7)) {
                seen.clear(); continue;
            }
            boolean cont = (i == chainEnd) && extTargets.getOrDefault(insns.get(i).pc(), 0) == 2;
            if (!cont) { seen.clear(); chainStart = i; }
            if (cont && (UnreachableWorldLoopProofs.hasWrites(insns, a, chainStart, i + 7)
                    || UnreachableWorldLoopProofs.hasWrites(insns, b, chainStart, i + 7)
                    || UnreachableWorldLoopProofs.hasWrites(insns, c, chainStart, i + 7)
                    || UnreachableWorldLoopProofs.hasWrites(insns, d, chainStart, i + 7))) {
                seen.clear(); chainStart = i;
            }
            String key = Math.min(a, b) + "," + Math.max(a, b) + ":"
                    + Math.min(c, d) + "," + Math.max(c, d);
            if (!seen.add(key)) {
                out.putIfAbsent(i + 5, new UnreachableCfg.GuardReason(
                        "int-range", "prior-clause-eq", true));
            }
            chainEnd = i + 8;
            i += 7;
        }
    }

    private static void pushM(Integer idx, int m, int[] mask, Deque<Integer> q) {
        if (idx != null && (mask[idx] | m) != mask[idx]) { mask[idx] |= m; q.add(idx); }
    }

    private static void findLoopFracClamps(String mkey, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        String owner = mkey.substring(0, mkey.indexOf('#'));
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        Integer limVal = uniqueIntArg(owner, m, 2, classes, reachable, cfgs);
        for (int i = 0; i + 25 < insns.size(); i++) {
            Integer v = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
            Integer limS = UnreachableHierarchy.intLoadSlot(insns.get(i + 3));
            if (insns.get(i).op() != 3 || v == null || limS == null
                    || !v.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 2)))
                    || insns.get(i + 4).op() != 162) continue;
            Integer ex = pcToIdx.get(insns.get(i + 4).branchTargets()[0]);
            if (ex == null || ex <= i + 20 || insns.get(ex - 1).op() != 167
                    || insns.get(ex - 1).branchTargets()[0] != insns.get(i + 2).pc()) continue;
            UnreachableClassFile.Insn inc = insns.get(ex - 2);
            if (inc.op() != 132 || inc.intVal() != v || inc.aux() != 1
                    || UnreachableWorldLoopProofs.hasWrites(insns, v, i + 2, ex - 2)
                    || UnreachableWorldLoopProofs.hasWrites(insns, limS, 0, ex - 2)
                    || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, i + 5, ex - 2)) continue;
            scanFracBody(mkey, insns, targets, i + 5, ex - 2, v, limS, limVal, out);
        }
    }

    private static void scanFracBody(String mkey, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int start, int end, int v, int limS, Integer limVal,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (int j = start; j + 28 < end; j++) {
            if (!Integer.valueOf(v).equals(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                    || !Integer.valueOf(limS).equals(UnreachableHierarchy.intLoadSlot(insns.get(j + 1)))
                    || insns.get(j + 2).op() != 5 || insns.get(j + 3).op() != 108
                    || insns.get(j + 5).op() != 100 || insns.get(j + 6).op() != 164
                    || insns.get(j + 6).branchTargets()[0] < insns.get(j + 29).pc()
                    || UnreachableBounds.anyTarget(insns, targets, j + 1, j + 24)) continue;
            Integer cS = UnreachableHierarchy.intLoadSlot(insns.get(j + 4));
            if (cS == null || !cS.equals(UnreachableHierarchy.intLoadSlot(insns.get(j + 11)))
                    || !Integer.valueOf(v).equals(UnreachableHierarchy.intLoadSlot(insns.get(j + 7)))
                    || !Integer.valueOf(limS).equals(UnreachableHierarchy.intLoadSlot(insns.get(j + 8)))
                    || insns.get(j + 9).op() != 5 || insns.get(j + 10).op() != 108
                    || insns.get(j + 12).op() != 100 || insns.get(j + 13).op() != 100
                    || insns.get(j + 14).op() != 134 || insns.get(j + 16).op() != 110
                    || insns.get(j + 17).op() != 141) continue;
            Float div = floatConstOf(insns.get(j + 15));
            Integer ds = UnreachableHierarchy.doubleStoreSlot(insns.get(j + 18));
            Integer cVal = findSingleWriteConst(insns, cS, start, j);
            if (div == null || div <= 0.0F || !Float.isFinite(div) || ds == null || cVal == null) continue;
            if (ds.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(j + 19)))
                    && insns.get(j + 20).op() == 14 && insns.get(j + 21).op() == 152
                    && insns.get(j + 22).op() == 156) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>())
                        .put(j + 22, new UnreachableCfg.GuardReason("double-bound", "pos-half-frac>0", true));
                if (limVal != null && limVal > 0
                        && (double) ((float) ((limVal - 1) - (limVal / 2 - cVal)) / div) <= 1.0D
                        && insns.get(j + 22).branchTargets()[0] == insns.get(j + 25).pc()
                        && countBranchRefs(insns, insns.get(j + 25).pc()) == 1
                        && insns.get(j + 23).op() == 14
                        && ds.equals(UnreachableHierarchy.doubleStoreSlot(insns.get(j + 24)))
                        && ds.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(j + 25)))
                        && insns.get(j + 26).op() == 15 && insns.get(j + 27).op() == 151
                        && insns.get(j + 28).op() == 158
                        && !UnreachableBounds.anyTarget(insns, targets, j + 26, j + 28)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>())
                            .put(j + 28, new UnreachableCfg.GuardReason("double-bound", "pos-half-frac<=1", true));
                }
            }
        }
    }

    private static int countBranchRefs(List<UnreachableClassFile.Insn> insns, int pc) {
        int c = 0;
        for (UnreachableClassFile.Insn ins : insns) {
            int[] bt = ins.branchTargets();
            if (bt != null) for (int t : bt) if (t == pc) c++;
        }
        return c;
    }

    private static Integer uniqueIntArg(String owner, UnreachableClassFile.Mth target, int tail,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        boolean st = (target.access() & UnreachableClassFile.ACC_STATIC) != 0;
        Integer seen = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ins = cm.insns();
            Set<Integer> tgts = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < ins.size(); i++) {
                if (!cfg.live().get(i) || !UnreachableDoubleBounds.couldInvoke(
                        ins.get(i), owner, target.name(), target.desc(), st, classes)) continue;
                sites++;
                if (i < tail || UnreachableBounds.anyTarget(ins, tgts, i - tail + 1, i)
                        || (UnreachableHierarchy.intConstOf(ins.get(i - 1)) == null
                        && UnreachableHierarchy.intLoadSlot(ins.get(i - 1)) == null)) return null;
                Integer v = UnreachableHierarchy.intConstOf(ins.get(i - tail));
                if (v == null) {
                    Integer argS = UnreachableHierarchy.intLoadSlot(ins.get(i - tail));
                    if (argS != null && argS >= UnreachableBounds.paramSlotCount(cm)) {
                        v = findSingleWriteConst(ins, argS, 0, i - tail);
                    }
                }
                if (v == null || (seen != null && !seen.equals(v))) return null;
                seen = v;
            }
        }
        return sites > 0 ? seen : null;
    }

    private static Integer findSingleWriteConst(List<UnreachableClassFile.Insn> insns, int slot, int s, int e) {
        Integer found = null;
        for (int i = s; i < e; i++) {
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if ((insns.get(i).op() == 132 && insns.get(i).intVal() == slot) || (st != null && st == slot)) {
                Integer cv = i > 0 ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                if (cv == null || (found != null && !found.equals(cv))) return null;
                found = cv;
            }
        }
        return found;
    }

    private static Float floatConstOf(UnreachableClassFile.Insn ins) {
        return switch (ins.op()) {
            case 11 -> 0.0F; case 12 -> 1.0F; case 13 -> 2.0F;
            case 18, 19 -> ins.aux() == 4 ? (float) ins.dblVal() : null;
            default -> null;
        };
    }
}
