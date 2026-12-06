import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound post-guard subtract-positive and drained-array-loop proofs over closed JAR bytecode.
 */
final class UnreachablePhase3LoopProofs {
    private UnreachablePhase3LoopProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findPostSubtractPositiveGuards(classes, reachable, instantiated, cfgs, dispatch, out);
        findDrainedArrayLoopGuards(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findPostSubtractPositiveGuards(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> subMethods = findPureSubIntFieldMethods(classes, reachable);
        if (subMethods.isEmpty()) return;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            for (int i = 6; i + 12 < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 163) continue;
                Integer nSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (nSlot == null || insns.get(i - 2).op() != 180 || !"I".equals(insns.get(i - 2).desc())
                        || insns.get(i - 3).op() != 50 || insns.get(i - 5).op() != 180
                        || insns.get(i - 6).op() != 42) continue;
                Integer idxSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 4));
                if (idxSlot == null) continue;
                String arrF = UnreachableHierarchy.resolveField(insns.get(i - 5).owner(),
                        insns.get(i - 5).name(), insns.get(i - 5).desc(), classes);
                String cntF = UnreachableHierarchy.resolveField(
                        insns.get(i - 2).owner(), insns.get(i - 2).name(), "I", classes);
                Integer elseIdx = pcToIdx.get(insns.get(i).branchTargets()[0]);
                if (arrF == null || cntF == null || elseIdx == null || elseIdx + 12 >= insns.size()) continue;
                if (insns.get(elseIdx).op() != 42 || insns.get(elseIdx + 1).op() != 180
                        || !arrF.equals(UnreachableHierarchy.resolveField(insns.get(elseIdx + 1).owner(),
                                insns.get(elseIdx + 1).name(), insns.get(elseIdx + 1).desc(), classes))
                        || !idxSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(elseIdx + 2)))
                        || insns.get(elseIdx + 3).op() != 50
                        || !nSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(elseIdx + 4)))
                        || insns.get(elseIdx + 5).op() != 182) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        insns.get(elseIdx + 5), 182, classes, instantiated, dispatch);
                if (ts.size() != 1 || !cntF.equals(subMethods.get(ts.get(0)))) continue;
                int brIdx = elseIdx + 12, brOp = insns.get(brIdx).op();
                if (!cfg.live().get(brIdx) || (brOp != 153 && brOp != 154)
                        || UnreachableBounds.anyTarget(insns, targets, elseIdx + 1, brIdx)) continue;
                if (insns.get(elseIdx + 7).op() != 42 || insns.get(elseIdx + 8).op() != 180
                        || !arrF.equals(UnreachableHierarchy.resolveField(insns.get(elseIdx + 8).owner(),
                                insns.get(elseIdx + 8).name(), insns.get(elseIdx + 8).desc(), classes))
                        || !idxSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(elseIdx + 9)))
                        || insns.get(elseIdx + 10).op() != 50 || insns.get(elseIdx + 11).op() != 180
                        || !cntF.equals(UnreachableHierarchy.resolveField(
                                insns.get(elseIdx + 11).owner(), insns.get(elseIdx + 11).name(), "I", classes))) {
                    continue;
                }
                if (nSlot >= UnreachableBounds.paramSlotCount(m)
                        || UnreachableCallRangeProofs.writesIntSlot(insns, nSlot)) continue;
                int prevOp = insns.get(elseIdx - 1).op();
                if ((prevOp < 172 || prevOp > 177) && prevOp != 167 && prevOp != 191) continue;
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(brIdx,
                        new UnreachableCfg.GuardReason("post-sub-pos", cntF + ">0", brOp == 154));
            }
        }
    }

    private static Map<String, String> findPureSubIntFieldMethods(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, String> out = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !m.desc().startsWith("(I)")
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 7 || insns.get(0).op() != 42 || insns.get(1).op() != 89
                    || insns.get(2).op() != 180 || !"I".equals(insns.get(2).desc())
                    || !Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(3)))
                    || insns.get(4).op() != 100 || insns.get(5).op() != 181) continue;
            String fk = UnreachableHierarchy.resolveField(
                    insns.get(2).owner(), insns.get(2).name(), "I", classes);
            String fk2 = UnreachableHierarchy.resolveField(
                    insns.get(5).owner(), insns.get(5).name(), "I", classes);
            if (fk == null || !fk.equals(fk2)) continue;
            boolean otherWrite = false;
            for (int j = 6; j < insns.size(); j++) {
                int op = insns.get(j).op();
                if (op == 181 || (op >= 182 && op <= 185 && !"<init>".equals(insns.get(j).name()))) {
                    otherWrite = true; break;
                }
            }
            if (!otherWrite) out.put(mk, fk);
        }
        return out;
    }

    private static void findDrainedArrayLoopGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String[]> drainers = findArrayDrainers(classes, reachable, cfgs);
        if (drainers.isEmpty()) return;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 182 || insns.get(i - 1).op() != 42) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        insns.get(i), 182, classes, instantiated, dispatch);
                if (ts.size() != 1 || !drainers.containsKey(ts.get(0))) continue;
                String getSig = drainers.get(ts.get(0))[0], cntF = drainers.get(ts.get(0))[1];
                Integer elemSlot = null;
                for (int j = i + 1; j < insns.size(); j++) {
                    if (!cfg.live().get(j)) continue;
                    UnreachableClassFile.Insn ins = insns.get(j);
                    int op = ins.op();
                    if (op == 181 && cntF.equals(UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes))) break;
                    if ((op == 182 || op == 185) && getSig.equals(ins.name() + ins.desc())
                            && j + 1 < insns.size()) {
                        elemSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(j + 1));
                    } else if (elemSlot != null && op == 158 && j >= 2
                            && elemSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))
                            && insns.get(j - 1).op() == 180
                            && cntF.equals(UnreachableHierarchy.resolveField(
                                    insns.get(j - 1).owner(), insns.get(j - 1).name(), "I", classes))) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(j,
                                new UnreachableCfg.GuardReason("drained-after-call",
                                        ts.get(0) + ":" + cntF + "<=0", true));
                        break;
                    }
                }
            }
        }
    }

    private static Map<String, String[]> findArrayDrainers(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, String[]> out = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !"()V".equals(m.desc())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 20 || insns.get(0).op() != 3) continue;
            Integer idx = UnreachableHierarchy.intStoreSlot(insns.get(1));
            if (idx == null || !idx.equals(UnreachableHierarchy.intLoadSlot(insns.get(2)))
                    || insns.get(3).op() != 42 || insns.get(4).op() != 182
                    || !"()I".equals(insns.get(4).desc()) || insns.get(5).op() != 162) continue;
            if (insns.get(6).op() != 42 || !idx.equals(UnreachableHierarchy.intLoadSlot(insns.get(7)))
                    || insns.get(8).op() != 182 || !insns.get(8).desc().startsWith("(I)L")) continue;
            String getSig = insns.get(8).name() + insns.get(8).desc();
            Integer eSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(9));
            if (eSlot == null || !eSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(10)))
                    || insns.get(11).op() != 198) continue;
            int endPc = insns.get(5).branchTargets()[0];
            String cntF = null;
            boolean hasEarlyRet = false, hasBackEdge = false;
            for (int j = 12; j < insns.size(); j++) {
                UnreachableClassFile.Insn ins = insns.get(j);
                if (ins.pc() >= endPc) break;
                if (ins.op() == 177) { hasEarlyRet = true; break; }
                if (ins.op() == 158 && j >= 2 && cntF == null
                        && eSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))
                        && insns.get(j - 1).op() == 180 && "I".equals(insns.get(j - 1).desc())) {
                    String f = UnreachableHierarchy.resolveField(
                            insns.get(j - 1).owner(), insns.get(j - 1).name(), "I", classes);
                    if (f != null && hasStrictLoopBack(insns, j, insns.get(j - 2).pc(), f, classes)) {
                        cntF = f;
                    }
                }
                if (ins.op() == 167 && ins.branchTargets()[0] == insns.get(2).pc()) hasBackEdge = true;
            }
            if (!hasEarlyRet && hasBackEdge && cntF != null) out.put(mk, new String[] { getSig, cntF });
        }
        return out;
    }

    private static boolean hasStrictLoopBack(List<UnreachableClassFile.Insn> insns, int guardIdx,
            int headPc, String cntF, Map<String, UnreachableClassFile.Cls> classes) {
        int exitPc = insns.get(guardIdx).branchTargets()[0];
        boolean decFound = false;
        for (int j = guardIdx + 1; j < insns.size(); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.pc() >= exitPc) break;
            if (ins.op() == 181 && cntF.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), "I", classes)) && j >= 4 && insns.get(j - 1).op() == 100
                    && insns.get(j - 3).op() == 180 && insns.get(j - 4).op() == 89) decFound = true;
            if (ins.op() == 167 && ins.branchTargets()[0] == headPc && decFound) return true;
        }
        return false;
    }

    static boolean writesFieldAny(Iterable<String> roots, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        Set<String> vis = new HashSet<>();
        Deque<String> q = new ArrayDeque<>();
        for (String r : roots) if (vis.add(r)) q.add(r);
        while (!q.isEmpty()) {
            String mk = q.poll();
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || (m.access() & (UnreachableClassFile.ACC_ABSTRACT
                    | UnreachableClassFile.ACC_NATIVE)) != 0) return true;
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (cfg != null && !cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op == 181 && fk.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes))) return true;
                if (op >= 182 && op <= 185 && !ins.owner().startsWith("java/")) {
                    if (vis.size() > 1024) return true;
                    List<String> ts = UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch);
                    if (ts.isEmpty()) return true;
                    for (String t : ts) if (vis.add(t)) q.add(t);
                }
            }
        }
        return false;
    }
}
