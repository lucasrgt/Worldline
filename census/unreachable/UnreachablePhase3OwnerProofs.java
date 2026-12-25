import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound owner-type-keyed setter reference-field narrowing over closed JAR bytecode:
 * if paired reference fields {@code Base#f:LBase;} and {@code Base#g:LBase;} are only written
 * non-null via {@code Base#S(LBase;)V} ({@code arg1.f = this; this.g = arg1;}, with early returns
 * on {@code arg1 == null} and {@code this.g == arg1}), maps each reachable target subtype to the
 * union of receiver subtypes that can ever be stored in {@code target.f}, proving always-null and
 * redundant-{@code instanceof} guards.
 */
final class UnreachablePhase3OwnerProofs {
    private UnreachablePhase3OwnerProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, UnreachablePhase3OwnerOps.SetterSpec> setters =
                UnreachablePhase3OwnerOps.findPairedSetters(classes, reachable, cfgs);
        if (setters.isEmpty()) return;
        for (UnreachablePhase3OwnerOps.SetterSpec spec : setters.values()) {
            analyzeSetter(spec, classes, reachable, instantiated, cfgs, dispatch, out);
        }
    }

    private static void analyzeSetter(UnreachablePhase3OwnerOps.SetterSpec spec,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Set<String>> tgtToRecv = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            String co = ck.substring(0, ck.indexOf('#'));
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !spec.sig().equals(ins.name() + ins.desc())) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                boolean hitsSetter = false;
                for (String t : ts) {
                    if (t.equals(spec.mkey())
                            || UnreachablePhase3OwnerOps.isSuperWrapper(t, spec.mkey(), classes)) {
                        hitsSetter = true; break;
                    }
                }
                if (!hitsSetter) continue;
                if (op == 183 && UnreachablePhase3OwnerOps.isSuperWrapper(
                        ck, spec.mkey(), classes)) continue;
                int argPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, 0, 1, targets);
                int recvPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, -1, 1, targets);
                if (argPos < 0 || recvPos < 0) return;
                if (insns.get(argPos).op() == 1) continue;
                if (UnreachablePhase3OwnerOps.isSelfDismount(
                        insns, recvPos, argPos, spec.recipField(), classes)) continue;
                if (UnreachablePhase3OwnerOps.isGuardedSelfClear(
                        insns, recvPos, argPos, spec.field(), classes)) continue;
                String recvType = UnreachablePhase3OwnerOps.inferRefType(cm, co, insns, recvPos);
                String tgtType = UnreachablePhase3OwnerOps.inferRefType(cm, co, insns, argPos);
                if (recvType == null || tgtType == null) return;
                for (String tc : instantiated) {
                    if (!UnreachableHierarchy.isSubtype(tc, tgtType, classes)) continue;
                    Set<String> rs = tgtToRecv.computeIfAbsent(tc, k -> new HashSet<>());
                    for (String rc : instantiated) {
                        if (UnreachableHierarchy.isSubtype(rc, recvType, classes)) rs.add(rc);
                    }
                }
            }
        }
        emitOwnerFieldGuards(spec, tgtToRecv, classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void emitOwnerFieldGuards(UnreachablePhase3OwnerOps.SetterSpec spec,
            Map<String, Set<String>> tgtToRecv, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Set<String>> paramTypes = UnreachablePhase3OwnerOps.collectNarrowParamTypes(
                spec.base(), classes, reachable, instantiated, cfgs, dispatch);
        for (String mk : reachable) {
            int hash = mk.indexOf('#');
            String owner = mk.substring(0, hash);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn br = insns.get(i);
                int op = br.op();
                if ((op == 198 || op == 199) && !UnreachableBounds.anyTarget(insns, targets, i - 1, i)
                        && insns.get(i - 1).op() == 180
                        && spec.field().equals(UnreachableHierarchy.resolveField(
                                insns.get(i - 1).owner(), insns.get(i - 1).name(),
                                insns.get(i - 1).desc(), classes))) {
                    Set<String> rTypes = possibleSlotTypes(
                            mk, m, owner, insns.get(i - 2), instantiated, classes, paramTypes);
                    if (rTypes != null && !rTypes.isEmpty() && allHaveNoWriters(rTypes, tgtToRecv)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("owner-field-null",
                                        spec.field() + "@null", op == 198));
                    }
                }
                if ((op == 153 || op == 154) && i >= 3
                        && !UnreachableBounds.anyTarget(insns, targets, i - 2, i)
                        && insns.get(i - 1).op() == 193 && insns.get(i - 2).op() == 180
                        && spec.field().equals(UnreachableHierarchy.resolveField(
                                insns.get(i - 2).owner(), insns.get(i - 2).name(),
                                insns.get(i - 2).desc(), classes))) {
                    String wantType = insns.get(i - 1).owner();
                    Set<String> rTypes = possibleSlotTypes(
                            mk, m, owner, insns.get(i - 3), instantiated, classes, paramTypes);
                    if (rTypes != null && !rTypes.isEmpty() && wantType != null
                            && allNonNullValuesAreSubtype(rTypes, tgtToRecv, wantType, classes)
                            && isGuardedNonNullBefore(insns, i - 3, spec.field(), classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("owner-field-type",
                                        spec.field() + "<:" + wantType, op == 154));
                    }
                }
            }
        }
    }

    private static boolean isGuardedNonNullBefore(List<UnreachableClassFile.Insn> insns,
            int loadIdx, String fk, Map<String, UnreachableClassFile.Cls> classes) {
        if (loadIdx < 3) return false;
        Integer s = UnreachableFreshInstanceProofs.aloadSlot(insns.get(loadIdx));
        return s != null && s.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(loadIdx - 3)))
                && insns.get(loadIdx - 2).op() == 180
                && fk.equals(UnreachableHierarchy.resolveField(insns.get(loadIdx - 2).owner(),
                        insns.get(loadIdx - 2).name(), insns.get(loadIdx - 2).desc(), classes))
                && insns.get(loadIdx - 1).op() == 198;
    }

    private static boolean allHaveNoWriters(Set<String> rTypes, Map<String, Set<String>> tgtToRecv) {
        for (String r : rTypes) {
            Set<String> vs = tgtToRecv.get(r);
            if (vs != null && !vs.isEmpty()) return false;
        }
        return true;
    }

    private static boolean allNonNullValuesAreSubtype(Set<String> rTypes,
            Map<String, Set<String>> tgtToRecv, String want,
            Map<String, UnreachableClassFile.Cls> classes) {
        boolean any = false;
        for (String r : rTypes) {
            Set<String> vs = tgtToRecv.get(r);
            if (vs == null) continue;
            for (String v : vs) {
                any = true;
                if (!UnreachableHierarchy.isSubtype(v, want, classes)) return false;
            }
        }
        return any;
    }

    private static Set<String> possibleSlotTypes(String mk, UnreachableClassFile.Mth m, String owner,
            UnreachableClassFile.Insn load, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Set<String>> paramTypes) {
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(load);
        if (slot == null) return null;
        if (slot == 0 && (m.access() & UnreachableClassFile.ACC_STATIC) == 0) {
            Set<String> s = new HashSet<>();
            for (String ic : instantiated) {
                if (UnreachableHierarchy.isSubtype(ic, owner, classes)) s.add(ic);
            }
            return s;
        }
        return paramTypes.get(mk + "@" + slot);
    }
}
