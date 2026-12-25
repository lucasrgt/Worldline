import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 float proofs: constant-arg float-modulo upper bound plus delegation to non-negative
 * brightness-array and finite-floor max-loop proofs.
 */
final class UnreachablePhase4FloatProofs {
    private UnreachablePhase4FloatProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findConstArgFloatModUpper(classes, reachable, instantiated, ldcClasses, cfgs, dispatch, out);
        UnreachablePhase4FloatLoops.findAll(classes, reachable, instantiated, cfgs, out);
    }

    private static void findConstArgFloatModUpper(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Float> constF = collectConstFloatArgs(
                classes, reachable, instantiated, ldcClasses, cfgs, dispatch);
        for (Map.Entry<String, Float> e : constF.entrySet()) {
            if (e.getValue() < 0.0f || e.getValue() > 1.0f) continue;
            int h = e.getKey().lastIndexOf('#');
            String mk = e.getKey().substring(0, h);
            int argIdx = Integer.parseInt(e.getKey().substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            int fSlot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 10; i + 12 < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                Integer rSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 8));
                if (rSlot == null || insns.get(i - 7).op() != 134
                        || !Integer.valueOf(fSlot).equals(floatLoadSlot(insns.get(i - 6)))
                        || insns.get(i - 5).op() != 98 || insns.get(i - 3).op() != 110
                        || insns.get(i - 1).op() != 102) continue;
                Float cDiv = floatConstOf(insns.get(i - 4));
                Float kSub = floatConstOf(insns.get(i - 2));
                Integer vSlot = floatStoreSlot(insns.get(i));
                if (cDiv == null || kSub == null || vSlot == null || cDiv <= 0.0f || kSub <= 0.0f
                        || e.getValue() / cDiv >= kSub) continue;
                if (!isLongRemResult(insns, i - 9, rSlot, (long) cDiv.floatValue())) continue;
                int brIdx = i + 12;
                if (vSlot.equals(floatLoadSlot(insns.get(i + 1))) && insns.get(i + 2).op() == 11
                        && (insns.get(i + 3).op() == 149 || insns.get(i + 3).op() == 150)
                        && insns.get(i + 4).op() == 156
                        && vSlot.equals(floatLoadSlot(insns.get(i + 5)))
                        && insns.get(i + 6).op() == 12 && insns.get(i + 7).op() == 98
                        && vSlot.equals(floatStoreSlot(insns.get(i + 8)))
                        && vSlot.equals(floatLoadSlot(insns.get(i + 9)))
                        && insns.get(i + 10).op() == 12 && cfg.live().get(brIdx)
                        && (insns.get(i + 11).op() == 149 || insns.get(i + 11).op() == 150)
                        && insns.get(brIdx).op() == 158
                        && !UnreachableBounds.anyTarget(insns, targets, i + 10, brIdx)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(brIdx,
                            new UnreachableCfg.GuardReason("float-mod-upper", "arg<=1.0F", true));
                }
            }
        }
    }

    private static boolean isLongRemResult(List<UnreachableClassFile.Insn> insns, int endIdx,
            int rSlot, long modulus) {
        if (endIdx < 3) return false;
        Integer st = UnreachableHierarchy.intStoreSlot(insns.get(endIdx));
        if (st == null || st != rSlot || insns.get(endIdx - 1).op() != 136
                || insns.get(endIdx - 2).op() != 113) return false;
        UnreachableClassFile.Insn ldc = insns.get(endIdx - 3);
        return ldc.op() == 20 && ldc.aux() == 5
                && (long) ldc.dblVal() == modulus && ldc.intVal() == (int) modulus;
    }

    private static Map<String, Float> collectConstFloatArgs(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        Map<String, Float> vals = new HashMap<>();
        Set<String> entryVaried = new HashSet<>();
        for (String mk : reachable) {
            String o = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || UnreachableAnalyzer.isThirdParty(o)
                    || ("<init>".equals(m.name()) && ldcClasses.contains(o))
                    || UnreachableHierarchy.isExternalOverride(o, m.name(), m.desc(), classes)) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(m != null ? m.desc() : "()V");
                for (int p = 0; p < pds.size(); p++) {
                    if ("F".equals(pds.get(p))) entryVaried.add(mk + "#" + p);
                }
            }
        }
        Set<String> varied = new HashSet<>(entryVaried);
        for (int iter = 0; iter < 5; iter++) {
            Map<String, Float> next = new HashMap<>();
            Set<String> nextVar = new HashSet<>(entryVaried);
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
                List<UnreachableClassFile.Insn> insns = cm.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    int op = ins.op();
                    if (op < 182 || op > 185) continue;
                    List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                    if (!pds.contains("F")) continue;
                    List<String> ts = UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch);
                    for (int a = 0; a < pds.size(); a++) {
                        if (!"F".equals(pds.get(a))) continue;
                        int pos = UnreachableRefFieldProofs.locateArg(insns, i, a, pds.size(), targets);
                        Float fv = pos >= 0
                                ? floatConstOrParam(ck, cm, insns.get(pos), vals, varied) : null;
                        for (String tk : ts) {
                            String key = tk + "#" + a;
                            if (fv == null || !Float.isFinite(fv)) {
                                if (iter > 0 || pos < 0 || floatLoadSlot(insns.get(pos)) == null) {
                                    nextVar.add(key);
                                }
                            } else {
                                Float prev = next.putIfAbsent(key, fv);
                                if (prev != null && Float.compare(prev, fv) != 0) nextVar.add(key);
                            }
                        }
                    }
                }
            }
            next.keySet().removeAll(nextVar);
            vals = next;
            varied = nextVar;
        }
        return vals;
    }

    private static Float floatConstOrParam(String ck, UnreachableClassFile.Mth cm,
            UnreachableClassFile.Insn ins, Map<String, Float> vals, Set<String> varied) {
        Float cv = floatConstOf(ins);
        if (cv != null) return cv;
        Integer ld = floatLoadSlot(ins);
        if (ld == null) return null;
        int cur = (cm.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(cm.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (cur == ld && "F".equals(pds.get(p))) {
                String k = ck + "#" + p;
                return varied.contains(k) ? null : vals.get(k);
            }
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return null;
    }

    static Integer floatLoadSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 23) return ins.intVal();
        return (op >= 34 && op <= 37) ? op - 34 : null;
    }

    static Integer floatStoreSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 56) return ins.intVal();
        return (op >= 67 && op <= 70) ? op - 67 : null;
    }

    static Float floatConstOf(UnreachableClassFile.Insn ins) {
        return UnreachableFloatArgProofs.floatConstOf(ins);
    }
}
