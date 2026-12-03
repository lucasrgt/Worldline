import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves single-write constructor-initialized {@code int} instance fields and propagates their
 * constructor parameter index or constant value across {@code this}/{@code super} constructor
 * chains for {@link UnreachableListElemProofs}.
 */
final class UnreachableListElemCtor {
    private UnreachableListElemCtor() { }

    static Map<String, Map<String, CtorVal>> findCtorIntParams(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> validFields = findSingleCtorWriteIntFields(classes, reachable, cfgs);
        if (validFields.isEmpty()) return Map.of();
        Map<String, Map<String, CtorVal>> ctorMap = new HashMap<>();
        for (int round = 0; round < 6; round++) {
            boolean changed = false;
            for (String mkey : reachable) {
                String owner = mkey.substring(0, mkey.indexOf('#'));
                if (UnreachableAnalyzer.isThirdParty(owner)) continue;
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
                if (m == null || cfg == null || !"<init>".equals(m.name())) continue;
                Map<String, CtorVal> res = analyzeCtor(owner, m, cfg, classes, validFields, ctorMap);
                if (!res.isEmpty() && !res.equals(ctorMap.get(mkey))) {
                    ctorMap.put(mkey, res);
                    changed = true;
                }
            }
            if (!changed) break;
        }
        return ctorMap;
    }

    private static Set<String> findSingleCtorWriteIntFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> seen = new HashSet<>(), bad = new HashSet<>();
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            Map<String, Integer> perMethod = new HashMap<>();
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 181 || !"I".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                seen.add(fk);
                String decl = fk.substring(0, fk.indexOf('#'));
                int c = perMethod.merge(fk, 1, Integer::sum);
                if (!"<init>".equals(m.name()) || !decl.equals(owner) || c > 1) bad.add(fk);
            }
        }
        seen.removeAll(bad);
        return seen;
    }

    private static Map<String, CtorVal> analyzeCtor(String owner, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> validFields, Map<String, Map<String, CtorVal>> ctorMap) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (n == 0 || UnreachableBounds.hasWide(insns)) return Map.of();
        Map<Integer, Integer> pcToIdx = UnreachableListElemScan.indexPcs(insns);
        var initLoc = new UnreachableListElemScan.Val[UnreachableEscapeStepper.computeMaxLocals(m)];
        for (int k = 0; k < initLoc.length; k++) initLoc[k] = UnreachableListElemScan.OTHER;
        if (initLoc.length > 0) initLoc[0] = UnreachableListElemScan.THIS;
        int slot = 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if ("I".equals(pd) && slot < initLoc.length) {
                initLoc[slot] = new UnreachableListElemScan.Val(
                        UnreachableListElemScan.Kind.PARAM, p, null, Map.of());
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        Map<String, CtorVal> out = new LinkedHashMap<>();
        Set<String> conflict = new HashSet<>();
        var inLoc = new UnreachableListElemScan.Val[n][];
        var inStk = new UnreachableListElemScan.Val[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc; inStk[0] = new UnreachableListElemScan.Val[0]; q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            var loc = inLoc[i].clone();
            List<UnreachableListElemScan.Val> stk = new ArrayList<>(inStk[i].length + 4);
            Collections.addAll(stk, inStk[i]);
            inspectCtorInsn(owner, ins, stk, classes, validFields, ctorMap, out, conflict);
            int mode = UnreachableListElemScan.stepSimple(
                    ins, loc, stk, classes, null, null, null, null, null);
            if (mode < 0) return Map.of();
            if (mode == 1) continue;
            if (!UnreachableListElemScan.propagate(
                    ins, i, n, mode, loc, stk, pcToIdx, cfg, inLoc, inStk, q, null)) {
                return Map.of();
            }
        }
        for (String bad : conflict) out.remove(bad);
        return out;
    }

    private static void inspectCtorInsn(String owner, UnreachableClassFile.Insn ins,
            List<UnreachableListElemScan.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> validFields, Map<String, Map<String, CtorVal>> ctorMap,
            Map<String, CtorVal> out, Set<String> conflict) {
        int op = ins.op();
        if (op == 181 && "I".equals(ins.desc()) && stk.size() >= 2) {
            var v = stk.get(stk.size() - 1);
            var r = stk.get(stk.size() - 2);
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            if (fk != null && validFields.contains(fk) && r.kind() == UnreachableListElemScan.Kind.THIS) {
                recordCtorVal(fk, toCtorVal(v), out, conflict);
            }
        } else if (op == 183 && "<init>".equals(ins.name())) {
            List<String> cpds = UnreachableRefFieldProofs.paramDescs(ins.desc());
            int aritySlots = slotCount(cpds);
            if (stk.size() <= aritySlots) return;
            var recv = stk.get(stk.size() - 1 - aritySlots);
            if (recv.kind() != UnreachableListElemScan.Kind.THIS) return;
            if (!ins.owner().equals(owner)
                    && !UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)) return;
            Map<String, CtorVal> sup = ctorMap.get(ins.owner() + "#<init>" + ins.desc());
            if (sup == null) return;
            var cargs = peekArgs(stk, cpds);
            for (Map.Entry<String, CtorVal> e : sup.entrySet()) {
                CtorVal cv = e.getValue().isParam() ? toCtorVal(cargs[e.getValue().val()]) : e.getValue();
                recordCtorVal(e.getKey(), cv, out, conflict);
            }
        }
    }

    private static void recordCtorVal(String fk, CtorVal cv, Map<String, CtorVal> out,
            Set<String> conflict) {
        if (cv == null) { conflict.add(fk); return; }
        CtorVal prev = out.putIfAbsent(fk, cv);
        if (prev != null && !prev.equals(cv)) conflict.add(fk);
    }

    private static CtorVal toCtorVal(UnreachableListElemScan.Val v) {
        if (v.kind() == UnreachableListElemScan.Kind.PARAM) return new CtorVal(true, v.intVal());
        if (v.kind() == UnreachableListElemScan.Kind.INT_CONST) return new CtorVal(false, v.intVal());
        return null;
    }

    private static int slotCount(List<String> pds) {
        int s = 0; for (String p : pds) s += ("J".equals(p) || "D".equals(p)) ? 2 : 1; return s;
    }

    private static UnreachableListElemScan.Val[] peekArgs(
            List<UnreachableListElemScan.Val> stk, List<String> pds) {
        var out = new UnreachableListElemScan.Val[pds.size()];
        int pos = stk.size();
        for (int a = pds.size() - 1; a >= 0; a--) {
            pos -= ("J".equals(pds.get(a)) || "D".equals(pds.get(a))) ? 2 : 1;
            out[a] = stk.get(pos);
        }
        return out;
    }

    record CtorVal(boolean isParam, int val) { }
}
