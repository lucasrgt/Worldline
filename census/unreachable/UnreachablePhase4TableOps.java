import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 non-zero int-table quotient lower-bound proof.
 */
final class UnreachablePhase4TableOps {
    private UnreachablePhase4TableOps() { }

    static void findTableQuotientLowerBound(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> retRange,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> minTbl = findMinNonZeroIntArrays(classes, reachable, cfgs);
        if (minTbl.isEmpty()) return;
        Map<String, Integer> helperMinPos = findMaxTableHelpers(classes, reachable, cfgs, minTbl);
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, int[]> localRanges = findRetCallLocalRanges(insns, cfg, retRange, classes);
            for (int i = 13; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 158) continue;
                Integer qSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (qSlot == null || !qSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(i - 2)))
                        || insns.get(i - 3).op() != 108 || insns.get(i - 4).op() != 96
                        || insns.get(i - 7).op() != 96 || insns.get(i - 10).op() != 158
                        || UnreachableBounds.anyTarget(insns, targets, i - 9, i)) continue;
                Integer xSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 9));
                Integer c1 = UnreachableHierarchy.intConstOf(insns.get(i - 8));
                Integer zSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 6));
                Integer c2 = UnreachableHierarchy.intConstOf(insns.get(i - 5));
                if (xSlot == null || c1 == null || zSlot == null || c2 == null
                        || !xSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 11)))
                        || !xSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(i - 12)))) {
                    continue;
                }
                UnreachableClassFile.Insn call = insns.get(i - 13);
                String hk = (call.op() == 182 || call.op() == 183)
                        ? UnreachableHierarchy.resolveMethod(
                                call.owner(), call.name() + call.desc(), classes) : null;
                Integer minX = hk == null ? null : helperMinPos.get(hk);
                int[] zr = localRanges.get(zSlot);
                if (minX != null && zr != null && zr[0] >= 0 && c2 > 0
                        && (minX + c1) / (zr[1] + c2) >= 1) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("table-quotient-pos",
                                    "(" + minX + "+" + c1 + ")/(" + zr[1] + "+" + c2 + ")>=1",
                                    false));
                }
            }
        }
    }

    private static Map<String, Integer> findMinNonZeroIntArrays(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> mins = new HashMap<>();
        Set<String> bad = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 79) continue;
                if (insns.get(i - 3).op() != 180 && insns.get(i - 3).op() != 178) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 3).owner(), insns.get(i - 3).name(), "[I", classes);
                if (fk == null) continue;
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                if (cv == null) {
                    Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                    int pIdx = ld != null ? UnreachablePhase4RangeProofs.paramIdxOf(m, ld) : -1;
                    cv = pIdx >= 0 ? minPosCallerArg(mk, pIdx, classes, reachable, cfgs) : null;
                }
                if (cv == null || cv < 0) bad.add(fk);
                else if (cv > 0) mins.merge(fk, cv, Math::min);
            }
        }
        mins.keySet().removeAll(bad);
        return mins;
    }

    private static Integer minPosCallerArg(String targetMk, int argIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        Integer min = null;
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
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, argIdx,
                        UnreachableRefFieldProofs.paramDescs(ins.desc()).size(), targets);
                Integer cv = pos >= 0 ? UnreachableHierarchy.intConstOf(insns.get(pos)) : null;
                if (cv == null || cv < 0) return null;
                if (cv > 0) min = min == null ? cv : Math.min(min, cv);
            }
        }
        return min;
    }

    private static Map<String, Integer> findMaxTableHelpers(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Integer> tbls) {
        Map<String, Integer> out = new HashMap<>();
        for (int iter = 0; iter < 2; iter++) {
            for (String mk : reachable) {
                if (out.containsKey(mk)) continue;
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(mk);
                if (m == null || cfg == null || !m.desc().endsWith(")I")) continue;
                Integer minVal = null;
                boolean ok = true;
                List<UnreachableClassFile.Insn> insns = m.insns();
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() == 46 && i >= 2) {
                        for (int j = i - 1; j >= Math.max(0, i - 6); j--) {
                            if ((insns.get(j).op() == 180 || insns.get(j).op() == 178)
                                    && "[I".equals(insns.get(j).desc())) {
                                String fk = UnreachableHierarchy.resolveField(
                                        insns.get(j).owner(), insns.get(j).name(), "[I", classes);
                                Integer mv = fk == null ? null : tbls.get(fk);
                                if (mv == null) { ok = false; break; }
                                minVal = minVal == null ? mv : Math.min(minVal, mv);
                                break;
                            }
                        }
                    } else if (ins.op() == 182 && ins.desc().endsWith(")I")) {
                        String ck = UnreachableHierarchy.resolveMethod(
                                ins.owner(), ins.name() + ins.desc(), classes);
                        Integer mv = ck == null ? null : out.get(ck);
                        if (mv != null) minVal = minVal == null ? mv : Math.min(minVal, mv);
                    } else if (ins.op() == 96 || ins.op() == 100
                            || ins.op() == 104 || ins.op() == 108) {
                        if (i + 1 < insns.size() && insns.get(i + 1).op() == 172) ok = false;
                    }
                }
                if (ok && minVal != null) out.put(mk, minVal);
            }
        }
        return out;
    }

    private static Map<Integer, int[]> findRetCallLocalRanges(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, Map<String, int[]> retRange,
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<Integer, int[]> out = new HashMap<>();
        for (int i = 1; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st == null || insns.get(i - 1).op() != 182) continue;
            String ck = UnreachableHierarchy.resolveMethod(insns.get(i - 1).owner(),
                    insns.get(i - 1).name() + insns.get(i - 1).desc(), classes);
            int[] r = ck == null ? null : retRange.get(ck);
            if (r != null && countIntSlotWrites(insns, st) == 1) out.put(st, r);
        }
        return out;
    }

    private static int countIntSlotWrites(List<UnreachableClassFile.Insn> insns, int slot) {
        int n = 0;
        for (UnreachableClassFile.Insn ins : insns) {
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if ((st != null && st == slot) || (ins.op() == 132 && ins.intVal() == slot)) n++;
        }
        return n;
    }
}
