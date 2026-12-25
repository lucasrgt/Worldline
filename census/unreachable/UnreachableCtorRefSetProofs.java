import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR closed-hierarchy constructor static-final reference field value-set inference:
 * when a single-write instance field is only assigned from a forwarded constructor parameter and
 * every live instantiation of a hierarchy passes immutable {@code static final} reference fields,
 * returns the exact finite candidate set for exhaustive reference checks.
 */
final class UnreachableCtorRefSetProofs {
    private UnreachableCtorRefSetProofs() { }

    static Map<String, List<String>> findClosedCtorRefFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable, Set<String> instantiated,
            Set<String> ldcClasses, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, String> singleInitWriter = new HashMap<>();
        Set<String> badFields = new HashSet<>();
        for (String ck : reachable) {
            String owner = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181 || !insns.get(i).desc().startsWith("L")) {
                    continue;
                }
                UnreachableClassFile.Insn ins = insns.get(i);
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                String decl = fk.substring(0, fk.indexOf('#'));
                Integer ld = i >= 2 && insns.get(i - 2).op() == 42
                        ? UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)) : null;
                if (!"<init>".equals(m.name()) || !owner.equals(decl) || ld == null) {
                    badFields.add(fk);
                } else if (singleInitWriter.putIfAbsent(fk, ck + ":" + ld) != null) {
                    badFields.add(fk);
                }
            }
        }
        singleInitWriter.keySet().removeAll(badFields);
        if (singleInitWriter.isEmpty()) return Map.of();
        Map<String, Map<Integer, Set<String>>> ctorArgVals = collectCtorStaticFinalArgs(
                classes, reachable, cfgs);
        Map<String, List<String>> out = new HashMap<>();
        for (Map.Entry<String, String> e : singleInitWriter.entrySet()) {
            String fk = e.getKey(), val = e.getValue();
            int cIdx = val.lastIndexOf(':');
            String rootInit = val.substring(0, cIdx);
            int rootSlot = Integer.parseInt(val.substring(cIdx + 1));
            String declOwner = fk.substring(0, fk.indexOf('#'));
            Map<String, Integer> fwdParamIdx = computeCtorForwarding(
                    rootInit, paramIdxForRefSlot(classes, rootInit, rootSlot), classes, reachable);
            if (fwdParamIdx.isEmpty()) continue;
            for (UnreachableClassFile.Cls c : classes.values()) {
                if (!UnreachableHierarchy.isSubtype(c.name(), declOwner, classes)) continue;
                List<String> vals = closedValuesForHierarchy(
                        c.name(), classes, instantiated, ldcClasses, fwdParamIdx, ctorArgVals);
                if (vals != null && vals.size() >= 2 && vals.size() <= 8) {
                    out.put(c.name() + "|" + fk, vals);
                }
            }
        }
        return out;
    }

    private static Map<String, Map<Integer, Set<String>>> collectCtorStaticFinalArgs(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Map<Integer, Set<String>>> out = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 183 || !"<init>".equals(ins.name())) continue;
                if ("<init>".equals(m.name()) && ck.startsWith(ins.owner() + "#")) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                String callee = ins.owner() + "#<init>" + ins.desc();
                for (int a = 0; a < pds.size(); a++) {
                    if (!pds.get(a).startsWith("L")) continue;
                    int pos = UnreachableRefFieldProofs.locateArg(insns, i, a, pds.size(), targets);
                    String sf = pos >= 0 ? staticFinalRefAt(insns.get(pos), classes) : null;
                    out.computeIfAbsent(callee, k -> new HashMap<>())
                            .computeIfAbsent(a, k -> new LinkedHashSet<>()).add(sf != null ? sf : "*");
                }
            }
        }
        return out;
    }

    private static Map<String, Integer> computeCtorForwarding(String rootInit, int rootArg,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Integer> map = new HashMap<>();
        if (rootArg < 0) return map;
        map.put(rootInit, rootArg);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (String mk : reachable) {
                if (map.containsKey(mk)) continue;
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
                if (m == null || !"<init>".equals(m.name()) || UnreachableBounds.hasWide(m.insns())) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
                for (int i = 0; i < insns.size(); i++) {
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() != 183 || !"<init>".equals(ins.name())) continue;
                    Integer targetArg = map.get(ins.owner() + "#<init>" + ins.desc());
                    if (targetArg == null) continue;
                    List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                    int pos = UnreachableRefFieldProofs.locateArg(insns, i, targetArg, pds.size(), targets);
                    Integer ld = pos >= 0 ? UnreachableFreshInstanceProofs.aloadSlot(insns.get(pos)) : null;
                    int pIdx = ld != null && !UnreachableLocalNullProofs.writesAnyRefSlot(insns, ld)
                            ? paramIdxForRefSlot(classes, mk, ld) : -1;
                    if (pIdx >= 0) { map.put(mk, pIdx); changed = true; }
                    break;
                }
            }
        }
        return map;
    }

    private static List<String> closedValuesForHierarchy(String base,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Set<String> ldcClasses, Map<String, Integer> fwdParamIdx,
            Map<String, Map<Integer, Set<String>>> ctorArgVals) {
        Set<String> vals = new LinkedHashSet<>();
        int subs = 0;
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, base, classes)) continue;
            if (ldcClasses.contains(ic)) return null;
            subs++;
            UnreachableClassFile.Cls c = classes.get(ic);
            if (c == null) return null;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if (!"<init>".equals(m.name())) continue;
                String mk = ic + "#" + m.sig();
                Map<Integer, Set<String>> perArg = ctorArgVals.get(mk);
                if (perArg == null) continue;
                Integer argIdx = fwdParamIdx.get(mk);
                if (argIdx == null) return null;
                Set<String> vs = perArg.get(argIdx);
                if (vs == null || vs.isEmpty() || vs.contains("*")) return null;
                vals.addAll(vs);
            }
        }
        return subs > 0 && !vals.isEmpty() ? new ArrayList<>(vals) : null;
    }

    private static String staticFinalRefAt(UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (ins.op() != 178 || !ins.desc().startsWith("L")) return null;
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        if (fk == null) return null;
        UnreachableClassFile.Cls c = classes.get(fk.substring(0, fk.indexOf('#')));
        if (c == null) return null;
        int sf = UnreachableClassFile.ACC_STATIC | 0x0010;
        for (UnreachableClassFile.Fld f : c.fields()) {
            if (f.name().equals(ins.name()) && f.desc().equals(ins.desc()) && (f.access() & sf) == sf) {
                return fk;
            }
        }
        return null;
    }

    private static int paramIdxForRefSlot(Map<String, UnreachableClassFile.Cls> classes, String mk, int slot) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return -1;
        int cur = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (cur == slot && pds.get(p).startsWith("L")) return p;
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return -1;
    }
}
