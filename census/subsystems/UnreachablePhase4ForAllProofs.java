import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 all-callers {@code forAll} predicate to {@code forEach} loop guard proof.
 */
final class UnreachablePhase4ForAllProofs {
    private UnreachablePhase4ForAllProofs() { }

    static void findForAllToForEachGuard(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> forAllMap = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.endsWith("()Z")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            String lp = m == null ? null : matchForAllBoolField(m, classes);
            if (lp != null) forAllMap.put(mk, lp);
        }
        for (String mk : reachable) {
            if (!mk.endsWith("()V")
                    || UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153 || insns.get(i - 1).op() != 182
                        || !"()Z".equals(insns.get(i - 1).desc())) continue;
                String qk = UnreachableHierarchy.resolveMethod(insns.get(i - 1).owner(),
                        insns.get(i - 1).name() + "()Z", classes);
                String qField = qk == null ? null : trivialBoolField(qk, classes);
                String listF = findIteratedListField(insns, i - 2, classes);
                if (qField == null || listF == null) continue;
                if (allCallersDominatedByForAll(mk, listF + "|" + qField, forAllMap, classes,
                        reachable, instantiated, cfgs, dispatch)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason(
                                    "forall-to-foreach", listF + ":" + qField, false));
                }
            }
        }
    }

    private static String matchForAllBoolField(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        String listF = null, elemPred = null;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 180 && "Ljava/util/List;".equals(ins.desc())) {
                listF = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            } else if (ins.op() == 182 && "()Z".equals(ins.desc()) && i + 2 < insns.size()
                    && insns.get(i + 1).op() == 154 && insns.get(i + 2).op() == 3) {
                String pk = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + "()Z", classes);
                elemPred = pk == null ? null : requiredTrueBoolField(pk, classes);
            }
        }
        return (listF != null && elemPred != null) ? listF + "|" + elemPred : null;
    }

    private static String requiredTrueBoolField(String mk,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null || m.insns().size() > 16) return null;
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() >= 3 && insns.get(0).op() == 42 && insns.get(1).op() == 180
                && "Z".equals(insns.get(1).desc())
                && (insns.get(2).op() == 153 || insns.get(2).op() == 172)) {
            return UnreachableHierarchy.resolveField(
                    insns.get(1).owner(), insns.get(1).name(), "Z", classes);
        }
        return null;
    }

    private static String trivialBoolField(String mk,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null || m.insns().size() != 3 || m.insns().get(0).op() != 42
                || m.insns().get(1).op() != 180 || !"Z".equals(m.insns().get(1).desc())
                || m.insns().get(2).op() != 172) return null;
        return UnreachableHierarchy.resolveField(
                m.insns().get(1).owner(), m.insns().get(1).name(), "Z", classes);
    }

    private static String findIteratedListField(List<UnreachableClassFile.Insn> insns, int before,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (int j = before; j >= 0; j--) {
            if (insns.get(j).op() == 180 && "Ljava/util/List;".equals(insns.get(j).desc())) {
                return UnreachableHierarchy.resolveField(
                        insns.get(j).owner(), insns.get(j).name(), insns.get(j).desc(), classes);
            }
        }
        return null;
    }

    private static boolean allCallersDominatedByForAll(String targetMk, String needPair,
            Map<String, String> forAllMap, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                if (!dominatedByForAllCall(insns, i, needPair, forAllMap, classes)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean dominatedByForAllCall(List<UnreachableClassFile.Insn> insns, int callIdx,
            String needPair, Map<String, String> forAllMap,
            Map<String, UnreachableClassFile.Cls> classes) {
        int callPc = insns.get(callIdx).pc();
        for (int j = 2; j < callIdx; j++) {
            if (insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > callPc
                    && insns.get(j - 1).op() == 182 && insns.get(j - 2).op() == 42) {
                String pk = UnreachableHierarchy.resolveMethod(insns.get(j - 1).owner(),
                        insns.get(j - 1).name() + insns.get(j - 1).desc(), classes);
                if (!needPair.equals(forAllMap.get(pk))) continue;
                for (int k = j + 1; k < callIdx; k++) {
                    if (insns.get(k).op() == 184 && k + 2 < callIdx
                            && insns.get(k + 2).op() == 154) {
                        String hk = UnreachableHierarchy.resolveMethod(insns.get(k).owner(),
                                insns.get(k).name() + insns.get(k).desc(), classes);
                        if (hk == null || writesFieldOnFalseReturn(hk, classes)) return false;
                    }
                }
                return true;
            }
        }
        return false;
    }

    private static boolean writesFieldOnFalseReturn(String mk,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return true;
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            if (insns.get(i).op() == 182 && "(ZZZ)V".equals(insns.get(i).desc())) {
                boolean setsTrue = false;
                for (int j = i + 1; j < Math.min(insns.size() - 1, i + 5); j++) {
                    if (insns.get(j).op() == 4
                            && UnreachableHierarchy.intStoreSlot(insns.get(j + 1)) != null) {
                        setsTrue = true;
                        break;
                    }
                }
                if (!setsTrue) return true;
            }
        }
        return false;
    }
}
