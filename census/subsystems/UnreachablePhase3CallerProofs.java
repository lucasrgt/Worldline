import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound all-callers pre-invoke boolean-field store and caller-dominated boolean-getter guard
 * proofs over closed JAR bytecode.
 */
final class UnreachablePhase3CallerProofs {
    private UnreachablePhase3CallerProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> trivialGetters = findTrivialBoolGetters(classes, reachable, instantiated);
        for (String mk : reachable) {
            int hash = mk.indexOf('#');
            String owner = mk.substring(0, hash);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || "<init>".equals(m.name()) || "<clinit>".equals(m.name())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || !m.desc().startsWith("()")
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() < 3 || insns.get(0).op() != 42 || insns.get(1).op() != 180
                    || !"Z".equals(insns.get(1).desc())) continue;
            int op = insns.get(2).op();
            if ((op != 153 && op != 154) || !cfg.live().get(2)) continue;
            String fk = UnreachableHierarchy.resolveField(
                    insns.get(1).owner(), insns.get(1).name(), "Z", classes);
            if (fk == null) continue;
            Integer val = allCallersFixField(
                    owner, m, fk, trivialGetters, classes, reachable, instantiated, cfgs, dispatch);
            if (val != null) {
                boolean taken = (op == 153) ? (val == 0) : (val != 0);
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(2,
                        new UnreachableCfg.GuardReason("caller-bool-field", fk + "=" + val, taken));
            }
        }
    }

    private static Map<String, String> findTrivialBoolGetters(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated) {
        Map<String, String> out = new HashMap<>();
        for (String mk : reachable) {
            int hash = mk.indexOf('#');
            String owner = mk.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !"()Z".equals(m.desc()) || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) {
                continue;
            }
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (insns.size() != 3 || insns.get(0).op() != 42 || insns.get(1).op() != 180
                    || !"Z".equals(insns.get(1).desc()) || insns.get(2).op() != 172) continue;
            String fk = UnreachableHierarchy.resolveField(
                    insns.get(1).owner(), insns.get(1).name(), "Z", classes);
            if (fk == null) continue;
            boolean overridden = false;
            for (String ic : instantiated) {
                if (UnreachableHierarchy.isSubtype(ic, owner, classes)) {
                    String res = UnreachableHierarchy.resolveMethod(ic, m.sig(), classes);
                    if (res != null && !res.equals(mk)) { overridden = true; break; }
                }
            }
            if (!overridden) out.put(mk, fk);
        }
        return out;
    }

    private static Integer allCallersFixField(String owner, UnreachableClassFile.Mth target, String fk,
            Map<String, String> getters, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        Integer common = null;
        int sites = 0;
        String tSig = target.sig();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !tSig.equals(ins.name() + ins.desc())) continue;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                if (!ts.contains(owner + "#" + tSig)) continue;
                sites++;
                Integer v = matchPreStoreOrGetter(
                        insns, i, fk, getters, classes, instantiated, cfgs, dispatch, targets);
                if (v == null || (common != null && !common.equals(v))) return null;
                common = v;
            }
        }
        return sites > 0 ? common : null;
    }

    private static Integer matchPreStoreOrGetter(List<UnreachableClassFile.Insn> insns, int i,
            String fk, Map<String, String> getters, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch, Set<Integer> targets) {
        if (i >= 6) {
            Integer s2 = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
            Integer s1 = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 6));
            UnreachableClassFile.Insn g = insns.get(i - 5);
            int brOp = insns.get(i - 4).op(), retOp = insns.get(i - 2).op();
            if (s1 != null && s1.equals(s2) && (g.op() == 182 || g.op() == 183)
                    && (brOp == 153 || brOp == 154) && (retOp >= 172 && retOp <= 177)
                    && insns.get(i - 4).branchTargets()[0] == insns.get(i - 1).pc()
                    && !UnreachableBounds.anyTarget(insns, targets, i - 5, i - 2)) {
                String res = UnreachableHierarchy.resolveMethod(g.owner(), g.name() + g.desc(), classes);
                if (fk.equals(getters.get(res))) return brOp == 153 ? 0 : 1;
            }
        }
        if (i >= 6 && insns.get(i - 1).op() == 180 && insns.get(i - 2).op() == 42) {
            String recvF = UnreachableHierarchy.resolveField(
                    insns.get(i - 1).owner(), insns.get(i - 1).name(), insns.get(i - 1).desc(), classes);
            if (recvF == null) return null;
            for (int j = i - 3; j >= Math.max(2, i - 14); j--) {
                if (targets.contains(insns.get(j + 1).pc())) break;
                UnreachableClassFile.Insn ins = insns.get(j);
                if (ins.op() == 181 && fk.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), "Z", classes))) {
                    Integer cv = UnreachableHierarchy.intConstOf(insns.get(j - 1));
                    if (cv == null || (cv != 0 && cv != 1) || j < 3) return null;
                    if (insns.get(j - 2).op() != 180 || insns.get(j - 3).op() != 42) return null;
                    String rf2 = UnreachableHierarchy.resolveField(insns.get(j - 2).owner(),
                            insns.get(j - 2).name(), insns.get(j - 2).desc(), classes);
                    if (!recvF.equals(rf2)) return null;
                    for (int k = j + 1; k < i - 2; k++) {
                        int kop = insns.get(k).op();
                        if (kop == 181) {
                            String wf = UnreachableHierarchy.resolveField(
                                    insns.get(k).owner(), insns.get(k).name(),
                                    insns.get(k).desc(), classes);
                            if (fk.equals(wf) || recvF.equals(wf)) return null;
                        } else if (kop >= 182 && kop <= 185 && !insns.get(k).owner().startsWith("java/")) {
                            List<String> ts = UnreachableNonNullProofs.resolveTargets(
                                    insns.get(k), kop, classes, instantiated, dispatch);
                            if (ts.isEmpty()
                                    || UnreachablePhase3LoopProofs.writesFieldAny(
                                            ts, fk, classes, instantiated, cfgs, dispatch)
                                    || UnreachablePhase3LoopProofs.writesFieldAny(
                                            ts, recvF, classes, instantiated, cfgs, dispatch)) {
                                return null;
                            }
                        }
                    }
                    return cv;
                }
            }
        }
        return null;
    }
}
