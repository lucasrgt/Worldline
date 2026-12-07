import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound caller-clamped field-bounded loop-variable integer argument range proof over closed JAR
 * bytecode ({@code if (this.lo < C1) this.lo = C1; if (this.hi >= C2) this.hi = C3; for (v=lo; v<=hi; v++)}).
 */
final class UnreachablePhase3ClampedArgs {
    private UnreachablePhase3ClampedArgs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, int[]> argRanges = new HashMap<>();
        Set<String> unknown = UnreachablePhase3Proofs.seedUnknownIntParams(
                classes, reachable, ldcClasses, reflectedArities);
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            Map<Integer, int[]> loopVarRanges = findClampedLoopVars(insns, targets, cfg, classes);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                if (!pds.contains("I")) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                for (int a = 0; a < pds.size(); a++) {
                    if (!"I".equals(pds.get(a))) continue;
                    int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, a, pds.size(), targets);
                    int[] r = null;
                    if (pos >= 0) {
                        Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(pos));
                        int[] lv = ld == null ? null : loopVarRanges.get(ld);
                        if (lv != null && i > lv[2] && i < lv[3]) r = new int[] { lv[0], lv[1] };
                    }
                    for (String tk : ts) {
                        String key = tk + "#" + a;
                        if (r == null) unknown.add(key);
                        else UnreachableIntFieldOps.mergeRange(argRanges, key, r[0], r[1]);
                    }
                }
            }
        }
        emitParamRangeGuards(classes, cfgs, argRanges, unknown, out);
    }

    private static Map<Integer, int[]> findClampedLoopVars(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<Integer, int[]> out = new HashMap<>();
        Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
        for (int i = 0; i + 16 < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 42 || insns.get(i + 1).op() != 180
                    || insns.get(i + 2).op() != 156) continue;
            String fLo = UnreachableHierarchy.resolveField(
                    insns.get(i + 1).owner(), insns.get(i + 1).name(), "I", classes);
            Integer afterLo = pcToIdx.get(insns.get(i + 2).branchTargets()[0]);
            if (fLo == null || afterLo == null || afterLo != i + 6
                    || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 5)
                    || insns.get(i + 3).op() != 42 || insns.get(i + 5).op() != 181
                    || !fLo.equals(UnreachableHierarchy.resolveField(
                            insns.get(i + 5).owner(), insns.get(i + 5).name(), "I", classes))) continue;
            Integer cLo = UnreachableHierarchy.intConstOf(insns.get(i + 4));
            if (cLo == null || cLo != 0) continue;
            int p = afterLo;
            if (p + 10 >= insns.size() || insns.get(p).op() != 42 || insns.get(p + 1).op() != 180
                    || insns.get(p + 3).op() != 161) continue;
            String fHi = UnreachableHierarchy.resolveField(
                    insns.get(p + 1).owner(), insns.get(p + 1).name(), "I", classes);
            Integer cHiCmp = UnreachableHierarchy.intConstOf(insns.get(p + 2));
            Integer afterHi = pcToIdx.get(insns.get(p + 3).branchTargets()[0]);
            if (fHi == null || cHiCmp == null || afterHi == null || afterHi != p + 7
                    || UnreachableBounds.anyTarget(insns, targets, p + 1, p + 6)
                    || insns.get(p + 4).op() != 42 || insns.get(p + 6).op() != 181
                    || !fHi.equals(UnreachableHierarchy.resolveField(
                            insns.get(p + 6).owner(), insns.get(p + 6).name(), "I", classes))) continue;
            Integer cHiSet = UnreachableHierarchy.intConstOf(insns.get(p + 5));
            if (cHiSet == null || cHiSet >= cHiCmp || cHiSet < cLo) continue;
            int q = afterHi;
            if (q + 6 >= insns.size() || insns.get(q).op() != 42 || insns.get(q + 1).op() != 180
                    || !fLo.equals(UnreachableHierarchy.resolveField(
                            insns.get(q + 1).owner(), insns.get(q + 1).name(), "I", classes))) continue;
            Integer vSlot = UnreachableHierarchy.intStoreSlot(insns.get(q + 2));
            if (vSlot == null || !vSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(q + 3)))
                    || insns.get(q + 4).op() != 42 || insns.get(q + 5).op() != 180
                    || insns.get(q + 6).op() != 163
                    || !fHi.equals(UnreachableHierarchy.resolveField(
                            insns.get(q + 5).owner(), insns.get(q + 5).name(), "I", classes))) continue;
            Integer exitIdx = pcToIdx.get(insns.get(q + 6).branchTargets()[0]);
            if (exitIdx != null && exitIdx > q + 6
                    && onlyIncAndNoFieldWrites(insns, cfg, classes, q + 7, exitIdx, vSlot, fLo, fHi)) {
                out.put(vSlot, new int[] { cLo, cHiCmp - 1, q + 6, exitIdx });
            }
        }
        return out;
    }

    private static boolean onlyIncAndNoFieldWrites(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            int from, int to, int vSlot, String fLo, String fHi) {
        for (int j = from; j < to; j++) {
            if (!cfg.live().get(j)) continue;
            UnreachableClassFile.Insn ins = insns.get(j);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null && st == vSlot) return false;
            if (ins.op() == 132 && ins.intVal() == vSlot && ins.aux() <= 0) return false;
            if (ins.op() == 181) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fLo.equals(fk) || fHi.equals(fk)) return false;
            }
        }
        return true;
    }

    private static void emitParamRangeGuards(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> argRanges,
            Set<String> unknown, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (Map.Entry<String, int[]> e : argRanges.entrySet()) {
            String key = e.getKey();
            if (unknown.contains(key)) continue;
            int h = key.lastIndexOf('#');
            String mk = key.substring(0, h);
            int argIdx = Integer.parseInt(key.substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            if (UnreachableCallRangeProofs.writesIntSlot(m.insns(), slot)) continue;
            int[] r = e.getValue();
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if (op < 153 || op > 164) continue;
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (rhs == null) continue;
                Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(op, r[0], r[1], rhs);
                if (fixed != null) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("clamped-loop-arg",
                                    "arg" + argIdx + "in[" + r[0] + "," + r[1] + "]", fixed));
                }
            }
        }
    }
}
