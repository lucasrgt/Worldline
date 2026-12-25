import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 duplicate dominating pure-map-contains guard proof.
 */
final class UnreachablePhase4MapProofs {
    private UnreachablePhase4MapProofs() { }

    static void findDuplicateMapContainsGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> containsQueries = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !"(II)Z".equals(m.desc())) continue;
            String mapField = matchPureMapContains(m, classes);
            if (mapField != null) containsQueries.put(mk, mapField);
        }
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 4; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153
                        || insns.get(i - 1).op() != 182) continue;
                String qk = UnreachableHierarchy.resolveMethod(insns.get(i - 1).owner(),
                        insns.get(i - 1).name() + insns.get(i - 1).desc(), classes);
                if (qk == null || !containsQueries.containsKey(qk)) continue;
                String expr = matchTwoIntArgs(insns, i - 1);
                if (expr == null) continue;
                int curPc = insns.get(i).pc();
                for (int j = i - 4; j >= 4; j--) {
                    if (insns.get(j).op() != 153 || insns.get(j).branchTargets()[0] <= curPc
                            || insns.get(j - 1).op() != 182) continue;
                    String qk2 = UnreachableHierarchy.resolveMethod(insns.get(j - 1).owner(),
                            insns.get(j - 1).name() + insns.get(j - 1).desc(), classes);
                    if (qk.equals(qk2) && expr.equals(matchTwoIntArgs(insns, j - 1))
                            && !modifiesArgsOrRemovesMap(insns, j + 1, i - 1, targets, classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("dom-map-contains",
                                        qk + "(" + expr + ")", false));
                        break;
                    }
                }
            }
        }
    }

    private static String matchPureMapContains(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        String mapF = null;
        boolean hasContains = false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if (op == 181 || op == 179) return null;
            if (op == 180 && "Ljava/util/Map;".equals(ins.desc())) {
                mapF = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            } else if (op == 185 && "java/util/Map".equals(ins.owner())
                    && "containsKey".equals(ins.name())) {
                hasContains = true;
            } else if (op >= 182 && op <= 185 && !"valueOf".equals(ins.name())
                    && !"(II)I".equals(ins.desc())) return null;
        }
        return hasContains ? mapF : null;
    }

    private static String matchTwoIntArgs(List<UnreachableClassFile.Insn> insns, int callIdx) {
        int[] e2 = matchSlotPlusDelta(insns, callIdx - 1);
        if (e2 == null) return null;
        int[] e1 = matchSlotPlusDelta(insns, e2[2] - 1);
        if (e1 == null || e1[2] < 1 || insns.get(e1[2] - 1).op() != 42) return null;
        return e1[0] + "+" + e1[1] + "," + e2[0] + "+" + e2[1];
    }

    private static int[] matchSlotPlusDelta(List<UnreachableClassFile.Insn> insns, int end) {
        if (end < 0) return null;
        Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(end));
        if (ld != null) return new int[] { ld, 0, end };
        int op = insns.get(end).op();
        if ((op == 96 || op == 100) && end >= 2) {
            Integer c = UnreachableHierarchy.intConstOf(insns.get(end - 1));
            Integer s = UnreachableHierarchy.intLoadSlot(insns.get(end - 2));
            if (c != null && s != null) return new int[] { s, op == 96 ? c : -c, end - 2 };
        }
        return null;
    }

    private static boolean modifiesArgsOrRemovesMap(List<UnreachableClassFile.Insn> insns,
            int from, int to, Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes) {
        for (int k = from; k < to; k++) {
            if (targets.contains(insns.get(k).pc())) return true;
            UnreachableClassFile.Insn ins = insns.get(k);
            if (UnreachableHierarchy.intStoreSlot(ins) != null || ins.op() == 132) return true;
            if (ins.op() >= 182 && ins.op() <= 185) {
                String tk = UnreachableHierarchy.resolveMethod(
                        ins.owner(), ins.name() + ins.desc(), classes);
                UnreachableClassFile.Mth tm = tk == null ? null
                        : UnreachableFreshInstanceProofs.methodOf(tk, classes);
                if (tm == null) return true;
                for (UnreachableClassFile.Insn ti : tm.insns()) {
                    if (ti.op() == 185 && "java/util/Map".equals(ti.owner())
                            && ("remove".equals(ti.name()) || "clear".equals(ti.name()))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
