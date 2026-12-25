import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 all-callers fresh-or-cleared boolean flag argument proof.
 */
final class UnreachablePhase4FlagProofs {
    private UnreachablePhase4FlagProofs() { }

    static void findFreshOrClearedArgBool(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> boolGetters = findTrivialBoolGetters(classes, reachable);
        Map<String, String> flagClearers = findFlagClearers(classes, reachable);
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 4 || !cfg.live().get(2) || insns.get(1).op() != 182
                    || (insns.get(2).op() != 153 && insns.get(2).op() != 154)) continue;
            Integer argSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(0));
            int argIdx = argSlot == null ? -1 : refParamIdxOf(m, argSlot);
            if (argIdx < 0) continue;
            String gk = UnreachableHierarchy.resolveMethod(insns.get(1).owner(),
                    insns.get(1).name() + insns.get(1).desc(), classes);
            String fk = gk == null ? null : boolGetters.get(gk);
            if (fk == null) continue;
            if (allCallersPassFreshOrCleared(mk, argIdx, fk, flagClearers, classes, reachable,
                    instantiated, cfgs, dispatch)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(2,
                        new UnreachableCfg.GuardReason(
                                "fresh-or-cleared-arg", fk + "=false", insns.get(2).op() == 153));
            }
        }
    }

    private static Map<String, String> findTrivialBoolGetters(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, String> out = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.endsWith("()Z")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || m.insns().size() != 3 || m.insns().get(0).op() != 42
                    || m.insns().get(1).op() != 180 || !"Z".equals(m.insns().get(1).desc())
                    || m.insns().get(2).op() != 172) continue;
            String fk = UnreachableHierarchy.resolveField(
                    m.insns().get(1).owner(), m.insns().get(1).name(), "Z", classes);
            if (fk != null) out.put(mk, fk);
        }
        return out;
    }

    private static Map<String, String> findFlagClearers(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, String> out = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.endsWith("()V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || m.insns().size() != 4 || m.insns().get(0).op() != 42
                    || m.insns().get(1).op() != 3 || m.insns().get(2).op() != 181
                    || !"Z".equals(m.insns().get(2).desc()) || m.insns().get(3).op() != 177) continue;
            String fk = UnreachableHierarchy.resolveField(
                    m.insns().get(2).owner(), m.insns().get(2).name(), "Z", classes);
            if (fk != null) out.put(mk, fk);
        }
        return out;
    }

    private static boolean allCallersPassFreshOrCleared(String targetMk, int argIdx, String fk,
            Map<String, String> clearers, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) {
                    continue;
                }
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, argIdx,
                        UnreachableRefFieldProofs.paramDescs(ins.desc()).size(), targets);
                if (pos < 0 || !isFreshOrJustCleared(
                        ck, cm, insns, pos, fk, clearers, classes, instantiated)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean isFreshOrJustCleared(String ck, UnreachableClassFile.Mth cm,
            List<UnreachableClassFile.Insn> insns, int pos, String fk, Map<String, String> clearers,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated) {
        UnreachableClassFile.Insn arg = insns.get(pos);
        if (arg.op() == 183 && "<init>".equals(arg.name())) {
            return ctorLeavesFlagFalse(arg.owner(), fk, classes);
        }
        if (arg.op() == 184 && arg.desc().endsWith(";") && !arg.owner().startsWith("java/")) {
            String sk = UnreachableHierarchy.resolveMethod(
                    arg.owner(), arg.name() + arg.desc(), classes);
            return sk != null && factoryReturnsFreshWithFlagFalse(sk, fk, classes);
        }
        if (arg.op() == 182 && arg.desc().startsWith("()L")) {
            String fOwner = arg.owner(), fSig = arg.name() + arg.desc(), callerSig = cm.sig();
            boolean recvIsThis = pos >= 1 && insns.get(pos - 1).op() == 42;
            int checked = 0;
            for (String ic : instantiated) {
                if (!UnreachableHierarchy.isSubtype(ic, fOwner, classes)) continue;
                if (recvIsThis && !ck.equals(
                        UnreachableHierarchy.resolveMethod(ic, callerSig, classes))) continue;
                String impl = UnreachableHierarchy.resolveMethod(ic, fSig, classes);
                if (impl == null || !factoryReturnsFreshWithFlagFalse(impl, fk, classes)) {
                    return false;
                }
                checked++;
            }
            return checked > 0;
        }
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(arg);
        if (slot == null) return false;
        for (int j = pos - 1; j >= Math.max(1, pos - 12); j--) {
            if (insns.get(j).op() == 182 && "()V".equals(insns.get(j).desc())
                    && slot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 1)))) {
                String ckk = UnreachableHierarchy.resolveMethod(
                        insns.get(j).owner(), insns.get(j).name() + "()V", classes);
                if (fk.equals(clearers.get(ckk))) return true;
            }
            if (slot.equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(j)))) {
                return j >= 1 && isFreshOrJustCleared(
                        ck, cm, insns, j - 1, fk, clearers, classes, instantiated);
            }
        }
        return false;
    }

    private static boolean factoryReturnsFreshWithFlagFalse(String mk, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null || m.insns().size() > 20) return false;
        String baseOwner = fk.substring(0, fk.indexOf('#'));
        int rets = 0;
        for (int i = 1; i < m.insns().size(); i++) {
            if (m.insns().get(i).op() != 176) continue;
            rets++;
            UnreachableClassFile.Insn prev = m.insns().get(i - 1);
            if (prev.op() == 183 && "<init>".equals(prev.name())) {
                if (!ctorLeavesFlagFalse(prev.owner(), fk, classes)) return false;
            } else if (prev.op() == 192 && i >= 2 && m.insns().get(i - 2).op() == 182
                    && "java/lang/Class".equals(m.insns().get(i - 2).owner())
                    && "newInstance".equals(m.insns().get(i - 2).name())) {
                for (UnreachableClassFile.Cls c : classes.values()) {
                    if (UnreachableHierarchy.isSubtype(c.name(), prev.owner(), classes)
                            && !ctorLeavesFlagFalse(c.name(), fk, classes)) return false;
                }
                if (!UnreachableHierarchy.isSubtype(prev.owner(), baseOwner, classes)) return false;
            } else {
                return false;
            }
        }
        return rets > 0;
    }

    private static boolean ctorLeavesFlagFalse(String cls, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String cur = cls; cur != null; ) {
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c == null) break;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if (!"<init>".equals(m.name())) continue;
                for (int i = 1; i < m.insns().size(); i++) {
                    if (m.insns().get(i).op() == 181
                            && fk.equals(UnreachableHierarchy.resolveField(
                                    m.insns().get(i).owner(), m.insns().get(i).name(), "Z", classes))
                            && m.insns().get(i - 1).op() != 3) return false;
                }
            }
            cur = c.superName();
        }
        return true;
    }

    private static int refParamIdxOf(UnreachableClassFile.Mth m, int slot) {
        int cur = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (cur == slot && pds.get(p).startsWith("L")) return p;
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return -1;
    }
}
