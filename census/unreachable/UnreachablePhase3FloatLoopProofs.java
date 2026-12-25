import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound loop-upper-bound minus positive float proof over closed JAR bytecode:
 * inside {@code for (y = lo; y < hi; y++)}, {@code (double) hi >= (double) ((float)(y + 1) - posF(m))}
 * always holds whenever {@code posF(m) > 0} for {@code m >= 0} and {@code hi} is bounded.
 */
final class UnreachablePhase3FloatLoopProofs {
    private UnreachablePhase3FloatLoopProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch, Map<String, int[]> retRange,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> posFloats = findPositiveFloatOfNonNegInt(classes, reachable);
        if (posFloats.isEmpty()) return;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            for (int i = 15; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 155) continue;
                int cmpOp = insns.get(i - 1).op();
                if ((cmpOp != 151 && cmpOp != 152) || insns.get(i - 3).op() != 135) continue;
                Integer hiSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 4));
                Integer dSlot = dloadSlot(insns.get(i - 2));
                if (hiSlot == null || dSlot == null || UnreachableBounds.anyTarget(insns, targets, i - 3, i)) {
                    continue;
                }
                if (!dSlot.equals(dstoreSlot(insns.get(i - 5))) || insns.get(i - 6).op() != 141
                        || insns.get(i - 7).op() != 102 || insns.get(i - 8).op() != 184) continue;
                String pf = insns.get(i - 8).owner() + "#" + insns.get(i - 8).name()
                        + insns.get(i - 8).desc();
                if (!posFloats.contains(pf)) continue;
                int[] argR = UnreachableRetRangeProofs.callRetRange(
                        insns.get(i - 9), classes, instantiated, dispatch, retRange);
                if (argR == null || argR[0] < 0) continue;
                Integer ySlot = findYPlusOneToFloat(insns, i - 10);
                if (ySlot != null && isBoundedIntLoop(insns, cfg, pcToIdx, ySlot, hiSlot, i)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("loop-upper-minus-pos",
                                    "hi>=y+1-" + pf, false));
                }
            }
        }
    }

    private static Set<String> findPositiveFloatOfNonNegInt(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !"(I)F".equals(m.desc())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) == 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            int n = insns.size();
            if (n < 7 || insns.get(n - 1).op() != 174) continue;
            for (int i = 0; i + 5 < n; i++) {
                if (Integer.valueOf(0).equals(UnreachableHierarchy.intLoadSlot(insns.get(i)))
                        && insns.get(i + 1).op() == 4 && insns.get(i + 2).op() == 96
                        && insns.get(i + 3).op() == 134 && insns.get(i + 5).op() == 110) {
                    Float div = UnreachableFloatArgProofs.floatConstOf(insns.get(i + 4));
                    if (div != null && div > 0.0F && div <= 1000.0F) {
                        boolean ok = true;
                        for (int j = 0; j < i; j++) {
                            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(j));
                            if (Integer.valueOf(0).equals(st)) {
                                Integer cv = j > 0 ? UnreachableHierarchy.intConstOf(insns.get(j - 1)) : null;
                                if (cv == null || cv < 0) { ok = false; break; }
                            }
                        }
                        if (ok) out.add(mk);
                    }
                }
            }
        }
        return out;
    }

    private static Integer findYPlusOneToFloat(List<UnreachableClassFile.Insn> insns, int beforeIdx) {
        for (int j = beforeIdx; j >= Math.max(3, beforeIdx - 10); j--) {
            if (insns.get(j).op() == 134 && insns.get(j - 1).op() == 96 && insns.get(j - 2).op() == 4) {
                return UnreachableHierarchy.intLoadSlot(insns.get(j - 3));
            }
        }
        return null;
    }

    private static boolean isBoundedIntLoop(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, Map<Integer, Integer> pcToIdx,
            int ySlot, int hiSlot, int useIdx) {
        for (int j = useIdx - 1; j >= 2; j--) {
            if (!cfg.live().get(j) || insns.get(j).op() != 162) continue;
            if (Integer.valueOf(ySlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 2)))
                    && Integer.valueOf(hiSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 1)))) {
                Integer exitIdx = pcToIdx.get(insns.get(j).branchTargets()[0]);
                if (exitIdx == null || exitIdx <= useIdx) continue;
                for (int k = j + 1; k < exitIdx; k++) {
                    Integer st = UnreachableHierarchy.intStoreSlot(insns.get(k));
                    if (Integer.valueOf(hiSlot).equals(st) || Integer.valueOf(ySlot).equals(st)) return false;
                }
                return true;
            }
        }
        return false;
    }

    private static Integer dloadSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 24) return ins.intVal();
        return (op >= 38 && op <= 41) ? (op - 38) : null;
    }

    private static Integer dstoreSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 57) return ins.intVal();
        return (op >= 71 && op <= 74) ? (op - 71) : null;
    }
}
