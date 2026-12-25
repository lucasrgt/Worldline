import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ ground-cover placement proof: when every caller of a block's
 * {@code canPlaceBlockAt(world, x, y, z)} proves {@code getBlockId(x, y, z) == 0} or passes
 * through a gate accepting only {@code null} and ground-cover-material blocks, the
 * {@code super.canPlaceBlockAt} / ground-cover guard is always true.
 */
final class UnreachablePhase4GroundCoverProofs {
    private UnreachablePhase4GroundCoverProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> gcFields = UnreachablePhase4GroundCoverOps.findGroundCoverBoolFields(
                classes, reachable);
        if (gcFields.isEmpty()) return;
        Set<String> gcMats = UnreachablePhase4GroundCoverOps.findGroundCoverMaterials(
                classes, reachable, gcFields);
        if (gcMats.isEmpty()) return;
        String matDesc = "L" + gcMats.iterator().next().substring(0,
                gcMats.iterator().next().indexOf('#')) + ";";
        Map<String, String> staticTypes = UnreachablePhase4Postcond.findStaticFieldConcreteTypes(
                classes, reachable, cfgs);
        Map<String, String> blockMats = UnreachablePhase4GroundCoverOps.findBlockStaticMaterials(
                classes, reachable, staticTypes, matDesc);
        Set<String> gcGates = UnreachablePhase4GroundCoverOps.findGroundCoverGateMethods(
                classes, reachable, cfgs, blockMats, gcMats);
        Set<String> airMethods = UnreachablePhase4GroundCoverOps.findIsAirBlockMethods(
                classes, reachable);
        if (gcGates.isEmpty()) return;
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null
                    || !UnreachablePhase4GroundCoverOps.isWorldXyzBoolDesc(m.desc())) continue;
            int guardIdx = findSuperOrMatGcGuard(m, cfg, gcFields, classes);
            if (guardIdx < 0) continue;
            if (allCallersEnsureGc(mk, gcGates, airMethods, staticTypes, classes, reachable,
                    instantiated, cfgs, dispatch)) {
                int op = m.insns().get(guardIdx).op();
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(guardIdx,
                        new UnreachableCfg.GuardReason("can-place-groundcover", "gc=true", op == 154));
            }
        }
    }

    private static int findSuperOrMatGcGuard(UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, Set<String> gcFields,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 2; i < Math.min(18, insns.size()); i++) {
            if (!cfg.live().get(i)) continue;
            int op = insns.get(i).op();
            if ((op == 153 || op == 154) && insns.get(i - 1).op() == 183
                    && m.sig().equals(insns.get(i - 1).name() + insns.get(i - 1).desc())) {
                String sk = UnreachableHierarchy.resolveMethod(insns.get(i - 1).owner(), m.sig(), classes);
                UnreachableClassFile.Mth sm = sk == null ? null
                        : UnreachableFreshInstanceProofs.methodOf(sk, classes);
                if (sm != null && isBaseGroundCoverCheck(sm, gcFields, classes)) return i;
            }
            if (op == 153 && i >= 10 && insns.get(i - 1).op() == 182
                    && "()Z".equals(insns.get(i - 1).desc()) && insns.get(i - 2).op() == 180
                    && insns.get(i - 3).op() == 50 && insns.get(i - 6).op() == 153
                    && gcFields.contains(UnreachablePhase4GroundCoverOps.boolGetterField(
                            insns.get(i - 1), classes))) return i;
        }
        return -1;
    }

    private static boolean isBaseGroundCoverCheck(UnreachableClassFile.Mth m, Set<String> gcFields,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() < 12 || insns.size() > 22) return false;
        boolean hasZero = false, hasGc = false;
        for (int i = 1; i < insns.size(); i++) {
            if (insns.get(i).op() == 153 && insns.get(i - 1).op() == 182
                    && "()Z".equals(insns.get(i - 1).desc())
                    && gcFields.contains(UnreachablePhase4GroundCoverOps.boolGetterField(
                            insns.get(i - 1), classes))) hasGc = true;
            else if (insns.get(i).op() == 153 && UnreachableHierarchy.intLoadSlot(insns.get(i - 1)) != null) {
                hasZero = true;
            }
        }
        return hasZero && hasGc;
    }

    private static boolean allCallersEnsureGc(String mk, Set<String> gcGates,
            Set<String> airMethods, Map<String, String> staticTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = mk.substring(mk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!canReachTarget(insns, i, targets, mk, sig, staticTypes,
                        classes, instantiated, dispatch)) continue;
                sites++;
                if (gcGates.contains(ck)) continue;
                if (isWrapperOnlyByGates(ck, gcGates, staticTypes, classes, reachable, instantiated,
                        cfgs, dispatch, 0)) continue;
                if (!callerChecksIsAir(insns, i, airMethods, classes)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean canReachTarget(List<UnreachableClassFile.Insn> insns, int idx,
            Set<Integer> targets, String mk, String sig, Map<String, String> staticTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatch) {
        UnreachableClassFile.Insn ins = insns.get(idx);
        if (!UnreachableNonNullProofs.resolveTargets(
                ins, ins.op(), classes, instantiated, dispatch).contains(mk)) return false;
        int rPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, idx, -1, 4, targets);
        if (rPos < 0) return true;
        UnreachableClassFile.Insn r = insns.get(rPos);
        if (r.op() == 178) {
            String fk = UnreachableHierarchy.resolveField(r.owner(), r.name(), r.desc(), classes);
            String c = fk == null ? null : staticTypes.get(fk);
            return c == null || mk.equals(UnreachableHierarchy.resolveMethod(c, sig, classes));
        }
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(r);
        if (slot != null && slot > 0) {
            boolean anyStore = false;
            for (int j = 1; j < rPos; j++) {
                if (!slot.equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(j)))) continue;
                anyStore = true;
                if (insns.get(j - 1).op() != 178) return true;
                String fk = UnreachableHierarchy.resolveField(insns.get(j - 1).owner(),
                        insns.get(j - 1).name(), insns.get(j - 1).desc(), classes);
                String c = fk == null ? null : staticTypes.get(fk);
                if (c == null || mk.equals(UnreachableHierarchy.resolveMethod(c, sig, classes))) {
                    return true;
                }
            }
            if (anyStore) return false;
        }
        return true;
    }

    private static boolean isWrapperOnlyByGates(String wk, Set<String> gcGates,
            Map<String, String> staticTypes, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            int depth) {
        if (depth > 2) return false;
        UnreachableClassFile.Mth wm = UnreachableFreshInstanceProofs.methodOf(wk, classes);
        if (wm == null || wm.insns().size() > 8
                || (!wm.desc().endsWith(";IIII)Z") && !wm.desc().endsWith(";III)Z"))) return false;
        String wSig = wm.sig();
        int sites = 0;
        for (String ck : reachable) {
            if (ck.equals(wk)) continue;
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !wSig.equals(ins.name() + ins.desc())) continue;
                if (!canReachTarget(insns, i, targets, wk, wSig, staticTypes,
                        classes, instantiated, dispatch)) continue;
                sites++;
                if (gcGates.contains(ck)) continue;
                if (!isWrapperOnlyByGates(ck, gcGates, staticTypes, classes, reachable, instantiated,
                        cfgs, dispatch, depth + 1)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean callerChecksIsAir(List<UnreachableClassFile.Insn> insns, int idx,
            Set<String> airMethods, Map<String, UnreachableClassFile.Cls> classes) {
        int callPc = insns.get(idx).pc();
        for (int j = idx - 1; j >= Math.max(1, idx - 36); j--) {
            if (insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > callPc
                    && insns.get(j - 1).op() == 182 && "(III)Z".equals(insns.get(j - 1).desc())
                    && airMethods.contains(UnreachableHierarchy.resolveMethod(
                            insns.get(j - 1).owner(), insns.get(j - 1).name() + "(III)Z", classes))) {
                return true;
            }
        }
        return false;
    }
}
