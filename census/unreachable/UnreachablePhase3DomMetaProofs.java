import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound all-external-callers dominated coordinate bitmask and sibling-id guard proofs over
 * closed JAR bytecode.
 */
final class UnreachablePhase3DomMetaProofs {
    private UnreachablePhase3DomMetaProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            int hash = mk.indexOf('#');
            String owner = mk.substring(0, hash);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || "<init>".equals(m.name())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            if (pds.size() < 4 || !pds.get(0).startsWith("L") || !"I".equals(pds.get(1))
                    || !"I".equals(pds.get(2)) || !"I".equals(pds.get(3))) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 10 || matchEntryMetaBitmask(insns, cfg) != 9) continue;
            String metaCall = insns.get(4).owner() + "#" + insns.get(4).name() + insns.get(4).desc();
            int maskVal = UnreachableHierarchy.intConstOf(insns.get(7));
            int afterDeadPc = insns.get(9).branchTargets()[0];
            if (!allCallersGuaranteeMetaZero(mk, m, metaCall, maskVal, afterDeadPc,
                    classes, reachable, instantiated, cfgs, dispatch)) continue;
            out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(9,
                    new UnreachableCfg.GuardReason("caller-meta-mask",
                            metaCall + "&" + maskVal + "==0", true));
            checkSiblingIdGuard(mk, m, cfg, classes, reachable, instantiated, cfgs, dispatch, out);
        }
    }

    private static int matchEntryMetaBitmask(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg) {
        if (!cfg.live().get(9)) return -1;
        if (!Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(0)))) return -1;
        if (!Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(insns.get(1)))
                || !Integer.valueOf(3).equals(UnreachableHierarchy.intLoadSlot(insns.get(2)))
                || !Integer.valueOf(4).equals(UnreachableHierarchy.intLoadSlot(insns.get(3)))) return -1;
        if (insns.get(4).op() != 182 || !"(III)I".equals(insns.get(4).desc())) return -1;
        Integer k = UnreachableHierarchy.intStoreSlot(insns.get(5));
        if (k == null || !k.equals(UnreachableHierarchy.intLoadSlot(insns.get(6)))) return -1;
        if (UnreachableHierarchy.intConstOf(insns.get(7)) == null || insns.get(8).op() != 126
                || insns.get(9).op() != 153) return -1;
        return 9;
    }

    private static boolean allCallersGuaranteeMetaZero(String mk, UnreachableClassFile.Mth target,
            String metaCall, int maskVal, int afterDeadPc,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        int extSites = 0;
        String tSig = target.sig();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !tSig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(ins, op, classes, instantiated, dispatch)
                        .contains(mk)) continue;
                if (ck.equals(mk)) {
                    if (ins.pc() >= afterDeadPc) return false;
                    continue;
                }
                extSites++;
                if (!callerChecksMetaZero(cm, cfg, i, metaCall, maskVal)) return false;
            }
        }
        return extSites > 0;
    }

    private static boolean callerChecksMetaZero(UnreachableClassFile.Mth cm,
            UnreachableCfg.CfgResult cfg, int callIdx, String metaCall, int maskVal) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        if (insns.size() < 10 || matchEntryMetaBitmask(insns, cfg) != 9) return false;
        String cmMeta = insns.get(4).owner() + "#" + insns.get(4).name() + insns.get(4).desc();
        if (!metaCall.equals(cmMeta) || UnreachableHierarchy.intConstOf(insns.get(7)) != maskVal) return false;
        int elsePc = insns.get(9).branchTargets()[0];
        if (insns.get(callIdx).pc() < elsePc) return false;
        int elseIdx = UnreachableLocalNullProofs.indexPcs(insns).getOrDefault(elsePc, -1);
        if (elseIdx <= 9 || insns.get(elseIdx - 1).op() != 167
                || insns.get(elseIdx - 1).branchTargets()[0] <= insns.get(callIdx).pc()) return false;
        if (callIdx < 6 || insns.get(callIdx - 6).op() != 42
                || !Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(callIdx - 5)))
                || !Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 4)))
                || !Integer.valueOf(3).equals(UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 3)))
                || !Integer.valueOf(4).equals(UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2)))) {
            return false;
        }
        return !UnreachableCallRangeProofs.writesIntSlot(insns, 2)
                && !UnreachableCallRangeProofs.writesIntSlot(insns, 3)
                && !UnreachableCallRangeProofs.writesIntSlot(insns, 4);
    }

    private static void checkSiblingIdGuard(String mk, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 10; i < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 160 || i < 9 || !isSiblingIdCheck(insns, i)) {
                continue;
            }
            String idCall = insns.get(i - 3).owner() + "#" + insns.get(i - 3).name() + insns.get(i - 3).desc();
            String idField = UnreachableHierarchy.resolveField(
                    insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes);
            if (idField == null) continue;
            if (allExtCallersGuardSibling(mk, m, idCall, idField,
                    classes, reachable, instantiated, cfgs, dispatch)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("caller-sibling-id", idCall + "==" + idField, false));
            }
        }
    }

    private static boolean isSiblingIdCheck(List<UnreachableClassFile.Insn> insns, int i) {
        return Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 9)))
                && Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 8)))
                && Integer.valueOf(3).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 7)))
                && insns.get(i - 6).op() == 4 && insns.get(i - 5).op() == 96
                && Integer.valueOf(4).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 4)))
                && insns.get(i - 3).op() == 182 && "(III)I".equals(insns.get(i - 3).desc())
                && insns.get(i - 2).op() == 42 && insns.get(i - 1).op() == 180
                && "I".equals(insns.get(i - 1).desc());
    }

    private static boolean allExtCallersGuardSibling(String mk, UnreachableClassFile.Mth target,
            String idCall, String idField, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        int ext = 0;
        String tSig = target.sig();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !tSig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(ins, op, classes, instantiated, dispatch)
                        .contains(mk)) continue;
                if (ck.equals(mk)) continue;
                ext++;
                if (!callerGuardsSiblingWithFlag(cm, cfg, i, idCall, idField, classes)) return false;
            }
        }
        return ext > 0;
    }

    private static boolean callerGuardsSiblingWithFlag(UnreachableClassFile.Mth cm,
            UnreachableCfg.CfgResult cfg, int callIdx, String idCall, String idField,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        int elsePc = insns.get(9).branchTargets()[0];
        int elseIdx = UnreachableLocalNullProofs.indexPcs(insns).getOrDefault(elsePc, -1);
        if (elseIdx < 0 || elseIdx + 14 >= callIdx || insns.get(elseIdx).op() != 3) return false;
        Integer flag = UnreachableHierarchy.intStoreSlot(insns.get(elseIdx + 1));
        int cmpIdx = elseIdx + 11;
        if (flag == null || insns.get(cmpIdx).op() != 159 || !isSiblingIdCheck(insns, cmpIdx)) return false;
        String cIdCall = insns.get(cmpIdx - 3).owner() + "#" + insns.get(cmpIdx - 3).name()
                + insns.get(cmpIdx - 3).desc();
        String cIdField = UnreachableHierarchy.resolveField(
                insns.get(cmpIdx - 1).owner(), insns.get(cmpIdx - 1).name(), "I", classes);
        if (!idCall.equals(cIdCall) || !idField.equals(cIdField)) return false;
        int okPc = insns.get(cmpIdx).branchTargets()[0];
        int okIdx = UnreachableLocalNullProofs.indexPcs(insns).getOrDefault(okPc, -1);
        if (okIdx <= cmpIdx + 2 || insns.get(okIdx - 2).op() != 4
                || !flag.equals(UnreachableHierarchy.intStoreSlot(insns.get(okIdx - 1)))) return false;
        boolean hasFlagCheck = false;
        for (int j = okIdx; j < callIdx; j++) {
            if (!cfg.live().get(j)) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(j));
            if (flag.equals(st) && (j == 0 || insns.get(j - 1).op() != 4)) return false;
            if (j + 1 < callIdx && flag.equals(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                    && insns.get(j + 1).op() == 153) {
                int notFlagPc = insns.get(j + 1).branchTargets()[0];
                int notFlagIdx = UnreachableLocalNullProofs.indexPcs(insns).getOrDefault(notFlagPc, -1);
                if (notFlagIdx > j + 1 && notFlagIdx <= callIdx
                        && insns.get(notFlagIdx - 1).op() == 167
                        && insns.get(notFlagIdx - 1).branchTargets()[0] > insns.get(callIdx).pc()) {
                    hasFlagCheck = true;
                }
            }
        }
        return hasFlagCheck;
    }
}
