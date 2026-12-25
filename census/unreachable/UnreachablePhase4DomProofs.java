import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 dominated-guard proofs: dominated same-cell metadata check, caller-dominated
 * negated boolean-field precondition, and dominated field-equality int-range check.
 */
final class UnreachablePhase4DomProofs {
    private UnreachablePhase4DomProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findDominatedMetaGtZero(classes, reachable, cfgs, out);
        findCallerDominatedNegBoolField(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    static void findDomFieldEqGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> fields, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 5; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i - 2).op() != 160
                        || insns.get(i - 3).op() != 180 || !"I".equals(insns.get(i - 3).desc())
                        || UnreachableBounds.anyTarget(insns, targets, i - 4, i)) continue;
                int op = insns.get(i).op();
                if (op < 153 || op > 158) continue;
                Integer v1 = UnreachableHierarchy.intLoadSlot(insns.get(i - 5));
                Integer v2 = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (v1 == null || !v1.equals(v2)) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 3).owner(), insns.get(i - 3).name(), "I", classes);
                int[] r = fk == null ? null : fields.get(fk);
                if (r != null) {
                    Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(op, r[0], r[1], 0);
                    if (fixed != null) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("dom-field-eq",
                                        fk + "in[" + r[0] + "," + r[1] + "]", fixed));
                    }
                }
            }
        }
    }

    private static void findDominatedMetaGtZero(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 6; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 154 || insns.get(i - 1).op() != 182
                        || !"(III)I".equals(insns.get(i - 1).desc())) continue;
                if (insns.get(i - 5).op() != 25 && insns.get(i - 5).op() != 43) continue;
                if (!Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 4)))
                        || !Integer.valueOf(3).equals(
                                UnreachableHierarchy.intLoadSlot(insns.get(i - 3)))
                        || !Integer.valueOf(4).equals(
                                UnreachableHierarchy.intLoadSlot(insns.get(i - 2)))) continue;
                String metaSig = insns.get(i - 1).name() + insns.get(i - 1).desc();
                if (dominatedByWrapperReturningMetaGt0(insns, i - 5, metaSig, classes)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("dom-meta-gt0", metaSig + ">0", true));
                }
            }
        }
    }

    private static boolean dominatedByWrapperReturningMetaGt0(List<UnreachableClassFile.Insn> insns,
            int useIdx, String metaSig, Map<String, UnreachableClassFile.Cls> classes) {
        int usePc = insns.get(useIdx).pc();
        for (int j = 5; j < Math.min(useIdx, 30); j++) {
            if (insns.get(j).op() != 158 || insns.get(j).branchTargets()[0] <= usePc) continue;
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(j - 1));
            if (slot == null) continue;
            for (int k = 5; k < j; k++) {
                if (slot.equals(UnreachableHierarchy.intStoreSlot(insns.get(k)))
                        && insns.get(k - 1).op() == 182
                        && Integer.valueOf(2).equals(
                                UnreachableHierarchy.intLoadSlot(insns.get(k - 4)))
                        && Integer.valueOf(3).equals(
                                UnreachableHierarchy.intLoadSlot(insns.get(k - 3)))
                        && Integer.valueOf(4).equals(
                                UnreachableHierarchy.intLoadSlot(insns.get(k - 2)))) {
                    String wk = UnreachableHierarchy.resolveMethod(insns.get(k - 1).owner(),
                            insns.get(k - 1).name() + insns.get(k - 1).desc(), classes);
                    if (wk != null && returnsNeg1OrMeta(wk, metaSig, classes)
                            && !callsWorldWrite(insns, k + 1, useIdx)) return true;
                }
            }
        }
        return false;
    }

    private static boolean returnsNeg1OrMeta(String wk, String metaSig,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(wk, classes);
        if (m == null || m.insns().size() > 20) return false;
        boolean hasMeta = false;
        for (int i = 1; i < m.insns().size(); i++) {
            if (m.insns().get(i).op() != 172) continue;
            UnreachableClassFile.Insn prev = m.insns().get(i - 1);
            if (prev.op() == 2) continue;
            if (prev.op() == 182 && metaSig.equals(prev.name() + prev.desc())) {
                hasMeta = true;
                continue;
            }
            return false;
        }
        return hasMeta;
    }

    private static boolean callsWorldWrite(List<UnreachableClassFile.Insn> insns, int from, int to) {
        for (int i = from; i < to; i++) {
            if (insns.get(i).op() == 182 && insns.get(i).desc().startsWith("(IIII")) return true;
        }
        return false;
    }

    private static void findCallerDominatedNegBoolField(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 4; i < Math.min(25, insns.size()); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153
                        || insns.get(i - 1).op() != 180 || !"Z".equals(insns.get(i - 1).desc())
                        || insns.get(i - 2).op() != 180 || insns.get(i - 3).op() != 180
                        || insns.get(i - 4).op() != 42) continue;
                String fBool = UnreachableHierarchy.resolveField(
                        insns.get(i - 1).owner(), insns.get(i - 1).name(), "Z", classes);
                String fMid = UnreachableHierarchy.resolveField(insns.get(i - 2).owner(),
                        insns.get(i - 2).name(), insns.get(i - 2).desc(), classes);
                if (fBool == null || fMid == null) continue;
                if (allCallersDominatedByNotBoolField(
                        mk, fMid, fBool, classes, reachable, instantiated, cfgs, dispatch)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("caller-neg-bool", fBool + "=false", true));
                }
            }
        }
    }

    private static boolean allCallersDominatedByNotBoolField(String targetMk, String fMid,
            String fBool, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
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
                if (ins.op() == 183 && cm.sig().equals(sig)) {
                    if (!allCallersDominatedByNotBoolField(ck, fMid, fBool, classes, reachable,
                            instantiated, cfgs, dispatch)) return false;
                    sites++;
                    continue;
                }
                sites++;
                if (!dominatedByGetterOfNotField(insns, i, fMid, fBool, classes, instantiated)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean dominatedByGetterOfNotField(List<UnreachableClassFile.Insn> insns,
            int callIdx, String fMid, String fBool, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated) {
        int callPc = insns.get(callIdx).pc();
        for (int j = 2; j < callIdx; j++) {
            if (insns.get(j).op() == 154 && insns.get(j).branchTargets()[0] < callPc
                    && insns.get(j - 1).op() == 182 && "()Z".equals(insns.get(j - 1).desc())
                    && insns.get(j - 2).op() == 180
                    && fMid.equals(UnreachableHierarchy.resolveField(insns.get(j - 2).owner(),
                            insns.get(j - 2).name(), insns.get(j - 2).desc(), classes))) {
                String owner = insns.get(j - 1).owner(), gSig = insns.get(j - 1).name() + "()Z";
                boolean ok = true;
                for (String ic : instantiated) {
                    if (!UnreachableHierarchy.isSubtype(ic, owner, classes)) continue;
                    String impl = UnreachableHierarchy.resolveMethod(ic, gSig, classes);
                    if (impl == null || !returnsFalseWhenFieldTrue(impl, fBool, classes)) {
                        ok = false;
                        break;
                    }
                }
                if (ok) return true;
            }
        }
        return false;
    }

    private static boolean returnsFalseWhenFieldTrue(String mk, String fBool,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() == 2 && insns.get(0).op() == 3 && insns.get(1).op() == 172) return true;
        if (insns.size() == 2 && insns.get(0).op() == 4 && insns.get(1).op() == 172) {
            UnreachableClassFile.Cls c = classes.get(mk.substring(0, mk.indexOf('#')));
            if (c == null) return false;
            for (UnreachableClassFile.Mth cm : c.methods()) {
                for (int i = 1; i < cm.insns().size(); i++) {
                    if (cm.insns().get(i).op() == 181
                            && fBool.equals(UnreachableHierarchy.resolveField(
                                    cm.insns().get(i).owner(), cm.insns().get(i).name(), "Z",
                                    classes))
                            && cm.insns().get(i - 1).op() != 3) return false;
                }
            }
            return true;
        }
        return false;
    }
}
