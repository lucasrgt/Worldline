import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound bytecode proof for redundant {@code canPlaceBlockAt} checks that immediately follow
 * {@code world.isAirBlock(x, y, z) && world.getBlockId(x, y - 1, z) == opaqueBlock.blockID}.
 */
final class UnreachablePlaceProofs {
    private UnreachablePlaceProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> staticTypes = UnreachableStaticIds.resolveStaticFieldTypes(classes);
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i + 22 < insns.size(); i++) {
                if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 21)) continue;
                Integer wSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i));
                Integer xs = UnreachableHierarchy.intLoadSlot(insns.get(i + 1));
                Integer ys = UnreachableHierarchy.intLoadSlot(insns.get(i + 2));
                Integer zs = UnreachableHierarchy.intLoadSlot(insns.get(i + 3));
                UnreachableClassFile.Insn isAir = insns.get(i + 4);
                if (wSlot == null || xs == null || ys == null || zs == null || isAir.op() != 182
                        || !"(III)Z".equals(isAir.desc()) || insns.get(i + 5).op() != 153) continue;
                if (!wSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i + 6)))
                        || !xs.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 7)))
                        || !ys.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 8)))
                        || insns.get(i + 9).op() != 4 || insns.get(i + 10).op() != 100
                        || !zs.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 11)))) continue;
                UnreachableClassFile.Insn getId = insns.get(i + 12);
                if (getId.op() != 182 || !"(III)I".equals(getId.desc())
                        || !isAir.owner().equals(getId.owner()) || insns.get(i + 13).op() != 178
                        || insns.get(i + 14).op() != 180 || insns.get(i + 15).op() != 160
                        || insns.get(i + 16).op() != 178
                        || !wSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i + 17)))
                        || !xs.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 18)))
                        || !ys.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 19)))
                        || !zs.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 20)))) continue;
                UnreachableClassFile.Insn canPlace = insns.get(i + 21);
                if (canPlace.op() != 182 || insns.get(i + 22).op() != 153) continue;
                String bc = staticTypes.get(staticKey(insns.get(i + 13)));
                String pc = staticTypes.get(staticKey(insns.get(i + 16)));
                if (bc != null && pc != null && verifyAirAndBelowImpliesCanPlace(
                        isAir, getId, canPlace, bc, pc, classes, staticTypes)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 22,
                            new UnreachableCfg.GuardReason("implied-can-place", pc, false));
                }
            }
        }
    }

    private static boolean verifyAirAndBelowImpliesCanPlace(UnreachableClassFile.Insn isAir,
            UnreachableClassFile.Insn getId, UnreachableClassFile.Insn canPlace, String belowCls,
            String placeCls, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, String> staticTypes) {
        String airRes = UnreachableHierarchy.resolveMethod(
                isAir.owner(), isAir.name() + isAir.desc(), classes);
        UnreachableClassFile.Mth airM = airRes != null
                ? UnreachableFreshInstanceProofs.methodOf(airRes, classes) : null;
        if (airM == null || airM.insns().size() < 9 || airM.insns().get(4).op() != 182
                || !getId.name().equals(airM.insns().get(4).name())
                || airM.insns().get(5).op() != 154 || airM.insns().get(6).op() != 4) return false;
        String cpRes = UnreachableHierarchy.resolveMethod(
                placeCls, canPlace.name() + canPlace.desc(), classes);
        UnreachableClassFile.Mth cpM = cpRes != null
                ? UnreachableFreshInstanceProofs.methodOf(cpRes, classes) : null;
        if (cpM == null || cpM.insns().size() < 10 || cpM.insns().get(4).op() != 182
                || !getId.name().equals(cpM.insns().get(4).name())) return false;
        UnreachableClassFile.Insn opqCall = findOpaqueCall(cpM, getId.owner());
        if (opqCall == null) return false;
        String opqRes = UnreachableHierarchy.resolveMethod(
                opqCall.owner(), opqCall.name() + opqCall.desc(), classes);
        UnreachableClassFile.Mth opqM = opqRes != null
                ? UnreachableFreshInstanceProofs.methodOf(opqRes, classes) : null;
        if (opqM == null) return false;
        opqM = unwrapStaticIdHelper(opqM, getId, classes);
        if (opqM == null || opqM.insns().size() < 10) return false;
        String matSig = null, blkSig = null, matOwner = null, blkOwner = null;
        for (UnreachableClassFile.Insn ins : opqM.insns()) {
            if (ins.op() == 182 && "()Z".equals(ins.desc())) {
                if (matSig == null) { matOwner = ins.owner(); matSig = ins.name() + ins.desc(); }
                else if (blkSig == null) { blkOwner = ins.owner(); blkSig = ins.name() + ins.desc(); }
            }
        }
        if (matSig == null || blkSig == null
                || !UnreachableHierarchy.isSubtype(belowCls, blkOwner, classes)) return false;
        String normRes = UnreachableHierarchy.resolveMethod(belowCls, blkSig, classes);
        UnreachableClassFile.Mth normM = normRes != null
                ? UnreachableFreshInstanceProofs.methodOf(normRes, classes) : null;
        if (normM == null || normM.insns().size() != 2 || normM.insns().get(0).op() != 4
                || normM.insns().get(1).op() != 172) return false;
        return belowMaterialIsOpaque(belowCls, matOwner, matSig, classes, staticTypes);
    }

    private static UnreachableClassFile.Insn findOpaqueCall(UnreachableClassFile.Mth cpM,
            String worldOwner) {
        List<UnreachableClassFile.Insn> insns = cpM.insns();
        for (int k = 6; k < insns.size() - 2; k++) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if (ins.op() == 182 && worldOwner.equals(ins.owner()) && "(III)Z".equals(ins.desc())
                    && insns.get(k - 2).op() == 100 && insns.get(k - 3).op() == 4
                    && insns.get(k + 1).op() == 153 && insns.get(k + 2).op() == 4) {
                return ins;
            }
        }
        return null;
    }

    private static UnreachableClassFile.Mth unwrapStaticIdHelper(UnreachableClassFile.Mth opqM,
            UnreachableClassFile.Insn getId, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = opqM.insns();
        if (insns.size() != 7 || insns.get(0).op() != 42 || insns.get(1).op() != 27
                || insns.get(2).op() != 28 || insns.get(3).op() != 29) return opqM;
        UnreachableClassFile.Insn idCall = insns.get(4), helper = insns.get(5);
        if (idCall.op() != 182 || !(getId.name() + getId.desc()).equals(idCall.name() + idCall.desc())
                || helper.op() != 184 || !"(I)Z".equals(helper.desc())
                || insns.get(6).op() != 172) return opqM;
        UnreachableClassFile.Mth target = UnreachableFreshInstanceProofs.methodOf(
                helper.owner() + "#" + helper.name() + helper.desc(), classes);
        if (target == null || target.insns().size() < 10) return null;
        List<UnreachableClassFile.Insn> ti = target.insns();
        if (ti.get(0).op() != 178 || ti.get(1).op() != 26 || ti.get(2).op() != 50) return null;
        return target;
    }

    private static boolean belowMaterialIsOpaque(String belowCls, String matOwner, String matSig,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, String> staticTypes) {
        UnreachableClassFile.Cls bc = classes.get(belowCls);
        if (bc == null) return false;
        for (UnreachableClassFile.Mth init : bc.methods()) {
            if (!"<init>".equals(init.name())) continue;
            for (UnreachableClassFile.Insn ins : init.insns()) {
                if (ins.op() == 178 && ("L" + matOwner + ";").equals(ins.desc())) {
                    String mk = staticKey(ins);
                    if (matOwner.equals(staticTypes.get(mk))) {
                        String mr = UnreachableHierarchy.resolveMethod(matOwner, matSig, classes);
                        UnreachableClassFile.Mth mm = mr != null
                                ? UnreachableFreshInstanceProofs.methodOf(mr, classes) : null;
                        if (mm != null && isMatOpaqueTrueForPlainNew(mm, mk, classes)) return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isMatOpaqueTrueForPlainNew(UnreachableClassFile.Mth moM,
            String matFieldKey, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = moM.insns();
        if (insns.size() == 2 && insns.get(0).op() == 4 && insns.get(1).op() == 172) return true;
        if (insns.size() < 7 || insns.get(0).op() != 42 || insns.get(1).op() != 180
                || insns.get(2).op() != 153 || insns.get(3).op() != 3 || insns.get(4).op() != 172
                || insns.get(5).op() != 42 || insns.get(6).op() != 182) return false;
        String sr = UnreachableHierarchy.resolveMethod(
                insns.get(6).owner(), insns.get(6).name() + insns.get(6).desc(), classes);
        UnreachableClassFile.Mth sm = sr != null
                ? UnreachableFreshInstanceProofs.methodOf(sr, classes) : null;
        if (sm == null || sm.insns().size() != 2 || sm.insns().get(0).op() != 4
                || sm.insns().get(1).op() != 172) return false;
        String mo = matFieldKey.substring(0, matFieldKey.indexOf('#'));
        String fn = matFieldKey.substring(matFieldKey.indexOf('#') + 1, matFieldKey.indexOf(':'));
        UnreachableClassFile.Mth cl = UnreachableFreshInstanceProofs.methodOf(
                mo + "#<clinit>()V", classes);
        if (cl == null) return false;
        List<UnreachableClassFile.Insn> ci = cl.insns();
        for (int i = 2; i < ci.size(); i++) {
            if (ci.get(i).op() == 179 && fn.equals(ci.get(i).name())) {
                return ci.get(i - 1).op() == 183 && "<init>".equals(ci.get(i - 1).name());
            }
        }
        return false;
    }

    private static String staticKey(UnreachableClassFile.Insn ins) {
        return ins.owner() + "#" + ins.name() + ":" + ins.desc();
    }
}
