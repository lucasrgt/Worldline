import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound exact IEEE-754 and integer-field-range proofs over closed JAR bytecode:
 * {@code C + Math.pow(finite, 2.0) >= (int) C}, {@code (int)(e * g) < e}, plus entry point for
 * whole-JAR interprocedural proof modules.
 */
final class UnreachableMathProofs {
    private UnreachableMathProofs() { }

    static Map<String, Map<Integer, UnreachableCfg.GuardReason>> findAllInterproc(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> constFields, Set<String> deadTypes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> baseGuards,
            Map<String, Integer> constParamsOut) {
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> out = new HashMap<>();
        Map<String, Double> constDoubles = new HashMap<>();
        Map<String, Double> nonNegBounds = new HashMap<>();
        UnreachableDoubleFieldProofs.findDoubleFields(
                classes, reachable, cfgs, constDoubles, nonNegBounds);
        Map<String, int[]> intFieldRanges = findIntFieldWriteRanges(classes, reachable, cfgs);
        findPow2AddAndFracMul(classes, reachable, cfgs, constDoubles, intFieldRanges, out);
        UnreachableDoubleFieldProofs.findNonNegFloorGuards(
                classes, reachable, cfgs, nonNegBounds, out);
        UnreachableCallRangeProofs.findLoopBoundedIntArgs(
                classes, reachable, cfgs, intFieldRanges, out);
        UnreachableFreshInstanceProofs.findFreshSingleUseZeroGuards(
                classes, reachable, instantiated, cfgs, out);
        UnreachableBufferProofs.findAll(classes, reachable, cfgs, out);
        UnreachablePlaceProofs.findAll(classes, reachable, out);
        UnreachableByteArrayProofs.findAll(classes, reachable, cfgs, out);
        UnreachableWorldLoopProofs.findAll(classes, reachable, intFieldRanges, out);
        UnreachableFieldRangeProofs.findIntFieldRangeGuards(
                classes, reachable, cfgs, constFields, out);
        UnreachableLocalConstProofs.findAll(classes, reachable, cfgs, out);
        UnreachableIntArgProofs.findAll(classes, reachable, instantiated, ldcClasses,
                unboundedReflection, cfgs, constFields, deadTypes, baseGuards, out, constParamsOut);
        UnreachableRefFieldProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, out);
        UnreachableArgTypeProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, deadTypes, out);
        return out;
    }

    static void mergeGuards(Map<String, Map<Integer, UnreachableCfg.GuardReason>> target,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> source) {
        source.forEach((k, v) -> target.merge(k, v, (a, b) -> {
            Map<Integer, UnreachableCfg.GuardReason> m = new HashMap<>(b);
            m.putAll(a);
            return m;
        }));
    }

    /** Tracks [minNonInit, maxNonInit, minAll, maxAll] for int instance fields with bounded writes. */
    private static Map<String, int[]> findIntFieldWriteRanges(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, int[]> ranges = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls = null;
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 181 || !"I".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "I", classes);
                if (fk == null) continue;
                boolean init = owner.equals(fk.substring(0, fk.indexOf('#')))
                        && "<init>".equals(m.name());
                int[] b = inferIntWriteBound(insns, i, cfg);
                if (b == null && init) {
                    if (initCalls == null) {
                        initCalls = UnreachableFieldRangeProofs.indexInitCalls(classes, reachable, cfgs);
                    }
                    b = UnreachableFieldRangeProofs.inferInitParamBound(
                            classes, cfgs, owner, m, insns, i, cfg, initCalls);
                }
                if (b == null) { unknown.add(fk); continue; }
                int[] cur = ranges.computeIfAbsent(fk, k -> new int[] {
                        Integer.MAX_VALUE, Integer.MIN_VALUE,
                        Integer.MAX_VALUE, Integer.MIN_VALUE });
                if (!init) { cur[0] = Math.min(cur[0], b[0]); cur[1] = Math.max(cur[1], b[1]); }
                cur[2] = Math.min(cur[2], b[0]);
                cur[3] = Math.max(cur[3], b[1]);
            }
        }
        ranges.keySet().removeAll(unknown);
        return ranges;
    }

    static int[] inferIntWriteBound(List<UnreachableClassFile.Insn> insns, int i,
            UnreachableCfg.CfgResult cfg) {
        if (i < 1 || !cfg.live().get(i - 1) || cfg.liveTargets().contains(insns.get(i).pc())) {
            return null;
        }
        Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
        if (cv != null) return new int[] { cv, cv };
        if (insns.get(i - 1).op() == 96 && i >= 5
                && !cfg.liveTargets().contains(insns.get(i - 1).pc())) {
            UnreachableClassFile.Insn call = insns.get(i - 2);
            if (call.op() == 182 && "java/util/Random".equals(call.owner())
                    && "nextInt".equals(call.name()) && "(I)I".equals(call.desc())) {
                Integer b5 = UnreachableHierarchy.intConstOf(insns.get(i - 5));
                Integer n3 = UnreachableHierarchy.intConstOf(insns.get(i - 3));
                if (b5 != null && b5 >= 1 && n3 != null && n3 >= 1 && n3 <= 100
                        && UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 4)) != null
                        && !cfg.liveTargets().contains(insns.get(i - 4).pc())
                        && !cfg.liveTargets().contains(insns.get(i - 3).pc())
                        && !cfg.liveTargets().contains(insns.get(i - 2).pc())) {
                    return new int[] { b5, Math.min(1000, b5 + n3 - 1) };
                }
                for (int k = i - 6; k >= Math.max(0, i - 10); k--) {
                    Integer base = UnreachableHierarchy.intConstOf(insns.get(k));
                    if (base != null && base >= 1 && k + 1 < i - 2
                            && UnreachableFreshInstanceProofs.aloadSlot(insns.get(k + 1)) != null) {
                        return new int[] { base, 1000 };
                    }
                }
            }
        }
        Integer ls = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
        if (ls != null && i >= 6) {
            for (int k = i - 2; k >= Math.max(2, i - 10); k--) {
                UnreachableClassFile.Insn br = insns.get(k);
                if (br.op() == 162
                        && ls.equals(UnreachableHierarchy.intLoadSlot(insns.get(k - 2)))) {
                    Integer lb = UnreachableHierarchy.intConstOf(insns.get(k - 1));
                    if (lb != null && lb >= 1 && br.branchTargets()[0] == insns.get(i - 2).pc()) {
                        return new int[] { lb, 1000 };
                    }
                }
            }
        }
        return null;
    }

    private static void findPow2AddAndFracMul(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Double> constDoubles, Map<String, int[]> intFieldRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            matchPow2Add(mkey, insns, targets, classes, constDoubles, out);
            matchFracMul(mkey, owner, m, insns, targets, classes, reachable, cfgs,
                    constDoubles, intFieldRanges, out);
        }
    }

    private static void matchPow2Add(String mkey, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Double> constDoubles,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (int i = 0; i + 16 < insns.size(); i++) {
            Double baseC = UnreachableHierarchy.doubleConstOf(insns.get(i));
            if (baseC == null || !Double.isFinite(baseC) || baseC < 1.0) continue;
            if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 16)) continue;
            if (insns.get(i + 1).op() != 42 || insns.get(i + 2).op() != 180
                    || insns.get(i + 3).op() != 42 || insns.get(i + 4).op() != 180
                    || insns.get(i + 5).op() != 135 || insns.get(i + 6).op() != 107) continue;
            String kf = UnreachableHierarchy.resolveField(
                    insns.get(i + 2).owner(), insns.get(i + 2).name(), "D", classes);
            Double div = UnreachableHierarchy.doubleConstOf(insns.get(i + 7));
            Double exp = UnreachableHierarchy.doubleConstOf(insns.get(i + 9));
            UnreachableClassFile.Insn pow = insns.get(i + 10);
            if (kf == null || !constDoubles.containsKey(kf) || div == null || div == 0.0
                    || !Double.isFinite(div) || insns.get(i + 8).op() != 111
                    || exp == null || Double.compare(exp, 2.0) != 0
                    || pow.op() != 184 || !"java/lang/Math".equals(pow.owner())
                    || !"pow".equals(pow.name()) || !"(DD)D".equals(pow.desc())
                    || insns.get(i + 11).op() != 99 || insns.get(i + 12).op() != 142) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i + 13));
            Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i + 14));
            Integer cmpK = UnreachableHierarchy.intConstOf(insns.get(i + 15));
            int brOp = insns.get(i + 16).op();
            int floorC = (int) Math.floor(baseC);
            if (st != null && st.equals(ld) && cmpK != null && cmpK <= floorC
                    && (brOp == 162 || brOp == 161)) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 16,
                        new UnreachableCfg.GuardReason(
                                "double-bound", "pow2-add>=" + floorC, brOp == 162));
            }
        }
    }

    private static void matchFracMul(String mkey, String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Double> constDoubles,
            Map<String, int[]> intFieldRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (int i = 0; i + 13 < insns.size(); i++) {
            if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 13)) continue;
            if (insns.get(i).op() != 42 || insns.get(i + 1).op() != 42 || insns.get(i + 2).op() != 180
                    || insns.get(i + 3).op() != 135 || insns.get(i + 4).op() != 42
                    || insns.get(i + 5).op() != 180 || insns.get(i + 6).op() != 107
                    || insns.get(i + 7).op() != 142 || insns.get(i + 8).op() != 181
                    || insns.get(i + 9).op() != 42 || insns.get(i + 10).op() != 180
                    || insns.get(i + 11).op() != 42 || insns.get(i + 12).op() != 180
                    || insns.get(i + 13).op() != 161) continue;
            String ef = fieldOf(insns.get(i + 2), "I", classes);
            String gf = fieldOf(insns.get(i + 5), "D", classes);
            String ff = fieldOf(insns.get(i + 8), "I", classes);
            String ff2 = fieldOf(insns.get(i + 10), "I", classes);
            String ef2 = fieldOf(insns.get(i + 12), "I", classes);
            Double gv = gf != null ? constDoubles.get(gf) : null;
            int[] er = ef != null ? intFieldRanges.get(ef) : null;
            if (ef != null && ef.equals(ef2) && ff != null && ff.equals(ff2) && gv != null
                    && gv >= 0.0 && gv < 0.999999 && er != null && er[0] >= 1
                    && allCallersEnsureNonZero(owner, m, ef, classes, reachable, cfgs)) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 13,
                        new UnreachableCfg.GuardReason("double-bound", "frac-mul<" + gv, true));
            }
        }
    }

    private static String fieldOf(UnreachableClassFile.Insn ins, String desc,
            Map<String, UnreachableClassFile.Cls> classes) {
        return UnreachableHierarchy.resolveField(ins.owner(), ins.name(), desc, classes);
    }

    private static boolean allCallersEnsureNonZero(String owner, UnreachableClassFile.Mth target,
            String fieldKey, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int sites = 0;
        for (String ck : reachable) {
            int hash = ck.indexOf('#');
            String co = ck.substring(0, hash);
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !target.name().equals(ins.name())
                        || !target.desc().equals(ins.desc())
                        || !UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)) continue;
                sites++;
                if (!co.equals(owner) || !hasZeroToPositiveInitBefore(cm, i, fieldKey, classes)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean hasZeroToPositiveInitBefore(UnreachableClassFile.Mth cm, int callIdx,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        for (int i = 0; i + 4 < callIdx; i++) {
            if (insns.get(i).op() == 42 && insns.get(i + 1).op() == 180
                    && fk.equals(fieldOf(insns.get(i + 1), "I", classes))
                    && insns.get(i + 2).op() == 154) {
                int skipPc = insns.get(i + 2).branchTargets()[0];
                for (int j = i + 3; j < callIdx && insns.get(j).pc() < skipPc; j++) {
                    if (insns.get(j).op() == 181
                            && fk.equals(fieldOf(insns.get(j), "I", classes))) return true;
                }
            }
        }
        return false;
    }
}
