import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 all-overrides positive int return lower-bound proofs, plus delegation to
 * non-zero int-table quotient lower-bound proofs.
 */
final class UnreachablePhase4RangeOps {
    private UnreachablePhase4RangeOps() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> fields, Map<String, int[]> argRanges, Map<String, int[]> retRange,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findAllOverridesIntRetLb(classes, reachable, instantiated, cfgs, fields, argRanges, dispatch, out);
        UnreachablePhase4TableOps.findTableQuotientLowerBound(classes, reachable, cfgs, retRange, out);
    }

    private static void findAllOverridesIntRetLb(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, int[]> argRanges, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> posMethods = new HashSet<>();
        for (int iter = 0; iter < 5; iter++) {
            for (String mk : reachable) {
                if (posMethods.contains(mk) || !mk.endsWith(")I")) continue;
                if (allOverridesReturnGe1(
                        mk, classes, instantiated, cfgs, fields, argRanges, posMethods)) {
                    posMethods.add(mk);
                }
            }
        }
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if (op < 153 || op > 158) continue;
                Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (ld == null || !ld.equals(UnreachableHierarchy.intStoreSlot(insns.get(i - 2)))
                        || UnreachableBounds.anyTarget(insns, targets, i - 2, i)) continue;
                UnreachableClassFile.Insn call = insns.get(i - 3);
                if (call.op() != 182 && call.op() != 183) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        call, call.op(), classes, instantiated, dispatch);
                if (!ts.isEmpty() && posMethods.containsAll(ts)) {
                    Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(
                            op, 1, Integer.MAX_VALUE, 0);
                    if (fixed != null) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("all-overrides-pos",
                                        call.name() + ">=1", fixed));
                    }
                }
            }
        }
    }

    private static boolean allOverridesReturnGe1(String mk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, int[]> argRanges, Set<String> posMethods) {
        int h = mk.indexOf('#');
        String owner = mk.substring(0, h), sig = mk.substring(h + 1);
        int impls = 0;
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, owner, classes)) continue;
            String impl = UnreachableHierarchy.resolveMethod(ic, sig, classes);
            if (impl == null || !methodReturnsGe1(
                    impl, classes, cfgs, fields, argRanges, posMethods)) return false;
            impls++;
        }
        return impls > 0;
    }

    private static boolean methodReturnsGe1(String mk,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, int[]> argRanges, Set<String> posMethods) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        UnreachableCfg.CfgResult cfg = cfgs.get(mk);
        if (m == null || cfg == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int rets = 0;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 172) continue;
            rets++;
            Integer cv = i >= 1 ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
            if (cv != null && cv >= 1) continue;
            if (i >= 1 && insns.get(i - 1).op() == 180) {
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes);
                int[] r = fk == null ? null : fields.get(fk);
                if (r != null && r[0] >= 1) continue;
                if (fk != null && ctorInitGe1Field(fk, classes, fields, argRanges)) continue;
            }
            if (i >= 1 && insns.get(i - 1).op() == 182) {
                String ck = UnreachableHierarchy.resolveMethod(insns.get(i - 1).owner(),
                        insns.get(i - 1).name() + insns.get(i - 1).desc(), classes);
                if (ck != null && posMethods.contains(ck)) continue;
            }
            return false;
        }
        return rets > 0;
    }

    private static boolean ctorInitGe1Field(String fk,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> fields,
            Map<String, int[]> argRanges) {
        String owner = fk.substring(0, fk.indexOf('#'));
        UnreachableClassFile.Cls cls = classes.get(owner);
        if (cls == null) return false;
        int writes = 0;
        for (UnreachableClassFile.Mth m : cls.methods()) {
            String mk = owner + "#" + m.sig();
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (insns.get(i).op() != 181 || !fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), "I", classes))) continue;
                if (!"<init>".equals(m.name())) return false;
                writes++;
                if (!isPosAddExpr(mk, m, insns, i - 1, fields, argRanges, classes)) return false;
            }
        }
        return writes > 0;
    }

    private static boolean isPosAddExpr(String mk, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int idx, Map<String, int[]> fields,
            Map<String, int[]> argRanges, Map<String, UnreachableClassFile.Cls> classes) {
        if (idx < 2 || insns.get(idx).op() != 96) return false;
        if (idx >= 5 && insns.get(idx - 1).op() == 104
                && Integer.valueOf(2).equals(UnreachableHierarchy.intConstOf(insns.get(idx - 2)))
                && insns.get(idx - 3).op() == 182
                && returnsNonNegField(insns.get(idx - 3), classes, fields)) {
            Integer cv = UnreachableHierarchy.intConstOf(insns.get(idx - 5));
            if (cv != null && cv >= 1) return true;
        }
        if (idx >= 3 && insns.get(idx - 1).op() == 182
                && returnsNonNegField(insns.get(idx - 1), classes, fields)) {
            Integer lhs = UnreachableHierarchy.intLoadSlot(insns.get(idx - 3));
            int pIdx = lhs == null ? -1 : UnreachablePhase4RangeProofs.paramIdxOf(m, lhs);
            int[] pr = pIdx >= 0 ? argRanges.get(mk + "#" + pIdx) : null;
            if (pr != null && pr[0] >= 1) return true;
        }
        return false;
    }

    private static boolean returnsNonNegField(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> fields) {
        String ck = UnreachableHierarchy.resolveMethod(
                call.owner(), call.name() + call.desc(), classes);
        UnreachableClassFile.Mth m = ck == null ? null
                : UnreachableFreshInstanceProofs.methodOf(ck, classes);
        if (m == null || m.insns().size() != 3 || m.insns().get(0).op() != 42
                || m.insns().get(1).op() != 180 || m.insns().get(2).op() != 172) return false;
        String fk = UnreachableHierarchy.resolveField(
                m.insns().get(1).owner(), m.insns().get(1).name(), "I", classes);
        int[] r = fk == null ? null : fields.get(fk);
        return r != null && r[0] >= 0;
    }
}
