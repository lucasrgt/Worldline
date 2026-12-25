import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR constant {@code float} argument proof: if every live call site to a reachable
 * non-entry method passes the same finite {@code float} constant for an immutable parameter,
 * constant {@code fcmpl}/{@code fcmpg} comparisons against that parameter are statically fixed.
 */
final class UnreachableFloatArgProofs {
    private UnreachableFloatArgProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection) return;
        Map<String, List<String>> dispatchCache = new HashMap<>();
        Map<String, Float> constVal = new HashMap<>();
        Set<String> varied = new HashSet<>();
        for (String mk : reachable) {
            if (isEntry(mk, classes, ldcClasses)) markFloatParams(mk, classes, varied);
        }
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
                List<String> callees = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatchCache);
                for (int a = 0; a < pds.size(); a++) {
                    if (!"F".equals(pds.get(a))) continue;
                    int pos = UnreachableRefFieldProofs.locateArg(insns, i, a, pds.size(), targets);
                    Float fv = pos >= 0 ? floatConstOf(insns.get(pos)) : null;
                    for (String tk : callees) {
                        String key = tk + "#" + a;
                        if (fv == null || !Float.isFinite(fv)) varied.add(key);
                        else {
                            Float prev = constVal.putIfAbsent(key, fv);
                            if (prev != null && Float.compare(prev, fv) != 0) varied.add(key);
                        }
                    }
                }
            }
        }
        for (Map.Entry<String, Float> e : constVal.entrySet()) {
            String key = e.getKey();
            if (varied.contains(key)) continue;
            int h = key.lastIndexOf('#');
            String mk = key.substring(0, h);
            int argIdx = Integer.parseInt(key.substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            if (writesFloatSlot(m.insns(), slot)) continue;
            emitGuards(mk, m, cfg, slot, e.getValue(), out);
        }
    }

    private static void emitGuards(String mk, UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            int slot, float val, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 3; i < insns.size(); i++) {
            int br = insns.get(i).op();
            int cmp = insns.get(i - 1).op();
            if (!cfg.live().get(i) || br < 153 || br > 158 || (cmp != 149 && cmp != 150)
                    || UnreachableBounds.anyTarget(insns, targets, i - 2, i)) continue;
            Integer ldL = floatLoadSlot(insns.get(i - 3));
            Float cR = floatConstOf(insns.get(i - 2));
            if (ldL != null && ldL == slot && cR != null && Float.isFinite(cR)) {
                int c = Float.compare(val, cR);
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("call-arg",
                                "float=" + val, UnreachableFieldRangeProofs.evalCmp(br, c, 0)));
                continue;
            }
            Float cL = floatConstOf(insns.get(i - 3));
            Integer ldR = floatLoadSlot(insns.get(i - 2));
            if (cL != null && Float.isFinite(cL) && ldR != null && ldR == slot) {
                int c = Float.compare(cL, val);
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("call-arg",
                                "float=" + val, UnreachableFieldRangeProofs.evalCmp(br, c, 0)));
            }
        }
    }

    static Float floatConstOf(UnreachableClassFile.Insn ins) {
        return switch (ins.op()) {
            case 11 -> 0.0F;
            case 12 -> 1.0F;
            case 13 -> 2.0F;
            case 18, 19 -> ins.aux() == 4 ? (float) ins.dblVal() : null;
            default -> null;
        };
    }

    private static Integer floatLoadSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 23) return ins.intVal();
        return (op >= 34 && op <= 37) ? op - 34 : null;
    }

    private static boolean writesFloatSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            int op = ins.op();
            if ((op == 56 && ins.intVal() == slot) || (op >= 67 && op <= 70 && op - 67 == slot)) return true;
            if (UnreachableHierarchy.intStoreSlot(ins) != null
                    && UnreachableHierarchy.intStoreSlot(ins) == slot) return true;
            if (UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) return true;
        }
        return false;
    }

    private static boolean isEntry(String mk, Map<String, UnreachableClassFile.Cls> classes, Set<String> ldc) {
        String owner = mk.substring(0, mk.indexOf('#'));
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        return m == null || UnreachableAnalyzer.isThirdParty(owner)
                || ("<init>".equals(m.name()) && ldc.contains(owner))
                || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
    }

    private static void markFloatParams(String mk, Map<String, UnreachableClassFile.Cls> classes, Set<String> out) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) if ("F".equals(pds.get(p))) out.add(mk + "#" + p);
    }
}
