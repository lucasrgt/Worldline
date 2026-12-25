import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 non-negative float-table proofs: zero-only float field vs non-negative lookup and
 * finite-floor virtual float max-loop flag proof.
 */
final class UnreachablePhase4FloatLoops {
    private UnreachablePhase4FloatLoops() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> nonNegArrays = findNonNegFloatArrays(classes, reachable, cfgs);
        Set<String> nonNegMethods = findNonNegFloatMethods(classes, reachable, cfgs, nonNegArrays);
        findZeroFloatFieldVsNonNeg(classes, reachable, cfgs, nonNegMethods, out);
        findFiniteFloorMaxLoops(classes, reachable, instantiated, cfgs, nonNegMethods, out);
    }

    private static Set<String> findNonNegFloatArrays(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> ok = new HashSet<>(), bad = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 81) continue;
                String fk = findFloatArrFieldBefore(insns, i, classes);
                if (fk == null) continue;
                if (isBoundedBrightnessStore(insns, i)) ok.add(fk);
                else bad.add(fk);
            }
        }
        ok.removeAll(bad);
        return ok;
    }

    private static boolean isBoundedBrightnessStore(List<UnreachableClassFile.Insn> insns, int idx) {
        for (int j = Math.max(0, idx - 24); j < idx; j++) {
            if (insns.get(j).op() == 110 && j >= 4 && insns.get(j - 1).op() == 98
                    && insns.get(j - 2).op() == 12 && insns.get(j - 3).op() == 106) return true;
        }
        return false;
    }

    private static String findFloatArrFieldBefore(List<UnreachableClassFile.Insn> insns, int idx,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (int j = idx - 1; j >= Math.max(0, idx - 26); j--) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if ((ins.op() == 180 || ins.op() == 178) && "[F".equals(ins.desc())) {
                return UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "[F", classes);
            }
        }
        return null;
    }

    private static Set<String> findNonNegFloatMethods(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> arrays) {
        Set<String> out = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !m.desc().endsWith(")F")) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            int rets = 0;
            boolean allOk = true;
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 174) continue;
                rets++;
                if (i < 2 || insns.get(i - 1).op() != 48) { allOk = false; break; }
                String fk = findFloatArrFieldBefore(insns, i - 1, classes);
                if (fk == null || !arrays.contains(fk)) { allOk = false; break; }
            }
            if (rets > 0 && allOk) out.add(mk);
        }
        return out;
    }

    private static void findZeroFloatFieldVsNonNeg(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Set<String> nonNegMethods, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> nonZeroF = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181
                        || !"F".equals(insns.get(i).desc())) continue;
                Float cv = i >= 1 ? UnreachablePhase4FloatProofs.floatConstOf(insns.get(i - 1)) : null;
                if (cv == null || Float.compare(cv, 0.0f) != 0) {
                    String fk = UnreachableHierarchy.resolveField(
                            insns.get(i).owner(), insns.get(i).name(), "F", classes);
                    if (fk != null) nonZeroF.add(fk);
                }
            }
        }
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 6; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 156
                        || (insns.get(i - 1).op() != 149 && insns.get(i - 1).op() != 150)
                        || insns.get(i - 2).op() != 180 || !"F".equals(insns.get(i - 2).desc())
                        || insns.get(i - 3).op() != 42) continue;
                Integer vSlot = UnreachablePhase4FloatProofs.floatLoadSlot(insns.get(i - 4));
                if (vSlot == null || UnreachableBounds.anyTarget(insns, targets, i - 5, i)) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 2).owner(), insns.get(i - 2).name(), "F", classes);
                if (fk == null || nonZeroF.contains(fk)) continue;
                if (vSlot.equals(UnreachablePhase4FloatProofs.floatStoreSlot(insns.get(i - 5)))
                        && insns.get(i - 6).op() == 182) {
                    String ck = UnreachableHierarchy.resolveMethod(insns.get(i - 6).owner(),
                            insns.get(i - 6).name() + insns.get(i - 6).desc(), classes);
                    if (ck != null && nonNegMethods.contains(ck)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("nonneg-vs-zero-field", fk + "=0.0F", true));
                    }
                }
            }
        }
    }

    private static void findFiniteFloorMaxLoops(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNegMethods,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 12; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153) continue;
                Integer flagSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (flagSlot == null || insns.get(i - 2).op() != 167) continue;
                checkMaxLoopFlag(mk, owner, insns, i, flagSlot, classes, instantiated,
                        cfgs, nonNegMethods, out);
            }
        }
    }

    private static void checkMaxLoopFlag(String mk, String owner,
            List<UnreachableClassFile.Insn> insns, int brIdx, int flagSlot,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNegMethods,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        int loopStartPc = insns.get(brIdx - 2).branchTargets()[0];
        int loopStart = -1;
        for (int j = 0; j < brIdx; j++) {
            if (insns.get(j).pc() == loopStartPc) { loopStart = j; break; }
        }
        if (loopStart < 4 || insns.get(loopStart + 2).op() != 162) return;
        Integer bound = UnreachableHierarchy.intConstOf(insns.get(loopStart + 1));
        Integer ivSlot = UnreachableHierarchy.intLoadSlot(insns.get(loopStart));
        if (bound == null || bound <= 0 || ivSlot == null
                || !ivSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(loopStart - 1)))
                || insns.get(loopStart - 2).op() != 3) return;
        Float bestInit = null;
        Integer bestSlot = null;
        for (int j = 1; j < loopStart - 2; j++) {
            Float cv = UnreachablePhase4FloatProofs.floatConstOf(insns.get(j - 1));
            Integer fs = UnreachablePhase4FloatProofs.floatStoreSlot(insns.get(j));
            if (cv != null && fs != null && Float.isFinite(cv) && cv < -1000.0f) {
                bestInit = cv;
                bestSlot = fs;
            }
        }
        if (bestInit == null) return;
        String callSig = null;
        boolean setsFlag = false;
        for (int j = loopStart + 3; j < brIdx - 2; j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.op() == 182 && ins.desc().endsWith(")F") && j + 5 < brIdx
                    && UnreachablePhase4FloatProofs.floatStoreSlot(insns.get(j + 1)) != null
                    && UnreachablePhase4FloatProofs.floatLoadSlot(insns.get(j + 2)) != null
                    && bestSlot.equals(UnreachablePhase4FloatProofs.floatLoadSlot(insns.get(j + 3)))
                    && (insns.get(j + 4).op() == 149 || insns.get(j + 4).op() == 150)
                    && insns.get(j + 5).op() == 158) {
                callSig = ins.name() + ins.desc();
            }
            if (ins.op() == 4 && Integer.valueOf(flagSlot).equals(
                    UnreachableHierarchy.intStoreSlot(insns.get(j + 1)))) setsFlag = true;
        }
        if (callSig == null || !setsFlag) return;
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, owner, classes)) continue;
            String impl = UnreachableHierarchy.resolveMethod(ic, callSig, classes);
            if (impl == null || !allReturnsGt(impl, bestInit, classes, cfgs, nonNegMethods)) return;
        }
        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(brIdx,
                new UnreachableCfg.GuardReason("max-loop-floor", callSig + ">" + bestInit, false));
    }

    private static boolean allReturnsGt(String mk, float floor,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNegMethods) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        UnreachableCfg.CfgResult cfg = cfgs.get(mk);
        if (m == null || cfg == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int rets = 0;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 174) continue;
            rets++;
            Float cv = i >= 1 ? UnreachablePhase4FloatProofs.floatConstOf(insns.get(i - 1)) : null;
            if (cv != null && Float.isFinite(cv) && cv > floor) continue;
            if (i >= 3 && (insns.get(i - 1).op() == 102 || insns.get(i - 1).op() == 98)) {
                Float c = UnreachablePhase4FloatProofs.floatConstOf(insns.get(i - 2));
                UnreachableClassFile.Insn call = insns.get(i - 3);
                if (c != null && Float.isFinite(c) && call.op() == 182
                        && nonNegMethods.contains(UnreachableHierarchy.resolveMethod(
                                call.owner(), call.name() + call.desc(), classes))
                        && (insns.get(i - 1).op() == 102 ? -c : c) > floor) continue;
                if (insns.get(i - 1).op() == 102 && insns.get(i - 2).op() == 182
                        && nonNegMethods.contains(UnreachableHierarchy.resolveMethod(
                                insns.get(i - 2).owner(),
                                insns.get(i - 2).name() + insns.get(i - 2).desc(), classes))) {
                    Float cBefore = findConstBeforeCall(insns, i - 2);
                    if (cBefore != null && Float.isFinite(cBefore) && cBefore - 1.0f > floor) continue;
                }
            }
            return false;
        }
        return rets > 0;
    }

    private static Float findConstBeforeCall(List<UnreachableClassFile.Insn> insns, int callIdx) {
        for (int j = callIdx - 1; j >= Math.max(0, callIdx - 8); j--) {
            Float cv = UnreachablePhase4FloatProofs.floatConstOf(insns.get(j));
            if (cv != null) return cv;
        }
        return null;
    }
}
