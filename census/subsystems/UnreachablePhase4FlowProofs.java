import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ control-flow and type proofs: do-while exit postcondition ({@code a.f <= 0})
 * and closed-field {@code instanceof} exhaustion.
 */
final class UnreachablePhase4FlowProofs {
    private UnreachablePhase4FlowProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findDoWhileExitPostcond(classes, reachable, cfgs, out);
        findClosedFieldInstanceofExhaust(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findDoWhileExitPostcond(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> postLeZero = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !m.desc().endsWith(";)Z")) continue;
            String fk = matchDoWhileLeZeroPostcond(m, classes);
            if (fk != null) postLeZero.put(mk, fk);
        }
        if (postLeZero.isEmpty()) return;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 157 || insns.get(i - 1).op() != 180
                        || !"I".equals(insns.get(i - 1).desc()) || insns.get(i - 2).op() != 180
                        || insns.get(i - 3).op() != 42) continue;
                String cntF = UnreachableHierarchy.resolveField(
                        insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes);
                String objF = UnreachableHierarchy.resolveField(insns.get(i - 2).owner(),
                        insns.get(i - 2).name(), insns.get(i - 2).desc(), classes);
                if (cntF == null || objF == null) continue;
                int curPc = insns.get(i).pc();
                for (int j = i - 4; j >= 4; j--) {
                    if (insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > curPc
                            && insns.get(j - 1).op() == 182 && insns.get(j - 2).op() == 180
                            && objF.equals(UnreachableHierarchy.resolveField(insns.get(j - 2).owner(),
                                    insns.get(j - 2).name(), insns.get(j - 2).desc(), classes))) {
                        String ck = UnreachableHierarchy.resolveMethod(insns.get(j - 1).owner(),
                                insns.get(j - 1).name() + insns.get(j - 1).desc(), classes);
                        if (cntF.equals(postLeZero.get(ck))
                                && noFieldMutationBetween(insns, j + 1, i - 3, cntF, objF, classes)) {
                            out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                    new UnreachableCfg.GuardReason(
                                            "dowhile-exit-postcond", cntF + "<=0", false));
                            break;
                        }
                    }
                }
            }
        }
    }

    private static boolean noFieldMutationBetween(List<UnreachableClassFile.Insn> insns, int from,
            int to, String cntF, String objF, Map<String, UnreachableClassFile.Cls> classes) {
        for (int k = from; k < to; k++) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if (ins.op() == 181) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (cntF.equals(fk) || objF.equals(fk)) return false;
            }
            if (ins.op() >= 182 && ins.op() <= 185
                    && !"java/util/Random".equals(ins.owner())
                    && calleeWritesField(ins, cntF, objF, classes, 0)) return false;
        }
        return true;
    }

    private static boolean calleeWritesField(UnreachableClassFile.Insn call, String cntF, String objF,
            Map<String, UnreachableClassFile.Cls> classes, int depth) {
        if (depth > 2) return false;
        String rk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + call.desc(), classes);
        UnreachableClassFile.Mth m = rk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (m == null) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() == 181) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (cntF.equals(fk) || objF.equals(fk)) return true;
            } else if (ins.op() >= 182 && ins.op() <= 185
                    && calleeWritesField(ins, cntF, objF, classes, depth + 1)) return true;
        }
        return false;
    }

    private static String matchDoWhileLeZeroPostcond(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        String fk = null;
        int loopStartPc = -1, loopEndIdx = -1;
        Integer oldSlot = null;
        for (int i = 6; i < insns.size(); i++) {
            if (insns.get(i).op() == 161 && insns.get(i).branchTargets()[0] < insns.get(i).pc()
                    && insns.get(i - 2).op() == 180 && "I".equals(insns.get(i - 2).desc())
                    && Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 3)))
                    && insns.get(i - 4).op() == 158 && insns.get(i - 5).op() == 180
                    && Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 6)))) {
                String f1 = UnreachableHierarchy.resolveField(
                        insns.get(i - 2).owner(), insns.get(i - 2).name(), "I", classes);
                String f2 = UnreachableHierarchy.resolveField(
                        insns.get(i - 5).owner(), insns.get(i - 5).name(), "I", classes);
                oldSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                if (f1 != null && f1.equals(f2) && oldSlot != null) {
                    fk = f1;
                    loopStartPc = insns.get(i).branchTargets()[0];
                    loopEndIdx = i;
                    break;
                }
            }
        }
        if (fk == null || loopEndIdx + 6 >= insns.size()) return null;
        if (!Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(loopEndIdx + 1)))
                || insns.get(loopEndIdx + 2).op() != 180
                || !fk.equals(UnreachableHierarchy.resolveField(insns.get(loopEndIdx + 2).owner(),
                        insns.get(loopEndIdx + 2).name(), "I", classes))
                || !oldSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(loopEndIdx + 3)))
                || insns.get(loopEndIdx + 4).op() != 162 || insns.get(loopEndIdx + 5).op() != 4) {
            return null;
        }
        for (int i = 1; i < insns.size(); i++) {
            if (insns.get(i).op() != 172) continue;
            if (i <= loopEndIdx + 8 && insns.get(i).pc() > loopStartPc) continue;
            if (insns.get(i - 1).op() == 3) continue;
            if (insns.get(i - 1).op() == 4 && i >= 3 && insns.get(i - 2).op() == 181
                    && insns.get(i - 3).op() == 3 && fk.equals(UnreachableHierarchy.resolveField(
                            insns.get(i - 2).owner(), insns.get(i - 2).name(), "I", classes))) {
                continue;
            }
            return null;
        }
        return fk;
    }

    private static void findClosedFieldInstanceofExhaust(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153 || insns.get(i - 1).op() != 193
                        || insns.get(i - 2).op() != 180 || insns.get(i - 3).op() != 42) continue;
                String fk = UnreachableHierarchy.resolveField(insns.get(i - 2).owner(),
                        insns.get(i - 2).name(), insns.get(i - 2).desc(), classes);
                if (fk == null) continue;
                Set<String> excluded = collectPriorElseInstanceofs(insns, i, fk, classes);
                if (excluded.size() < 2 || !hasNonNullDomCheck(insns, i, fk, classes)) continue;
                String lastType = insns.get(i - 1).owner();
                Set<String> allowed = collectOwnerFieldAssignedTypes(
                        owner, fk, classes, reachable, instantiated, cfgs, dispatch);
                if (allowed == null || allowed.isEmpty()) continue;
                boolean allCovered = true;
                for (String t : allowed) {
                    boolean isExcl = false;
                    for (String ex : excluded) {
                        if (UnreachableHierarchy.isSubtype(t, ex, classes)) { isExcl = true; break; }
                    }
                    if (!isExcl && !UnreachableHierarchy.isSubtype(t, lastType, classes)) {
                        allCovered = false;
                        break;
                    }
                }
                if (allCovered) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason(
                                    "closed-field-exhaust", fk + "<:" + lastType, false));
                }
            }
        }
    }

    private static Set<String> collectPriorElseInstanceofs(List<UnreachableClassFile.Insn> insns,
            int idx, String fk, Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> out = new HashSet<>();
        int chainStartPc = insns.get(idx - 3).pc();
        int idxPc = insns.get(idx).pc();
        for (int j = idx - 4; j >= 3; j--) {
            if (insns.get(j).op() == 153 && insns.get(j - 1).op() == 193
                    && insns.get(j - 2).op() == 180 && insns.get(j - 3).op() == 42
                    && insns.get(j).branchTargets()[0] == chainStartPc
                    && fk.equals(UnreachableHierarchy.resolveField(insns.get(j - 2).owner(),
                            insns.get(j - 2).name(), insns.get(j - 2).desc(), classes))) {
                int endIdx = pcToIdx(insns, chainStartPc) - 1;
                if (endIdx > j && insns.get(endIdx).op() == 167
                        && insns.get(endIdx).branchTargets()[0] > idxPc) {
                    out.add(insns.get(j - 1).owner());
                    chainStartPc = insns.get(j - 3).pc();
                }
            }
        }
        return out;
    }

    private static int pcToIdx(List<UnreachableClassFile.Insn> insns, int pc) {
        for (int i = 0; i < insns.size(); i++) if (insns.get(i).pc() == pc) return i;
        return -1;
    }

    private static boolean hasNonNullDomCheck(List<UnreachableClassFile.Insn> insns, int idx,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        int curPc = insns.get(idx).pc();
        for (int j = 2; j < idx; j++) {
            if (insns.get(j).op() == 198 && insns.get(j).branchTargets()[0] > curPc
                    && insns.get(j - 1).op() == 180 && insns.get(j - 2).op() == 42
                    && fk.equals(UnreachableHierarchy.resolveField(insns.get(j - 1).owner(),
                            insns.get(j - 1).name(), insns.get(j - 1).desc(), classes))) return true;
        }
        return false;
    }

    private static Set<String> collectOwnerFieldAssignedTypes(String targetOwner, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        Set<String> types = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes))) {
                    continue;
                }
                if (insns.get(i - 1).op() == 1) continue;
                if (!Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) {
                    return null;
                }
                if (!collectSetterArgTypesForOwner(
                        mk, targetOwner, types, classes, reachable, instantiated, cfgs, dispatch)) {
                    return null;
                }
            }
        }
        return types;
    }

    private static boolean collectSetterArgTypesForOwner(String setterMk, String targetOwner,
            Set<String> types, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = setterMk.substring(setterMk.indexOf('#') + 1);
        for (String ck : reachable) {
            String cOwner = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(setterMk)) continue;
                if (ins.op() == 183 && cm.sig().equals(sig)) continue;
                if (!UnreachableHierarchy.isSubtype(targetOwner, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), targetOwner, classes)) continue;
                if (insns.get(i - 1).op() == 1) continue;
                if (insns.get(i - 1).op() == 42) {
                    if (i >= 2 && insns.get(i - 2).op() == 180
                            && UnreachableHierarchy.isSubtype(cOwner, targetOwner, classes)) continue;
                    for (String sub : instantiated) {
                        if (UnreachableHierarchy.isSubtype(sub, cOwner, classes)) types.add(sub);
                    }
                    if (instantiated.contains(cOwner)) types.add(cOwner);
                } else {
                    return false;
                }
            }
        }
        return true;
    }
}
