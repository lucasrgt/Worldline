import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR bitmask and constant-loop integer argument interval propagation: proves
 * parameter bounds {@code [lo, hi]} across live call sites (e.g. {@code x & 31} or {@code 0..31}
 * loop indices) and delegates dead guard discovery to {@link UnreachableBitmaskInterval}.
 */
final class UnreachableBitmaskArgs {
    private static final int[] TOP = { Integer.MIN_VALUE, Integer.MAX_VALUE };

    private UnreachableBitmaskArgs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection) return;
        Map<String, int[]> paramRange = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            String owner = mk.substring(0, mk.indexOf('#'));
            boolean entry = ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldcClasses.contains(owner))
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
            if (entry) {
                for (UnreachableWorldBounds.ParamSlot ps : UnreachableWorldBounds.intParams(m)) {
                    paramRange.put(mk + "#" + ps.argIdx(), TOP);
                }
            }
        }
        Map<String, Map<Integer, List<int[]>>> localBounds = collectBoundedLocals(classes, reachable);
        Map<String, List<String>> dispatchCache = new HashMap<>();
        for (int iter = 0; iter < 6; iter++) {
            boolean changed = false;
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
                changed |= scanCaller(ck, cm, cfg, classes, instantiated,
                        localBounds.getOrDefault(ck, Map.of()), dispatchCache, paramRange);
            }
            if (!changed) break;
        }
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || UnreachableBounds.hasWide(m.insns())) continue;
            Map<Integer, UnreachableCfg.GuardReason> found = null;
            for (UnreachableWorldBounds.ParamSlot ps : UnreachableWorldBounds.intParams(m)) {
                int[] r = paramRange.get(mk + "#" + ps.argIdx());
                if (r == null || r[0] < 0 || r[1] == Integer.MAX_VALUE || r[0] >= r[1]) continue;
                if (UnreachableCallRangeProofs.writesIntSlot(m.insns(), ps.slot())) continue;
                if (found == null) found = new LinkedHashMap<>();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
                Map<Integer, Integer> pcToIdx = new HashMap<>(m.insns().size() * 2);
                for (int i = 0; i < m.insns().size(); i++) pcToIdx.put(m.insns().get(i).pc(), i);
                UnreachableBitmaskInterval.analyzeIntervalSlot(m, m.insns(), targets, pcToIdx,
                        ps.slot(), r[0], r[1],
                        "arg" + ps.argIdx() + "in[" + r[0] + "," + r[1] + "]", found);
            }
            if (found != null && !found.isEmpty()) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putAll(found);
            }
        }
    }

    private static boolean scanCaller(String ck, UnreachableClassFile.Mth cm,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<Integer, List<int[]>> localBounds,
            Map<String, List<String>> dispatchCache, Map<String, int[]> paramRange) {
        boolean changed = false;
        List<UnreachableClassFile.Insn> insns = cm.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
        Map<Integer, Integer> slotToParam = new HashMap<>();
        for (UnreachableWorldBounds.ParamSlot ps : UnreachableWorldBounds.intParams(cm)) {
            if (!UnreachableCallRangeProofs.writesIntSlot(insns, ps.slot())) {
                slotToParam.put(ps.slot(), ps.argIdx());
            }
        }
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op < 182 || op > 185) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
            if (!pds.contains("I")) continue;
            List<String> callees = UnreachableNonNullProofs.resolveTargets(
                    ins, op, classes, instantiated, dispatchCache);
            if (callees.isEmpty()) continue;
            int[] ends = locateArgEnds(insns, i, pds.size(), targets);
            for (int a = 0; a < pds.size(); a++) {
                if (!"I".equals(pds.get(a))) continue;
                int[] rng = ends != null
                        ? evalArgRange(ck, insns, ends[a], targets, slotToParam, localBounds, paramRange)
                        : TOP;
                for (String tk : callees) changed |= joinRange(paramRange, tk + "#" + a, rng);
            }
        }
        return changed;
    }

    private static int[] locateArgEnds(List<UnreachableClassFile.Insn> insns, int callIdx,
            int arity, Set<Integer> targets) {
        int[] ends = new int[arity];
        int pos = callIdx - 1;
        for (int a = arity - 1; a >= 0; a--) {
            if (pos < 0 || targets.contains(insns.get(pos).pc())) return null;
            ends[a] = pos;
            int next = skipOneExpr(insns, pos, targets);
            if (next < -1) return null;
            pos = next;
        }
        return ends;
    }

    private static int skipOneExpr(List<UnreachableClassFile.Insn> insns, int pos, Set<Integer> targets) {
        UnreachableClassFile.Insn ins = insns.get(pos);
        int op = ins.op();
        if ((op >= 1 && op <= 45) || op == 178) return pos - 1;
        if (op == 126 && pos >= 2 && !targets.contains(insns.get(pos - 1).pc())
                && UnreachableHierarchy.intConstOf(insns.get(pos - 1)) != null) {
            return skipOneExpr(insns, pos - 2, targets);
        }
        if ((op == 122 || op == 124) && pos >= 4 && !targets.contains(insns.get(pos - 1).pc())
                && UnreachableHierarchy.intConstOf(insns.get(pos - 1)) != null) {
            return skipOneExpr(insns, pos - 2, targets);
        }
        return -2;
    }

    private static int[] evalArgRange(String ck, List<UnreachableClassFile.Insn> insns, int pos,
            Set<Integer> targets, Map<Integer, Integer> slotToParam,
            Map<Integer, List<int[]>> localBounds, Map<String, int[]> paramRange) {
        Integer cv = UnreachableHierarchy.intConstOf(insns.get(pos));
        if (cv != null) return new int[] { cv, cv };
        Integer mask = UnreachableBitmaskProofs.bitmaskUpperAt(insns, pos, targets);
        if (mask != null) return new int[] { 0, mask };
        Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(pos));
        if (slot != null) {
            Integer pIdx = slotToParam.get(slot);
            if (pIdx != null) return paramRange.get(ck + "#" + pIdx);
            List<int[]> lbs = localBounds.get(slot);
            if (lbs != null) {
                for (int[] lb : lbs) {
                    if (pos >= lb[0] && pos < lb[1]) return new int[] { 0, lb[2] };
                }
            }
        }
        return TOP;
    }

    private static Map<String, Map<Integer, List<int[]>>> collectBoundedLocals(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Map<Integer, List<int[]>>> out = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || UnreachableBounds.hasWide(m.insns())) continue;
            Map<Integer, List<int[]>> bounds = findAllLoopBounds(m);
            if (!bounds.isEmpty()) out.put(mk, bounds);
        }
        return out;
    }

    static Map<Integer, int[]> findLoopBounds(UnreachableClassFile.Mth m) {
        Map<Integer, int[]> single = new HashMap<>();
        for (Map.Entry<Integer, List<int[]>> e : findAllLoopBounds(m).entrySet()) {
            if (e.getValue().size() == 1) single.put(e.getKey(), e.getValue().get(0));
        }
        return single;
    }

    static Map<Integer, List<int[]>> findAllLoopBounds(UnreachableClassFile.Mth m) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        Map<Integer, List<int[]>> bounds = new HashMap<>();
        for (int i = 0; i + 4 < insns.size(); i++) {
            if (insns.get(i).op() != 3 || targets.contains(insns.get(i + 1).pc())
                    || targets.contains(insns.get(i + 3).pc())
                    || targets.contains(insns.get(i + 4).pc())) {
                continue;
            }
            Integer slot = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
            if (slot == null || !slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 2)))) {
                continue;
            }
            Integer lim = UnreachableHierarchy.intConstOf(insns.get(i + 3));
            if (lim == null || lim <= 1 || insns.get(i + 4).op() != 162) continue;
            Integer exitIdx = pcToIdx.get(insns.get(i + 4).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= i + 6) continue;
            int back = exitIdx - 1;
            if (insns.get(back).op() != 167 || insns.get(back).branchTargets()[0] != insns.get(i + 2).pc()) {
                continue;
            }
            UnreachableClassFile.Insn inc = insns.get(back - 1);
            if (inc.op() == 132 && inc.intVal() == slot && inc.aux() == 1
                    && noWritesInRange(insns, slot, i + 2, back - 1)
                    && !UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, i + 2, back)) {
                bounds.computeIfAbsent(slot, k -> new ArrayList<>())
                        .add(new int[] { i + 5, back - 1, lim - 1 });
            }
        }
        return bounds;
    }

    private static boolean noWritesInRange(List<UnreachableClassFile.Insn> insns,
            int slot, int from, int to) {
        for (int i = from; i < to; i++) {
            if (insns.get(i).op() == 132 && insns.get(i).intVal() == slot) return false;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st != null && st == slot) return false;
        }
        return true;
    }

    private static boolean joinRange(Map<String, int[]> map, String key, int[] val) {
        if (val == null) return false;
        int[] cur = map.get(key);
        if (cur == null) { map.put(key, new int[] { val[0], val[1] }); return true; }
        int nLo = Math.min(cur[0], val[0]), nHi = Math.max(cur[1], val[1]);
        if (nLo == cur[0] && nHi == cur[1]) return false;
        cur[0] = nLo;
        cur[1] = nHi;
        return true;
    }
}
