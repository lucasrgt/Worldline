import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ positive block-ID placement guard ({@code canBlockBePlacedAt} arg0 {@code >= 1}).
 */
final class UnreachablePhase4PlaceIdProofs {
    private UnreachablePhase4PlaceIdProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> fieldRanges, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> blockIds = UnreachablePhase4BlockProofs.findDistinctClinitTableSlot(
                classes, reachable, cfgs, null);
        Set<String> posIdFields = findPositiveBlockIdFields(classes, reachable, cfgs, blockIds);
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !"(IIIIZI)Z".equals(m.desc())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 158
                        || !Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))) {
                    continue;
                }
                if (allCallersPassPositiveArg0(mk, posIdFields, classes, reachable, instantiated,
                        cfgs, fieldRanges, dispatch)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("place-id-pos", "arg0>=1", false));
                }
            }
        }
    }

    private static Set<String> findPositiveBlockIdFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Integer> blockIds) {
        Set<String> out = new HashSet<>();
        if (blockIds.isEmpty()) return out;
        for (int v : blockIds.values()) if (v == 0 || v < -1) return out;
        for (String mk : reachable) {
            if (!mk.contains("#<init>(I")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (insns.get(i).op() == 181 && "I".equals(insns.get(i).desc())
                        && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))
                        && insns.get(i - 2).op() == 42) {
                    String fk = UnreachableHierarchy.resolveField(
                            insns.get(i).owner(), insns.get(i).name(), "I", classes);
                    if (fk != null && hasAnySubIn(insns.get(i).owner(), blockIds, classes)
                            && writtenOnlyInInit(fk, classes, reachable, cfgs)) out.add(fk);
                }
            }
        }
        return out;
    }

    private static boolean hasAnySubIn(String owner, Map<String, Integer> blockIds,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String k : blockIds.keySet()) {
            if (UnreachableHierarchy.isSubtype(k, owner, classes)) return true;
        }
        return false;
    }

    private static boolean writtenOnlyInInit(String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                if (cfg.live().get(i) && m.insns().get(i).op() == 181
                        && fk.equals(UnreachableHierarchy.resolveField(
                                m.insns().get(i).owner(), m.insns().get(i).name(), "I", classes))
                        && !"<init>".equals(m.name())) return false;
            }
        }
        return true;
    }

    private static boolean allCallersPassPositiveArg0(String mk, Set<String> posIdFields,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> fieldRanges, Map<String, List<String>> dispatch) {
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
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(mk)) continue;
                sites++;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, 0, 6, targets);
                if (pos < 0 || insns.get(pos).op() != 180 || !"I".equals(insns.get(pos).desc())) {
                    return false;
                }
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(pos).owner(), insns.get(pos).name(), "I", classes);
                if (fk == null) return false;
                if (posIdFields.contains(fk)) continue;
                int[] fr = fieldRanges.get(fk);
                if (fr != null && fr[0] >= 1) continue;
                if (hasEarlyZeroReturn(insns, i, fk, classes)
                        && isNonNegField(fk, posIdFields, classes, reachable, cfgs, fieldRanges)) continue;
                if (!isPositiveFieldByCtor(fk, posIdFields, classes, reachable, cfgs, fieldRanges)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean hasEarlyZeroReturn(List<UnreachableClassFile.Insn> insns, int callIdx,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        for (int j = 2; j < Math.min(10, callIdx); j++) {
            if (insns.get(j).op() == 154 && insns.get(j - 1).op() == 180 && insns.get(j - 2).op() == 42
                    && fk.equals(UnreachableHierarchy.resolveField(
                            insns.get(j - 1).owner(), insns.get(j - 1).name(), "I", classes))) {
                int tgt = pcToIdx(insns, insns.get(j).branchTargets()[0]);
                if (tgt > j && insns.get(tgt - 1).op() == 177) return true;
            }
        }
        return false;
    }

    private static int pcToIdx(List<UnreachableClassFile.Insn> insns, int pc) {
        for (int i = 0; i < insns.size(); i++) if (insns.get(i).pc() == pc) return i;
        return -1;
    }

    private static boolean isNonNegField(String fk, Set<String> posIdFields,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fieldRanges) {
        int[] fr = fieldRanges.get(fk);
        if (fr != null && fr[0] >= 0) return true;
        int writes = 0;
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), "I", classes))) continue;
                writes++;
                if (i >= 2 && insns.get(i - 1).op() == 126
                        && Integer.valueOf(255).equals(UnreachableHierarchy.intConstOf(insns.get(i - 2)))) {
                    continue;
                }
                if ("<init>".equals(m.name())
                        && UnreachableHierarchy.intLoadSlot(insns.get(i - 1)) != null
                        && allInitCallersPassPosField(mk, insns.get(i - 1), posIdFields, classes,
                                reachable, cfgs)) continue;
                return false;
            }
        }
        return writes > 0;
    }

    private static boolean allInitCallersPassPosField(String ctorMk, UnreachableClassFile.Insn loadIns,
            Set<String> posIdFields, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Integer slot = UnreachableHierarchy.intLoadSlot(loadIns);
        if (slot == null) return false;
        String cOwner = ctorMk.substring(0, ctorMk.indexOf('#'));
        String sig = ctorMk.substring(ctorMk.indexOf('#') + 1);
        List<String> pds = UnreachableRefFieldProofs.paramDescs(sig.substring(sig.indexOf('(')));
        int argIdx = slotToParamIdx(pds, slot);
        if (argIdx < 0) return false;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 183
                        || !cOwner.equals(insns.get(i).owner())
                        || !sig.equals(insns.get(i).name() + insns.get(i).desc())) continue;
                sites++;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, argIdx, pds.size(), targets);
                if (pos < 0 || insns.get(pos).op() != 180) return false;
                String sfk = UnreachableHierarchy.resolveField(
                        insns.get(pos).owner(), insns.get(pos).name(), "I", classes);
                if (sfk == null || !posIdFields.contains(sfk)) return false;
            }
        }
        return sites > 0;
    }

    private static int slotToParamIdx(List<String> pds, int slot) {
        int cur = 1;
        for (int i = 0; i < pds.size(); i++) {
            if (cur == slot) return i;
            cur += ("D".equals(pds.get(i)) || "J".equals(pds.get(i))) ? 2 : 1;
        }
        return -1;
    }

    private static boolean isPositiveFieldByCtor(String fk, Set<String> posIdFields,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fieldRanges) {
        int writes = 0;
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), "I", classes))) continue;
                writes++;
                if (insns.get(i - 1).op() == 180 && "I".equals(insns.get(i - 1).desc())) {
                    String src = UnreachableHierarchy.resolveField(
                            insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes);
                    int[] sfr = src == null ? null : fieldRanges.get(src);
                    if ((src != null && posIdFields.contains(src)) || (sfr != null && sfr[0] >= 1)) continue;
                }
                if (i >= 3 && insns.get(i - 1).op() == 96
                        && Integer.valueOf(256).equals(UnreachableHierarchy.intConstOf(insns.get(i - 2)))
                        && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 3)))
                        && "<init>".equals(m.name())
                        && allCtorCallersGe(mk, -255, posIdFields, classes, reachable, cfgs)) continue;
                return false;
            }
        }
        return writes > 0;
    }

    private static boolean allCtorCallersGe(String ctorMk, int minVal, Set<String> posIdFields,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String cOwner = ctorMk.substring(0, ctorMk.indexOf('#'));
        String sig = ctorMk.substring(ctorMk.indexOf('#') + 1);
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
                if (ins.op() != 183 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(ins.owner(), cOwner, classes)) continue;
                if ("<init>".equals(cm.name())
                        && UnreachableHierarchy.isSubtype(ck.substring(0, ck.indexOf('#')), cOwner, classes)) {
                    continue;
                }
                sites++;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, 0, pds.size(), targets);
                if (pos < 0) return false;
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(pos));
                if (cv != null && cv >= minVal) continue;
                if (insns.get(pos).op() == 100 && pos >= 2
                        && Integer.valueOf(256).equals(UnreachableHierarchy.intConstOf(insns.get(pos - 1)))
                        && minVal <= -255) {
                    UnreachableClassFile.Insn lhs = insns.get(pos - 2);
                    if (lhs.op() == 180 && posIdFields.contains(UnreachableHierarchy.resolveField(
                            lhs.owner(), lhs.name(), "I", classes))) continue;
                    if (isCheckedNonNullSlot(insns, pos - 2)) continue;
                }
                return false;
            }
        }
        return sites > 0;
    }

    private static boolean isCheckedNonNullSlot(List<UnreachableClassFile.Insn> insns, int idx) {
        Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(idx));
        if (slot == null) return false;
        for (int j = idx - 1; j >= Math.max(0, idx - 22); j--) {
            if (insns.get(j).op() == 198 && j >= 2 && insns.get(j - 1).op() == 50
                    && slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 2)))) return true;
        }
        return false;
    }
}
