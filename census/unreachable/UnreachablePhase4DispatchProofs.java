import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4+++ predicate-guarded virtual dispatch narrowing: if a virtual hook {@code Base#m}
 * is invoked exclusively on {@code this} or {@code arg1} inside {@code Base#h(Base)} (and its
 * overrides), and every live call site of {@code Base#h(Base)} both guards its receiver with a
 * zero-arg boolean predicate {@code recv.pred()} and passes an {@code arg1} whose static type is
 * disjoint from concrete subtype {@code C} where {@code C#pred()} returns constant {@code false},
 * then {@code C#m} can never be dispatched.
 */
final class UnreachablePhase4DispatchProofs {
    private UnreachablePhase4DispatchProofs() { }

    static UnreachableRegistryProofs.RegistryResult narrow(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            UnreachableRegistryProofs.RegistryResult baseReg) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return baseReg;
        }
        Map<String, List<CallRec>> bySig = indexVirtualCalls(classes, reachable, cfgs);
        Map<String, Set<String>> allowed = new HashMap<>(baseReg.allowedVirtual());
        boolean changed = false;
        for (UnreachableClassFile.Cls base : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(base.name())) continue;
            String selfDesc = "(L" + base.name() + ";)V";
            for (UnreachableClassFile.Mth h : base.methods()) {
                if (!selfDesc.equals(h.desc()) || (h.access() & 8) != 0) continue;
                List<CallRec> hSites = matchingCalls(base.name(), h.sig(), bySig, classes);
                if (hSites.isEmpty()) continue;
                Set<String> blocked = findBlockedSubtypes(base.name(), hSites, classes, instantiated);
                if (blocked.isEmpty()) continue;
                Set<String> hFamily = familyMethods(base.name(), h.sig(), classes, instantiated);
                for (String mSig : findHookSigs(base.name(), h, classes)) {
                    if (!onlyCalledFromFamilyOnThisOrArg1(base.name(), mSig, hFamily, bySig, classes)) {
                        continue;
                    }
                    Set<String> keep = new LinkedHashSet<>();
                    for (String ic : instantiated) {
                        if (UnreachableHierarchy.isSubtype(ic, base.name(), classes)
                                && !blocked.contains(ic)) {
                            keep.add(ic);
                        }
                    }
                    String key = base.name() + "#" + mSig;
                    Set<String> prev = allowed.get(key);
                    if (prev != null) keep.retainAll(prev);
                    if (!keep.equals(prev)) {
                        allowed.put(key, Set.copyOf(keep));
                        changed = true;
                    }
                }
            }
        }
        return changed ? new UnreachableRegistryProofs.RegistryResult(
                Map.copyOf(allowed), baseReg.freshLoads()) : baseReg;
    }

    private static Map<String, List<CallRec>> indexVirtualCalls(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, List<CallRec>> bySig = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 182 || ins.op() == 183 || ins.op() == 185) {
                    bySig.computeIfAbsent(ins.name() + ins.desc(), k -> new ArrayList<>())
                            .add(new CallRec(ck, cm, i, ins));
                }
            }
        }
        return bySig;
    }

    private static List<CallRec> matchingCalls(String base, String sig,
            Map<String, List<CallRec>> bySig, Map<String, UnreachableClassFile.Cls> classes) {
        List<CallRec> res = new ArrayList<>();
        for (CallRec cr : bySig.getOrDefault(sig, List.of())) {
            if (UnreachableHierarchy.isSubtype(cr.ins.owner(), base, classes)
                    || UnreachableHierarchy.isSubtype(base, cr.ins.owner(), classes)) {
                res.add(cr);
            }
        }
        return res;
    }

    private static Set<String> findBlockedSubtypes(String base, List<CallRec> sites,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated) {
        Set<String> blocked = new HashSet<>();
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, base, classes)) continue;
            if (allSitesExclude(ic, base, sites, classes)) blocked.add(ic);
        }
        return blocked;
    }

    private static boolean allSitesExclude(String ic, String base, List<CallRec> sites,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (CallRec cr : sites) {
            if (cr.ins.op() != 182) return false;
            List<UnreachableClassFile.Insn> insns = cr.cm.insns();
            if (cr.idx < 2 || insns.get(cr.idx - 1).op() != 42) return false;
            String argType = cr.ck.substring(0, cr.ck.indexOf('#'));
            if (UnreachableHierarchy.isSubtype(ic, argType, classes)
                    || UnreachableHierarchy.isSubtype(argType, ic, classes)) return false;
            Integer recvSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(cr.idx - 2));
            if (recvSlot == null || !receiverGuardedFalseFor(ic, insns, cr.idx, recvSlot, classes)) {
                return false;
            }
        }
        return true;
    }

    private static boolean receiverGuardedFalseFor(String ic, List<UnreachableClassFile.Insn> insns,
            int callIdx, int recvSlot, Map<String, UnreachableClassFile.Cls> classes) {
        int callPc = insns.get(callIdx).pc();
        for (int j = callIdx - 3; j >= Math.max(2, callIdx - 12); j--) {
            if (insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > callPc) {
                UnreachableClassFile.Insn prev = insns.get(j - 1);
                if (prev.op() == 182 && "()Z".equals(prev.desc())
                        && Integer.valueOf(recvSlot).equals(
                                UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))
                        && returnsConstFalse(ic, prev.name() + "()Z", classes)) {
                    return true;
                }
                if (prev.op() == 193 && prev.owner() != null
                        && Integer.valueOf(recvSlot).equals(
                                UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))
                        && !UnreachableHierarchy.isSubtype(ic, prev.owner(), classes)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean returnsConstFalse(String cls, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(cls, sig, classes);
        UnreachableClassFile.Mth m = rk == null ? null : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        return m != null && m.insns().size() == 2 && m.insns().get(0).op() == 3 && m.insns().get(1).op() == 172;
    }

    private static Set<String> familyMethods(String base, String hSig,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated) {
        Set<String> fam = new HashSet<>();
        fam.add(base + "#" + hSig);
        for (String ic : instantiated) {
            if (UnreachableHierarchy.isSubtype(ic, base, classes)) {
                String rk = UnreachableHierarchy.resolveMethod(ic, hSig, classes);
                if (rk != null) fam.add(rk);
            }
        }
        return fam;
    }

    private static Set<String> findHookSigs(String base, UnreachableClassFile.Mth h,
            Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> hooks = new LinkedHashSet<>();
        for (UnreachableClassFile.Insn ins : h.insns()) {
            if (ins.op() == 182 && base.equals(ins.owner()) && "(DDD)V".equals(ins.desc())) {
                hooks.add(ins.name() + ins.desc());
            }
        }
        return hooks;
    }

    private static boolean onlyCalledFromFamilyOnThisOrArg1(String base, String mSig,
            Set<String> hFamily, Map<String, List<CallRec>> bySig,
            Map<String, UnreachableClassFile.Cls> classes) {
        int sites = 0;
        for (CallRec cr : bySig.getOrDefault(mSig, List.of())) {
            if (!UnreachableHierarchy.isSubtype(cr.ins.owner(), base, classes)
                    && !UnreachableHierarchy.isSubtype(base, cr.ins.owner(), classes)) continue;
            sites++;
            if (!hFamily.contains(cr.ck) || cr.ins.op() != 182) return false;
            Integer recv = receiverOfTripleDoubleCall(cr.cm.insns(), cr.idx);
            if (recv == null || (recv != 0 && recv != 1)) return false;
        }
        return sites > 0;
    }

    private static Integer receiverOfTripleDoubleCall(List<UnreachableClassFile.Insn> insns, int callIdx) {
        int depth = 6;
        for (int k = callIdx - 1; k >= Math.max(0, callIdx - 18); k--) {
            UnreachableClassFile.Insn ins = insns.get(k);
            int op = ins.op();
            if (op == 119) continue; // dneg
            if (op == 24 || (op >= 38 && op <= 41) || op == 14 || op == 15 || op == 20) depth -= 2;
            else if (op == 180 && "D".equals(ins.desc())) depth -= 1;
            else if (op == 103 || op == 107 || op == 99 || op == 111) depth += 2;
            else if (op == 42 || op == 43) {
                if (depth == 0) return op - 42;
                depth -= 1;
            } else return null;
        }
        return null;
    }

    private record CallRec(String ck, UnreachableClassFile.Mth cm, int idx, UnreachableClassFile.Insn ins) { }
}
