import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 single-chunk XZ sub-box caller proof, plus delegation to duplicate dominating
 * pure-map-contains guard proofs.
 */
final class UnreachablePhase4SubboxProofs {
    private UnreachablePhase4SubboxProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findSingleChunkSubboxGuards(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4MapProofs.findDuplicateMapContainsGuards(classes, reachable, cfgs, out);
    }

    private static void findSingleChunkSubboxGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (!mk.endsWith("(IIIIII)[B")
                    || UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            if (!allCallersSingleChunkXz(mk, classes, reachable, instantiated, cfgs, dispatch)) {
                continue;
            }
            emitSubboxXzGuards(mk, m, cfg, out);
        }
    }

    private static boolean allCallersSingleChunkXz(String mk,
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
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(mk)) continue;
                sites++;
                if (!isForwardingSubboxWrapper(ck, cm, insns, i, classes, reachable, cfgs)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean isForwardingSubboxWrapper(String wk, UnreachableClassFile.Mth wm,
            List<UnreachableClassFile.Insn> insns, int callIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (!"<init>".equals(wm.name()) || !wm.desc().startsWith("(IIIIII") || callIdx < 6) {
            return false;
        }
        for (int a = 0; a < 6; a++) {
            if (!Integer.valueOf(a + 1).equals(
                    UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 6 + a)))) return false;
        }
        String wOwner = wk.substring(0, wk.indexOf('#')), wSig = wm.name() + wm.desc();
        int outerSites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ci = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < ci.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = ci.get(i);
                if (ins.op() != 183 || !wOwner.equals(ins.owner())
                        || !wSig.equals(ins.name() + ins.desc())) continue;
                outerSites++;
                if (!isSingleChunkXzCall(ci, i, targets, classes, reachable, cfgs)) return false;
            }
        }
        return outerSites > 0;
    }

    private static boolean isSingleChunkXzCall(List<UnreachableClassFile.Insn> insns, int callIdx,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        int pCount = UnreachableRefFieldProofs.paramDescs(insns.get(callIdx).desc()).size();
        int p0 = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 0, pCount, targets);
        int p2 = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 2, pCount, targets);
        int p3 = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 3, pCount, targets);
        int p5 = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 5, pCount, targets);
        if (p0 < 0 || p2 < 0 || p3 < 0 || p5 < 0) return false;
        Integer sxC = UnreachableHierarchy.intConstOf(insns.get(p3));
        Integer szC = UnreachableHierarchy.intConstOf(insns.get(p5));
        if (sxC != null && sxC == 16 && szC != null && szC == 16
                && isMul16(insns, p0) && isMul16(insns, p2)) return true;
        Integer xSlot = UnreachableHierarchy.intLoadSlot(insns.get(p0));
        Integer zSlot = UnreachableHierarchy.intLoadSlot(insns.get(p2));
        Integer sxSlot = UnreachableHierarchy.intLoadSlot(insns.get(p3));
        Integer szSlot = UnreachableHierarchy.intLoadSlot(insns.get(p5));
        if (xSlot == null || zSlot == null || sxSlot == null || szSlot == null) return false;
        String loX = findChunkOffsetField(insns, callIdx, xSlot, classes);
        String loZ = findChunkOffsetField(insns, callIdx, zSlot, classes);
        String hiX = findDiffHiField(insns, callIdx, sxSlot, loX, classes);
        String hiZ = findDiffHiField(insns, callIdx, szSlot, loZ, classes);
        if (loX == null || loZ == null || hiX == null || hiZ == null) return false;
        return fieldMasked15ViaCallers(loX, classes, reachable, cfgs)
                && fieldMasked15ViaCallers(hiX, classes, reachable, cfgs)
                && fieldMasked15ViaCallers(loZ, classes, reachable, cfgs)
                && fieldMasked15ViaCallers(hiZ, classes, reachable, cfgs);
    }

    private static boolean isMul16(List<UnreachableClassFile.Insn> insns, int idx) {
        return idx >= 2 && insns.get(idx).op() == 104
                && Integer.valueOf(16).equals(UnreachableHierarchy.intConstOf(insns.get(idx - 1)));
    }

    private static String findChunkOffsetField(List<UnreachableClassFile.Insn> insns, int before,
            int dstSlot, Map<String, UnreachableClassFile.Cls> classes) {
        for (int i = before - 1; i >= 6; i--) {
            if (!Integer.valueOf(dstSlot).equals(UnreachableHierarchy.intStoreSlot(insns.get(i)))) {
                continue;
            }
            if (insns.get(i - 1).op() == 96 && insns.get(i - 2).op() == 104
                    && Integer.valueOf(16).equals(UnreachableHierarchy.intConstOf(insns.get(i - 3)))
                    && insns.get(i - 6).op() == 180) {
                return UnreachableHierarchy.resolveField(
                        insns.get(i - 6).owner(), insns.get(i - 6).name(), "I", classes);
            }
        }
        return null;
    }

    private static String findDiffHiField(List<UnreachableClassFile.Insn> insns, int before,
            int dstSlot, String loField, Map<String, UnreachableClassFile.Cls> classes) {
        if (loField == null) return null;
        for (int i = before - 1; i >= 7; i--) {
            if (!Integer.valueOf(dstSlot).equals(UnreachableHierarchy.intStoreSlot(insns.get(i)))) {
                continue;
            }
            if (insns.get(i - 1).op() == 96 && insns.get(i - 2).op() == 4
                    && insns.get(i - 3).op() == 100 && insns.get(i - 4).op() == 180
                    && insns.get(i - 6).op() == 180 && loField.equals(UnreachableHierarchy.resolveField(
                            insns.get(i - 4).owner(), insns.get(i - 4).name(), "I", classes))) {
                return UnreachableHierarchy.resolveField(
                        insns.get(i - 6).owner(), insns.get(i - 6).name(), "I", classes);
            }
        }
        return null;
    }

    private static boolean fieldMasked15ViaCallers(String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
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
                int srcPos = i - 1;
                if (srcPos >= 1 && insns.get(srcPos).op() == 90) srcPos--;
                else if (srcPos >= 2 && insns.get(srcPos).op() == 181
                        && insns.get(srcPos - 1).op() == 90) srcPos -= 2;
                Integer ld = srcPos >= 0 ? UnreachableHierarchy.intLoadSlot(insns.get(srcPos)) : null;
                int pIdx = ld != null ? UnreachablePhase4RangeProofs.paramIdxOf(m, ld) : -1;
                if (pIdx < 0 || !allCallersPassAnd15(mk, pIdx, classes, reachable, cfgs)) return false;
            }
        }
        return writes > 0;
    }

    private static boolean allCallersPassAnd15(String targetMk, int argIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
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
                if ((ins.op() != 182 && ins.op() != 183) || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!targetMk.equals(UnreachableHierarchy.resolveMethod(
                        ins.owner(), sig, classes))) continue;
                sites++;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, argIdx,
                        UnreachableRefFieldProofs.paramDescs(ins.desc()).size(), targets);
                if (pos < 1 || insns.get(pos).op() != 126 || !Integer.valueOf(15).equals(
                        UnreachableHierarchy.intConstOf(insns.get(pos - 1)))) return false;
            }
        }
        return sites > 0;
    }

    private static void emitSubboxXzGuards(String mk, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 2; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            int op = insns.get(i).op();
            if (op == 156 && i + 2 < insns.size() && insns.get(i + 1).op() == 3) {
                Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (ld != null && ld.equals(UnreachableHierarchy.intStoreSlot(insns.get(i + 2)))
                        && hasPriorSubMul16(insns, i, ld)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("single-chunk-subbox", "xz>=0", true));
                }
            } else if (op == 164 && i + 2 < insns.size()) {
                Integer c = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i - 2));
                Integer c2 = UnreachableHierarchy.intConstOf(insns.get(i + 1));
                if (c != null && c == 16 && c2 != null && c2 == 16 && ld != null
                        && ld.equals(UnreachableHierarchy.intStoreSlot(insns.get(i + 2)))
                        && hasPriorSubMul16(insns, i, ld)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("single-chunk-subbox", "xz<=16", true));
                }
            }
        }
    }

    private static boolean hasPriorSubMul16(List<UnreachableClassFile.Insn> insns, int before,
            int slot) {
        for (int j = before - 1; j >= Math.max(4, before - 20); j--) {
            if (Integer.valueOf(slot).equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))
                    && insns.get(j - 1).op() == 100 && insns.get(j - 2).op() == 104
                    && Integer.valueOf(16).equals(
                            UnreachableHierarchy.intConstOf(insns.get(j - 3)))) return true;
        }
        return false;
    }
}
