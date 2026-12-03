import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR closed-{@code List} element constant-field proof: when a non-escaping
 * {@code this}-only {@code List} field holds only freshly constructed objects whose immutable
 * constructor-set {@code int} field takes values in a finite constant set {@code S}, narrows the
 * possible field values across {@code ==}/{@code !=} chains in methods invoked solely on elements
 * drawn from that list.
 */
final class UnreachableListElemProofs {
    private UnreachableListElemProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, Map<String, UnreachableListElemCtor.CtorVal>> ctorMap =
                UnreachableListElemCtor.findCtorIntParams(classes, reachable, cfgs);
        if (ctorMap.isEmpty()) return;
        Set<String> candLists = findCandidateListFields(classes);
        if (candLists.isEmpty()) return;
        Set<String> deadParams = findDeadRefParams(classes, reachable, cfgs);
        Map<String, List<String>> dispatch = new HashMap<>();
        UnreachableListElemScan.ScanData data = new UnreachableListElemScan.ScanData();
        for (String mkey : reachable) {
            UnreachableListElemScan.scanMethod(mkey, classes, instantiated, dispatch,
                    cfgs.get(mkey), ctorMap, deadParams, candLists, data);
        }
        Set<String> validLists = new HashSet<>(candLists);
        validLists.removeAll(data.badLists);
        if (validLists.isEmpty()) return;
        for (Map.Entry<String, Set<String>> e : data.callListSources.entrySet()) {
            String mkey = e.getKey();
            if (data.badCallTargets.contains(mkey) || e.getValue().size() != 1) continue;
            String lk = e.getValue().iterator().next();
            if (!validLists.contains(lk)) continue;
            String owner = mkey.substring(0, mkey.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)
                    || UnreachableRefFieldProofs.hasLiveSubtype(owner, instantiated, classes)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            if (UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) continue;
            Map<String, Set<Integer>> fieldSets = collectLeafFieldSets(owner, lk, classes, data);
            for (Map.Entry<String, Set<Integer>> fe : fieldSets.entrySet()) {
                narrowMethod(mkey, m, cfg, lk, fe.getKey(), fe.getValue(), classes, out);
            }
        }
    }

    private static Set<String> findCandidateListFields(Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> out = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(c.name())) continue;
            for (UnreachableClassFile.Fld f : c.fields()) {
                if ((f.access() & UnreachableClassFile.ACC_STATIC) == 0
                        && ("Ljava/util/List;".equals(f.desc())
                                || "Ljava/util/ArrayList;".equals(f.desc()))) {
                    out.add(c.name() + "#" + f.name() + ":" + f.desc());
                }
            }
        }
        return out;
    }

    private static Set<String> findDeadRefParams(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> out = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || m.insns().isEmpty()) continue;
            if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT
                    | UnreachableClassFile.ACC_NATIVE)) != 0) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            int slot = (m.access() & UnreachableClassFile.ACC_STATIC) == 0 ? 1 : 0;
            for (int p = 0; p < pds.size(); p++) {
                String pd = pds.get(p);
                if ((pd.startsWith("L") || pd.startsWith("[")) && !isSlotLoaded(m, cfg, slot)) {
                    out.add(mkey + "#" + p);
                }
                slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
            }
        }
        return out;
    }

    private static boolean isSlotLoaded(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            int slot) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            Integer s = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i));
            if (s != null && s == slot) return true;
        }
        return false;
    }

    private static Map<String, Set<Integer>> collectLeafFieldSets(String leafCls, String lk,
            Map<String, UnreachableClassFile.Cls> classes, UnreachableListElemScan.ScanData data) {
        List<UnreachableListElemScan.Val> allAdds = new java.util.ArrayList<>();
        for (Map.Entry<String, List<UnreachableListElemScan.Val>> e : data.addsByOwnerList.entrySet()) {
            int bar = e.getKey().indexOf('|');
            String addOwner = e.getKey().substring(0, bar);
            String addLk = e.getKey().substring(bar + 1);
            if (lk.equals(addLk) && UnreachableHierarchy.isSubtype(leafCls, addOwner, classes)) {
                allAdds.addAll(e.getValue());
            }
        }
        if (allAdds.isEmpty()) return Map.of();
        UnreachableListElemScan.Val first = allAdds.get(0);
        if (first.kind() != UnreachableListElemScan.Kind.OBJ_CONSTS) return Map.of();
        Map<String, Set<Integer>> result = new LinkedHashMap<>();
        for (String fk : first.consts().keySet()) {
            Set<Integer> vals = new LinkedHashSet<>();
            boolean ok = true;
            for (UnreachableListElemScan.Val v : allAdds) {
                if (v.kind() != UnreachableListElemScan.Kind.OBJ_CONSTS || !v.consts().containsKey(fk)) {
                    ok = false; break;
                }
                vals.add(v.consts().get(fk));
            }
            if (ok && !vals.isEmpty()) result.put(fk, Set.copyOf(vals));
        }
        return result;
    }

    private static void narrowMethod(String mkey, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, String lk, String fk, Set<Integer> initVals,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (n == 0 || overwritesSlot1(insns, cfg)) return;
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        List<Set<Integer>> inSet = new java.util.ArrayList<>(java.util.Collections.nCopies(n, null));
        Deque<Integer> q = new ArrayDeque<>();
        inSet.set(0, new LinkedHashSet<>(initVals));
        q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            Set<Integer> cur = inSet.get(i);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && cfg.live().get(hi)) joinInto(hi, cur, inSet, q);
                }
            }
            int op = ins.op();
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200 || op == 170 || op == 171) {
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti != null && cfg.live().get(ti)) joinInto(ti, cur, inSet, q);
                }
                continue;
            }
            Cmp cmp = matchParamFieldBranch(insns, i, targets, fk, classes);
            if (cmp != null) {
                Set<Integer> taken = new LinkedHashSet<>(), fall = new LinkedHashSet<>();
                for (int v : cur) {
                    if (evalCmp(cmp.op(), v, cmp.rhs())) taken.add(v); else fall.add(v);
                }
                Integer ti = pcToIdx.get(ins.branchTargets()[0]);
                if (!taken.isEmpty() && ti != null && cfg.live().get(ti)) joinInto(ti, taken, inSet, q);
                if (!fall.isEmpty() && i + 1 < n && cfg.live().get(i + 1)) joinInto(i + 1, fall, inSet, q);
                continue;
            }
            if (ins.branchTargets() != null) {
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti != null && cfg.live().get(ti)) joinInto(ti, cur, inSet, q);
                }
            }
            if (i + 1 < n && cfg.live().get(i + 1)) joinInto(i + 1, cur, inSet, q);
        }
        for (int i = 0; i < n; i++) {
            if (!cfg.live().get(i) || inSet.get(i) == null || inSet.get(i).isEmpty()) continue;
            Cmp cmp = matchParamFieldBranch(insns, i, targets, fk, classes);
            if (cmp == null) continue;
            boolean canTake = false, canFall = false;
            for (int v : inSet.get(i)) {
                if (evalCmp(cmp.op(), v, cmp.rhs())) canTake = true; else canFall = true;
            }
            if (canTake != canFall) {
                out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("list-elem-id", lk + ":" + fk + "=" + cmp.rhs(),
                                canTake));
            }
        }
    }

    private static Cmp matchParamFieldBranch(List<UnreachableClassFile.Insn> insns, int i,
            Set<Integer> targets, String fk, Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Insn br = insns.get(i);
        int op = br.op();
        if (op >= 153 && op <= 158 && i >= 2
                && !targets.contains(insns.get(i - 1).pc()) && !targets.contains(br.pc())) {
            UnreachableClassFile.Insn gf = insns.get(i - 1);
            if (insns.get(i - 2).op() == 43 && gf.op() == 180
                    && fk.equals(UnreachableHierarchy.resolveField(
                            gf.owner(), gf.name(), gf.desc(), classes))) {
                return new Cmp(op, 0);
            }
        } else if (op >= 159 && op <= 164 && i >= 3
                && !targets.contains(insns.get(i - 2).pc())
                && !targets.contains(insns.get(i - 1).pc()) && !targets.contains(br.pc())) {
            Integer rhs = UnreachableHierarchy.intConstOf(insns.get(i - 1));
            UnreachableClassFile.Insn gf = insns.get(i - 2);
            if (rhs != null && insns.get(i - 3).op() == 43 && gf.op() == 180
                    && fk.equals(UnreachableHierarchy.resolveField(
                            gf.owner(), gf.name(), gf.desc(), classes))) {
                return new Cmp(op, rhs);
            }
        }
        return null;
    }

    private static boolean evalCmp(int op, int v, int rhs) {
        return switch (op) {
            case 153, 159 -> v == rhs;
            case 154, 160 -> v != rhs;
            case 155, 161 -> v < rhs;
            case 156, 162 -> v >= rhs;
            case 157, 163 -> v > rhs;
            case 158, 164 -> v <= rhs;
            default -> false;
        };
    }

    private static boolean overwritesSlot1(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg) {
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 76 || (ins.op() == 58 && ins.intVal() == 1)) return true;
        }
        return false;
    }

    private static void joinInto(int idx, Set<Integer> vals, List<Set<Integer>> inSet, Deque<Integer> q) {
        if (inSet.get(idx) == null) { inSet.set(idx, new LinkedHashSet<>(vals)); q.add(idx); }
        else if (inSet.get(idx).addAll(vals)) q.add(idx);
    }

    private record Cmp(int op, int rhs) { }
}
