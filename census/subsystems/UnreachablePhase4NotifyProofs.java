import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ block-notify and self-power proofs: self-cell non-cube/non-powering check
 * and synchronous self-notify above-block deletion proof.
 */
final class UnreachablePhase4NotifyProofs {
    private UnreachablePhase4NotifyProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findSelfNonCubeNonPower(classes, reachable, cfgs, out);
        findSelfNotifyBreaksAbove(classes, reachable, cfgs, out);
    }

    private static void findSelfNonCubeNonPower(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner) || !mk.endsWith(";IIII)Z")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & 8) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 6; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153 || insns.get(i - 1).op() != 182
                        || !"(IIII)Z".equals(insns.get(i - 1).desc()) || insns.get(i - 2).op() != 3) {
                    continue;
                }
                if (Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 5)))
                        && Integer.valueOf(3).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 4)))
                        && Integer.valueOf(4).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 3)))
                        && ownerReturnsFalseForBothPowerQueries(owner, insns.get(i - 1), classes)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("self-noncube-nonpower", owner, true));
                }
            }
        }
    }

    private static boolean ownerReturnsFalseForBothPowerQueries(String owner,
            UnreachableClassFile.Insn powerCall, Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(
                powerCall.owner(), powerCall.name() + powerCall.desc(), classes);
        UnreachableClassFile.Mth wm = rk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (wm == null || wm.insns().size() > 35) return false;
        String normalCubeMk = null, blockPowerSig = null;
        for (UnreachableClassFile.Insn ins : wm.insns()) {
            if (ins.op() == 182 && "(III)Z".equals(ins.desc()) && normalCubeMk == null) {
                normalCubeMk = UnreachableHierarchy.resolveMethod(
                        ins.owner(), ins.name() + "(III)Z", classes);
            }
            if (ins.op() == 182 && ins.desc().startsWith("(L") && ins.desc().endsWith(";IIII)Z")) {
                blockPowerSig = ins.name() + ins.desc();
            }
        }
        if (normalCubeMk == null || blockPowerSig == null) return false;
        if (!returnsConstFalse(owner, blockPowerSig, classes)) return false;
        UnreachableClassFile.Mth ncm = UnreachableFreshInstanceProofs.methodOf(normalCubeMk, classes);
        if (ncm == null) return false;
        for (UnreachableClassFile.Insn ins : ncm.insns()) {
            if (ins.op() == 182 && "()Z".equals(ins.desc())
                    && UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                    && returnsConstFalse(owner, ins.name() + "()Z", classes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean returnsConstFalse(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String mk = UnreachableHierarchy.resolveMethod(owner, sig, classes);
        UnreachableClassFile.Mth m = mk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(mk, classes);
        return m != null && m.insns().size() == 2 && m.insns().get(0).op() == 3
                && m.insns().get(1).op() == 172;
    }

    private static void findSelfNotifyBreaksAbove(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !m.desc().endsWith(";IIII)V")) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            boolean upperDeletes = false, lowerDeletes = false;
            for (int i = 6; i + 7 < insns.size(); i++) {
                if (insns.get(i).op() == 159 && insns.get(i - 1).op() == 180
                        && insns.get(i - 3).op() == 182 && "(III)I".equals(insns.get(i - 3).desc())
                        && insns.get(i - 5).op() == 100 && insns.get(i - 6).op() == 4
                        && insns.get(i + 6).op() == 182 && "(IIII)Z".equals(insns.get(i + 6).desc())
                        && insns.get(i + 5).op() == 3) upperDeletes = true;
                if (insns.get(i).op() == 154 && insns.get(i - 1).op() == 182
                        && "(III)Z".equals(insns.get(i - 1).desc()) && insns.get(i - 3).op() == 100
                        && insns.get(i - 4).op() == 4 && insns.get(i + 6).op() == 182
                        && "(IIII)Z".equals(insns.get(i + 6).desc()) && insns.get(i + 5).op() == 3) {
                    lowerDeletes = true;
                }
            }
            if (!upperDeletes || !lowerDeletes) continue;
            for (int i = 10; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 160 || insns.get(i - 1).op() != 180
                        || insns.get(i - 2).op() != 42 || insns.get(i - 3).op() != 182
                        || !"(III)I".equals(insns.get(i - 3).desc()) || insns.get(i - 5).op() != 96
                        || insns.get(i - 6).op() != 4) continue;
                for (int j = i - 9; j >= Math.max(0, i - 16); j--) {
                    if (insns.get(j).op() == 182 && "(IIII)Z".equals(insns.get(j).desc())
                            && j >= 1 && insns.get(j - 1).op() == 3
                            && notifiesNeighborsSync(insns.get(j), m.sig(), classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("self-notify-above", "y+1 cleared", true));
                        break;
                    }
                }
            }
        }
    }

    private static boolean notifiesNeighborsSync(UnreachableClassFile.Insn setCall, String notifySig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(
                setCall.owner(), setCall.name() + setCall.desc(), classes);
        return callsSigWithin(rk, notifySig, classes, 0);
    }

    private static boolean callsSigWithin(String mk, String sig,
            Map<String, UnreachableClassFile.Cls> classes, int depth) {
        if (mk == null || depth > 4) return false;
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() != 182 && ins.op() != 183) continue;
            if (sig.equals(ins.name() + ins.desc())) return true;
            if ("(IIII)V".equals(ins.desc()) || "(IIII)Z".equals(ins.desc())) {
                String ck = UnreachableHierarchy.resolveMethod(
                        ins.owner(), ins.name() + ins.desc(), classes);
                if (callsSigWithin(ck, sig, classes, depth + 1)) return true;
            }
        }
        return false;
    }
}
