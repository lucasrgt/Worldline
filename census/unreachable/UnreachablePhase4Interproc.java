import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 dereferenced-before-add list elements non-null proof, plus delegation to
 * fresh-or-cleared argument flag proofs.
 */
final class UnreachablePhase4Interproc {
    private UnreachablePhase4Interproc() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findDerefedListElemNonNull(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4FlagProofs.findFreshOrClearedArgBool(
                classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findDerefedListElemNonNull(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> nonNullListGetters = new HashSet<>();
        for (String mk : reachable) {
            if (!mk.endsWith(")Ljava/util/List;")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m != null && cfg != null && returnsFreshDerefedArrayList(m, cfg)) {
                nonNullListGetters.add(mk);
            }
        }
        if (nonNullListGetters.isEmpty()) return;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !m.desc().endsWith(")V")) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            if (pds.size() != 1 || !pds.get(0).startsWith("L")) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 2 || !cfg.live().get(1)
                    || !Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(0)))
                    || (insns.get(1).op() != 198 && insns.get(1).op() != 199)) continue;
            if (allCallersPassNonNullListElem(
                    mk, nonNullListGetters, classes, reachable, instantiated, cfgs, dispatch)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(1,
                        new UnreachableCfg.GuardReason(
                                "derefed-list-elem", "arg0!=null", insns.get(1).op() == 199));
            }
        }
    }

    private static boolean returnsFreshDerefedArrayList(UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Integer listSlot = null;
        int adds = 0;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 183 && "java/util/ArrayList".equals(ins.owner())
                    && "<init>".equals(ins.name()) && i + 1 < insns.size()) {
                listSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i + 1));
            } else if (ins.op() == 176) {
                if (listSlot == null || i < 1 || !listSlot.equals(
                        UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) return false;
            } else if ((ins.op() == 182 || ins.op() == 185) && "add".equals(ins.name()) && i >= 2) {
                if (listSlot == null || !listSlot.equals(
                        UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2)))) continue;
                Integer elem = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                if (elem == null || !derefedBeforeInSameBlock(insns, i - 1, elem)) return false;
                adds++;
            }
        }
        return listSlot != null && adds > 0;
    }

    private static boolean derefedBeforeInSameBlock(List<UnreachableClassFile.Insn> insns,
            int addArgIdx, int elemSlot) {
        for (int j = addArgIdx - 1; j >= Math.max(0, addArgIdx - 28); j--) {
            if (Integer.valueOf(elemSlot).equals(
                    UnreachableFreshInstanceProofs.astoreSlot(insns.get(j)))) return false;
            if (Integer.valueOf(elemSlot).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(j)))
                    && j + 1 < addArgIdx
                    && (insns.get(j + 1).op() == 180 || insns.get(j + 1).op() == 182)) return true;
        }
        return false;
    }

    private static boolean allCallersPassNonNullListElem(String targetMk, Set<String> nnGetters,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                if (!argFromNonNullListGet(insns, i - 1, nnGetters, classes)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean argFromNonNullListGet(List<UnreachableClassFile.Insn> insns, int argIdx,
            Set<String> nnGetters, Map<String, UnreachableClassFile.Cls> classes) {
        int getIdx = insns.get(argIdx).op() == 192 ? argIdx - 1 : argIdx;
        if (getIdx < 2 || insns.get(getIdx).op() != 185
                || !"get".equals(insns.get(getIdx).name())) return false;
        Integer listSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(getIdx - 2));
        if (listSlot == null) return false;
        for (int j = getIdx - 3; j >= 1; j--) {
            if (listSlot.equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(j)))
                    && insns.get(j - 1).op() == 182) {
                String gk = UnreachableHierarchy.resolveMethod(insns.get(j - 1).owner(),
                        insns.get(j - 1).name() + insns.get(j - 1).desc(), classes);
                return gk != null && nnGetters.contains(gk);
            }
        }
        return false;
    }
}
