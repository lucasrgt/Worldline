import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 whole-JAR mechanical dead-code proofs: correlated boolean-field implication
 * ({@code B => A}), caller-guarded int-field lower bounds, and Phase-4 orchestration.
 */
final class UnreachablePhase4Proofs {
    private UnreachablePhase4Proofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            boolean unboundedReflection, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> fieldRanges, Map<String, int[]> retRange,
            UnreachableClosedTypeProofs.TypeState ts,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, List<String>> dispatch = new HashMap<>();
        findCorrelatedBoolImplication(classes, reachable, cfgs, out);
        findCallerGuardedIntField(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4FloatProofs.findAll(
                classes, reachable, instantiated, ldcClasses, cfgs, dispatch, out);
        UnreachablePhase4RangeProofs.findAll(classes, reachable, instantiated, ldcClasses,
                reflectedArities, cfgs, fieldRanges, retRange, dispatch, out);
        UnreachablePhase4SubboxProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4Postcond.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4Interproc.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4TickProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4GroundCoverProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4BlockProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4MetaZeroProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4PistonProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4FlowProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4PlaceIdProofs.findAll(
                classes, reachable, instantiated, cfgs, fieldRanges, dispatch, out);
        UnreachablePhase4CallBoundsProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4OverrideProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
    }

