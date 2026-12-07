import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ freshly-placed zero-metadata proof ({@code onBlockPlaced} after 0-meta
 * {@code setBlock} with empty {@code onBlockAdded}).
 */
final class UnreachablePhase4MetaZeroProofs {
    private UnreachablePhase4MetaZeroProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> blockTypeIds = UnreachablePhase4BlockProofs
                .findDistinctClinitTableSlot(classes, reachable, cfgs, null);
        Map<String, Integer> staticBlockIds = resolveStaticBlockIds(classes, reachable);
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner) || !mk.endsWith(";IIII)V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || m.insns().size() < 9) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (!cfg.live().get(7) || insns.get(4).op() != 182 || !"(III)I".equals(insns.get(4).desc())
                    || insns.get(7).op() != 153) continue;
            Integer mSlot = UnreachableHierarchy.intStoreSlot(insns.get(5));
            if (mSlot == null || !mSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(6)))) continue;
            Integer ownerId = blockTypeIds.get(owner);
            if (allOnPlacedCallersSetZeroMeta(mk, owner, ownerId, staticBlockIds, classes,
                    reachable, instantiated, cfgs, dispatch)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(7,
                        new UnreachableCfg.GuardReason("placed-meta-zero", "meta==0", true));
            }
        }
    }

    private static boolean allOnPlacedCallersSetZeroMeta(String mk, String owner, Integer ownerId,
            Map<String, Integer> staticBlockIds, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        String sig = mk.substring(mk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(mk)) continue;
                sites++;
                if (!precededByZeroMetaSetBlock(insns, i, owner, ownerId, staticBlockIds,
                        classes, reachable, instantiated, cfgs)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean precededByZeroMetaSetBlock(List<UnreachableClassFile.Insn> insns,
            int idx, String blockOwner, Integer ownerId, Map<String, Integer> staticBlockIds,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (int j = idx - 1; j >= Math.max(0, idx - 22); j--) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.op() == 182 && "(IIII)Z".equals(ins.desc())
                    && !hasNonEmptyOnBlockAdded(ins, blockOwner, classes)) return true;
            if (ins.op() == 182 && "(IIIII)Z".equals(ins.desc()) && j >= 1) {
                boolean zeroArg = insns.get(j - 1).op() == 3
                        || returnsZeroForBlockId(insns.get(j - 1), ownerId, staticBlockIds,
                                classes, reachable, instantiated, cfgs);
                if (zeroArg && !hasNonEmptyOnBlockAdded(ins, blockOwner, classes)) return true;
            }
        }
        return false;
    }

    private static boolean returnsZeroForBlockId(UnreachableClassFile.Insn call, Integer blockId,
            Map<String, Integer> staticBlockIds, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (call.op() != 182 || !"(I)I".equals(call.desc())) return false;
        String gk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + "(I)I", classes);
        UnreachableClassFile.Mth gm = gk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(gk, classes);
        if (gm == null || gm.insns().size() != 2 || gm.insns().get(0).op() != 3
                || gm.insns().get(1).op() != 172 || blockId == null || blockId <= 0) return false;
        for (String sub : instantiated) {
            if (sub.equals(call.owner()) || !UnreachableHierarchy.isSubtype(sub, call.owner(), classes)) {
                continue;
            }
            if (gk.equals(UnreachableHierarchy.resolveMethod(sub, call.name() + "(I)I", classes))) {
                continue;
            }
            if (subclassCanWrapBlockId(sub, blockId, staticBlockIds, classes, reachable, cfgs)) {
                return false;
            }
        }
        return true;
    }

    private static boolean subclassCanWrapBlockId(String sub, int blockId,
            Map<String, Integer> staticBlockIds, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 183
                        || !"<init>".equals(insns.get(i).name())
                        || !sub.equals(insns.get(i).owner())) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(insns.get(i).desc());
                if (pds.isEmpty() || !"I".equals(pds.get(0))) return true;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, 0, pds.size(), targets);
                if (pos < 0) return true;
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(pos));
                if (cv != null) { if (cv + 256 == blockId) return true; continue; }
                if (insns.get(pos).op() == 100 && pos >= 3
                        && Integer.valueOf(256).equals(UnreachableHierarchy.intConstOf(insns.get(pos - 1)))
                        && insns.get(pos - 2).op() == 180 && insns.get(pos - 3).op() == 178) {
                    String bfk = UnreachableHierarchy.resolveField(insns.get(pos - 3).owner(),
                            insns.get(pos - 3).name(), insns.get(pos - 3).desc(), classes);
                    Integer bid = bfk == null ? null : staticBlockIds.get(bfk);
                    if (bid == null || bid == blockId) return true;
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    private static Map<String, Integer> resolveStaticBlockIds(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Integer> out = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.endsWith("#<clinit>()V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                if (insns.get(i).op() != 179 || !insns.get(i).desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null) continue;
                for (int j = i - 1; j >= Math.max(0, i - 18); j--) {
                    if (insns.get(j).op() == 179) break;
                    if (insns.get(j).op() == 183 && "<init>".equals(insns.get(j).name())) {
                        Integer cv = UnreachablePhase4BlockProofs.resolveAllocId(
                                insns.get(j), insns, j, targets, classes);
                        if (cv != null) out.put(fk, cv);
                        break;
                    }
                }
            }
        }
        return out;
    }

    private static boolean hasNonEmptyOnBlockAdded(UnreachableClassFile.Insn setCall,
            String blockOwner, Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(
                setCall.owner(), setCall.name() + setCall.desc(), classes);
        Set<String> onAdded = new HashSet<>();
        collectBlockHookSigs(rk, classes, onAdded, 0);
        for (String hookSig : onAdded) {
            String hk = UnreachableHierarchy.resolveMethod(blockOwner, hookSig, classes);
            UnreachableClassFile.Mth hm = hk == null ? null
                    : UnreachableFreshInstanceProofs.methodOf(hk, classes);
            if (hm != null && (hm.insns().size() != 1 || hm.insns().get(0).op() != 177)) return true;
        }
        return false;
    }

    private static void collectBlockHookSigs(String mk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> out, int depth) {
        if (mk == null || depth > 3) return;
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() != 182) continue;
            if (ins.desc().startsWith("(L") && ins.desc().endsWith(";III)V")) out.add(ins.name() + ins.desc());
            else if ("(IIIII)Z".equals(ins.desc()) || "(IIII)Z".equals(ins.desc())) {
                collectBlockHookSigs(UnreachableHierarchy.resolveMethod(
                        ins.owner(), ins.name() + ins.desc(), classes), classes, out, depth + 1);
            }
        }
    }
}