    /**
     * If every {@code putfield B = 1} is dominated by {@code this.A != 0} in the same block, every
     * {@code putfield A = 0} is paired with {@code putfield B = 0}, and {@code B} starts false,
     * then {@code B => A}; in {@code if (this.A || this.B)}, {@code this.B} is always false when
     * reached after {@code this.A == 0}.
     */
    private static void findCorrelatedBoolImplication(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i + 5 < insns.size(); i++) {
                if (!cfg.live().get(i + 5)
                        || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 5)) continue;
                if (insns.get(i).op() != 42 || insns.get(i + 1).op() != 180
                        || !"Z".equals(insns.get(i + 1).desc()) || insns.get(i + 2).op() != 154
                        || insns.get(i + 3).op() != 42 || insns.get(i + 4).op() != 180
                        || !"Z".equals(insns.get(i + 4).desc())
                        || (insns.get(i + 5).op() != 153 && insns.get(i + 5).op() != 154)) continue;
                String fA = UnreachableHierarchy.resolveField(
                        insns.get(i + 1).owner(), insns.get(i + 1).name(), "Z", classes);
                String fB = UnreachableHierarchy.resolveField(
                        insns.get(i + 4).owner(), insns.get(i + 4).name(), "Z", classes);
                if (fA == null || fB == null || fA.equals(fB)) continue;
                if (provesImplies(fB, fA, classes, reachable, cfgs)) {
                    boolean taken = insns.get(i + 5).op() == 153;
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 5,
                            new UnreachableCfg.GuardReason("bool-implies", fB + "=>" + fA, taken));
                }
            }
        }
    }

    private static boolean provesImplies(String fB, String fA,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int bTrueWrites = 0;
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fB.equals(fk)) {
                    Integer cv = i >= 1 ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                    if (cv != null && cv == 0) continue;
                    if (cv == null || cv != 1
                            || !guardedByFieldTrue(insns, targets, i, fA, classes)) return false;
                    bTrueWrites++;
                } else if (fA.equals(fk)) {
                    Integer cv = i >= 1 ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                    if (cv != null && cv == 1) continue;
                    if (!pairedClear(insns, targets, i, fB, classes)) return false;
                }
            }
        }
        return bTrueWrites > 0;
    }

    private static boolean guardedByFieldTrue(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int putIdx, String fA,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (putIdx < 2 || insns.get(putIdx - 2).op() != 42) return false;
        int putPc = insns.get(putIdx).pc();
        for (int j = putIdx - 3; j >= Math.max(2, putIdx - 28); j--) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.op() == 153 && ins.branchTargets()[0] > putPc
                    && insns.get(j - 1).op() == 180 && insns.get(j - 2).op() == 42) {
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(j - 1).owner(), insns.get(j - 1).name(), "Z", classes);
                if (fA.equals(fk)) {
                    for (int k = j + 1; k < putIdx - 2; k++) {
                        int op = insns.get(k).op();
                        if (targets.contains(insns.get(k).pc()) || op == 181
                                || (op >= 182 && op <= 185 && !isPureQuery(insns.get(k), classes))) {
                            return false;
                        }
                    }
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isPureQuery(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (call.op() != 182 && call.op() != 183) return false;
        String rk = UnreachableHierarchy.resolveMethod(
                call.owner(), call.name() + call.desc(), classes);
        UnreachableClassFile.Mth m = rk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (m == null || m.insns().size() > 10) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if (op == 179 || op == 181 || (op >= 182 && op <= 185)) return false;
        }
        return true;
    }

    private static boolean pairedClear(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int putAIdx, String fB, Map<String, UnreachableClassFile.Cls> classes) {
        if (putAIdx + 3 < insns.size()
                && !UnreachableBounds.anyTarget(insns, targets, putAIdx + 1, putAIdx + 3)
                && insns.get(putAIdx + 1).op() == 42 && insns.get(putAIdx + 2).op() == 3
                && insns.get(putAIdx + 3).op() == 181) {
            return fB.equals(UnreachableHierarchy.resolveField(
                    insns.get(putAIdx + 3).owner(), insns.get(putAIdx + 3).name(), "Z", classes));
        }
        if (putAIdx >= 5 && !UnreachableBounds.anyTarget(insns, targets, putAIdx - 4, putAIdx)
                && insns.get(putAIdx - 5).op() == 42 && insns.get(putAIdx - 4).op() == 3
                && insns.get(putAIdx - 3).op() == 181) {
            return fB.equals(UnreachableHierarchy.resolveField(
                    insns.get(putAIdx - 3).owner(), insns.get(putAIdx - 3).name(), "Z", classes));
        }
        return false;
    }

    /**
     * All-callers guarded int-field precondition: if every live call to a non-overridden instance
     * method is immediately preceded by {@code if (recv.f <= C) goto skip} (so {@code recv.f >= 1}),
     * an entry check {@code if (this.f <= 0)} is dead.
     */
    private static void findCallerGuardedIntField(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || "<init>".equals(m.name())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || !m.desc().startsWith("()")
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 3 || insns.get(0).op() != 42 || insns.get(1).op() != 180
                    || !"I".equals(insns.get(1).desc()) || !cfg.live().get(2)) continue;
            int op = insns.get(2).op();
            if (op != 158 && op != 155) continue;
            String fk = UnreachableHierarchy.resolveField(
                    insns.get(1).owner(), insns.get(1).name(), "I", classes);
            if (fk == null) continue;
            Integer minLb = allCallersFieldLowerBound(
                    mk, fk, classes, reachable, instantiated, cfgs, dispatch);
            if (minLb != null && minLb > 0) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(2,
                        new UnreachableCfg.GuardReason("caller-field-lb", fk + ">=" + minLb, false));
            }
        }
    }

    private static Integer allCallersFieldLowerBound(String targetMk, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        Integer minLb = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 5; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                Integer s2 = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                Integer s1 = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 5));
                if (s1 == null || !s1.equals(s2) || insns.get(i - 4).op() != 180
                        || UnreachableBounds.anyTarget(insns, targets, i - 4, i)) return null;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i - 4).owner(), insns.get(i - 4).name(), "I", classes))) {
                    return null;
                }
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 3));
                int br = insns.get(i - 2).op();
                if (cv == null || (br != 164 && br != 161)
                        || insns.get(i - 2).branchTargets()[0] <= ins.pc()) return null;
                int lb = (br == 164) ? (cv + 1) : cv;
                minLb = minLb == null ? lb : Math.min(minLb, lb);
            }
        }
        return sites > 0 ? minLb : null;
    }
}
