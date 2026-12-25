import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound optimistic constant-int call-argument proof across live official JAR call sites,
 * including virtual dispatch families and parameter-forwarding overrides.
 */
final class UnreachableIntArgProofs {
    private UnreachableIntArgProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> baseCfgs, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<String, Map<Integer, UnreachableCfg.GuardReason>> baseGuards,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out,
            Map<String, Integer> constParamsOut) {
        Map<String, ParamInfo> targets = collectTargets(classes, reachable, ldcClasses, unboundedReflection);
        if (targets.isEmpty()) return;
        Map<String, List<ParamInfo>> byMethod = groupByMethod(targets);
        Map<String, List<Site>> sites = collectCallSites(classes, reachable, instantiated, targets);
        Map<String, Integer> cand = seedCandidates(classes, targets, sites, byMethod);
        if (cand.isEmpty()) return;

        while (!cand.isEmpty()) {
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> delta = deltaGuards(
                    classes, targets, cand);
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> merged = new HashMap<>();
            if (!delta.isEmpty()) {
                UnreachableMathProofs.mergeGuards(merged, baseGuards);
                UnreachableMathProofs.mergeGuards(merged, delta);
            }
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> guards = delta.isEmpty() ? baseGuards : merged;
            Map<String, UnreachableCfg.CfgResult> cfgCache = new HashMap<>();
            Set<String> refuted = new HashSet<>(), rooted = new HashSet<>();
            Map<String, Set<String>> fwdDeps = new HashMap<>();
            for (Map.Entry<String, Integer> e : cand.entrySet()) {
                String key = e.getKey();
                int want = e.getValue(), liveSites = 0;
                ParamInfo pi = targets.get(key);
                boolean ok = true;
                for (Site s : sites.getOrDefault(key, List.of())) {
                    UnreachableCfg.CfgResult cfg = !delta.containsKey(s.callerKey())
                            ? baseCfgs.get(s.callerKey())
                            : cfgCache.computeIfAbsent(s.callerKey(), ck -> UnreachableCfg.analyzeMethod(
                                    ck, UnreachableFreshInstanceProofs.methodOf(ck, classes),
                                    classes, constFields, deadTypes, guards));
                    if (cfg == null || !cfg.live().get(s.callIdx())) continue;
                    liveSites++;
                    ArgVal av = extractArg(UnreachableFreshInstanceProofs.methodOf(s.callerKey(), classes),
                            s.callIdx(), pi.tailLen());
                    if (av == null) { ok = false; break; }
                    if (av.isConst()) {
                        if (av.val() != want) { ok = false; break; }
                        rooted.add(key);
                    } else {
                        String ck = findParamKeyBySlot(s.callerKey(), av.val(), s.callIdx(), byMethod);
                        if (ck == null || !Integer.valueOf(want).equals(cand.get(ck))) { ok = false; break; }
                        fwdDeps.computeIfAbsent(ck, x -> new HashSet<>()).add(key);
                    }
                }
                if (!ok || liveSites == 0) refuted.add(key);
            }
            Set<String> grounded = new HashSet<>(rooted);
            grounded.removeAll(refuted);
            Deque<String> q = new ArrayDeque<>(grounded);
            while (!q.isEmpty()) {
                for (String nxt : fwdDeps.getOrDefault(q.poll(), Set.of())) {
                    if (!refuted.contains(nxt) && grounded.add(nxt)) q.add(nxt);
                }
            }
            for (String k : cand.keySet()) if (!grounded.contains(k)) refuted.add(k);
            if (refuted.isEmpty()) break;
            cand.keySet().removeAll(refuted);
        }

        for (Map.Entry<String, Integer> e : cand.entrySet()) {
            ParamInfo pi = targets.get(e.getKey());
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(pi.mkey(), classes);
            if (m != null && pi.safeLim() == m.insns().size()) {
                constParamsOut.put(pi.mkey() + "@" + pi.slot(), e.getValue());
            }
            Map<Integer, UnreachableCfg.GuardReason> mg = methodGuards(pi, m, e.getValue());
            if (!mg.isEmpty()) out.computeIfAbsent(pi.mkey(), x -> new LinkedHashMap<>()).putAll(mg);
        }
    }

    private static Map<String, ParamInfo> collectTargets(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> ldcClasses, boolean unboundedReflection) {
        Map<String, ParamInfo> out = new HashMap<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || "<clinit>".equals(m.name())
                    || (m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE)) != 0
                    || UnreachableBounds.hasWide(m.insns())) continue;
            boolean isInit = "<init>".equals(m.name());
            if (isInit && (unboundedReflection || ldcClasses.contains(owner)
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes))) continue;
            if (!isInit && UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) continue;
            boolean small = m.desc().startsWith("(I)") || m.desc().startsWith("(II)")
                    || m.desc().startsWith("(Z)");
            boolean isStatic = (m.access() & UnreachableClassFile.ACC_STATIC) != 0;
            for (UnreachableWorldBounds.ParamSlot ps : UnreachableWorldBounds.intOrBoolParams(m)) {
                int lim = safeParamPrefixLimit(m, ps.slot());
                if (lim > 1 && (small || isInit || hasCmpInPrefix(m, ps.slot(), lim))) {
                    out.put(mkey + ":" + ps.argIdx(), new ParamInfo(
                            mkey, owner, m.sig(), ps.tailLen(), ps.argIdx(), ps.slot(), lim, isStatic));
                }
            }
        }
        return out;
    }

    private static boolean hasCmpInPrefix(UnreachableClassFile.Mth m, int slot, int lim) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 1; i < lim; i++) {
            int op = insns.get(i).op();
            if (op >= 153 && op <= 164
                    && UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets) != null) return true;
        }
        return false;
    }

    private static int safeParamPrefixLimit(UnreachableClassFile.Mth m, int slot) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size(), lim = n;
        for (int i = 0; i < n; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if ((st != null && st == slot) || (ins.op() == 132 && ins.intVal() == slot)
                    || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) {
                lim = Math.min(lim, i);
            }
        }
        if (lim == n) return n;
        if (!m.handlers().isEmpty()) return 0;
        Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
        for (int i = 0; i < n; i++) {
            int[] bt = insns.get(i).branchTargets();
            if (bt == null) continue;
            for (int tpc : bt) {
                Integer ti = pcToIdx.get(tpc);
                if (ti != null && ti <= i) lim = Math.min(lim, ti);
            }
        }
        return lim;
    }

    private static Map<String, List<ParamInfo>> groupByMethod(Map<String, ParamInfo> targets) {
        Map<String, List<ParamInfo>> out = new HashMap<>();
        for (ParamInfo pi : targets.values()) out.computeIfAbsent(pi.mkey(), x -> new ArrayList<>()).add(pi);
        return out;
    }

    private static Map<String, List<Site>> collectCallSites(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, ParamInfo> targets) {
        Map<String, List<ParamInfo>> bySig = new HashMap<>();
        for (ParamInfo pi : targets.values()) {
            bySig.computeIfAbsent(pi.sig(), x -> new ArrayList<>()).add(pi);
        }
        Map<String, List<Site>> sites = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (cm == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185) continue;
                List<ParamInfo> list = bySig.get(ins.name() + ins.desc());
                if (list == null) continue;
                for (ParamInfo pi : list) {
                    if (canDispatchTo(ins, pi, instantiated, classes)) {
                        sites.computeIfAbsent(pi.key(), x -> new ArrayList<>()).add(new Site(ck, i));
                    }
                }
            }
        }
        return sites;
    }

    private static boolean canDispatchTo(UnreachableClassFile.Insn ins, ParamInfo pi,
            Set<String> instantiated, Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        if (pi.isStatic()) {
            if (op != 184) return false;
            return pi.mkey().equals(UnreachableHierarchy.resolveMethod(ins.owner(), pi.sig(), classes));
        }
        if (op == 183) return pi.mkey().equals(UnreachableHierarchy.resolveMethod(ins.owner(), pi.sig(), classes));
        if (op != 182 && op != 185) return false;
        for (String ic : instantiated) {
            if (UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)
                    && pi.mkey().equals(UnreachableHierarchy.resolveMethod(ic, pi.sig(), classes))) return true;
        }
        return false;
    }

    private static Map<String, Integer> seedCandidates(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, ParamInfo> targets, Map<String, List<Site>> sites,
            Map<String, List<ParamInfo>> byMethod) {
        Map<String, Integer> cand = new HashMap<>();
        for (ParamInfo pi : targets.values()) {
            Integer fallback = null;
            for (Site s : sites.getOrDefault(pi.key(), List.of())) {
                ArgVal av = extractArg(UnreachableFreshInstanceProofs.methodOf(s.callerKey(), classes),
                        s.callIdx(), pi.tailLen());
                if (av != null && av.isConst()) {
                    if (!s.callerKey().endsWith("#" + pi.sig())) { cand.put(pi.key(), av.val()); break; }
                    if (fallback == null) fallback = av.val();
                }
            }
            if (!cand.containsKey(pi.key()) && fallback != null) cand.put(pi.key(), fallback);
        }
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ParamInfo pi : targets.values()) {
                if (cand.containsKey(pi.key())) continue;
                for (Site s : sites.getOrDefault(pi.key(), List.of())) {
                    ArgVal av = extractArg(UnreachableFreshInstanceProofs.methodOf(s.callerKey(), classes),
                            s.callIdx(), pi.tailLen());
                    if (av != null && !av.isConst()) {
                        String ck = findParamKeyBySlot(s.callerKey(), av.val(), s.callIdx(), byMethod);
                        if (ck != null && cand.containsKey(ck)) {
                            cand.put(pi.key(), cand.get(ck));
                            changed = true;
                            break;
                        }
                    }
                }
            }
        }
        return cand;
    }

    private static Map<String, Map<Integer, UnreachableCfg.GuardReason>> deltaGuards(
            Map<String, UnreachableClassFile.Cls> classes, Map<String, ParamInfo> targets,
            Map<String, Integer> cand) {
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> out = new HashMap<>();
        for (Map.Entry<String, Integer> e : cand.entrySet()) {
            ParamInfo pi = targets.get(e.getKey());
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(pi.mkey(), classes);
            Map<Integer, UnreachableCfg.GuardReason> mg = methodGuards(pi, m, e.getValue());
            if (!mg.isEmpty()) out.computeIfAbsent(pi.mkey(), x -> new LinkedHashMap<>()).putAll(mg);
        }
        return out;
    }

    private static Map<Integer, UnreachableCfg.GuardReason> methodGuards(
            ParamInfo pi, UnreachableClassFile.Mth m, int val) {
        Map<Integer, UnreachableCfg.GuardReason> mg = new LinkedHashMap<>();
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 1; i < pi.safeLim(); i++) {
            int op = insns.get(i).op();
            if (op < 153 || op > 164) continue;
            Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, pi.slot(), targets);
            if (rhs != null) {
                boolean taken = UnreachableFieldRangeProofs.evalCmp(op, val, rhs);
                mg.put(i, new UnreachableCfg.GuardReason(
                        "call-arg", pi.mkey() + ":arg" + pi.argIdx() + "=" + val, taken));
            }
        }
        return mg;
    }

    private static ArgVal extractArg(UnreachableClassFile.Mth cm, int callIdx, int tailLen) {
        if (cm == null || callIdx < tailLen) return null;
        List<UnreachableClassFile.Insn> insns = cm.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
        int start = callIdx - tailLen;
        if (UnreachableBounds.anyTarget(insns, targets, start + 1, callIdx)) return null;
        for (int k = start + 1; k < callIdx; k++) {
            int op = insns.get(k).op();
            if (op < 1 || op > 45) return null;
        }
        UnreachableClassFile.Insn arg = insns.get(start);
        Integer cv = UnreachableHierarchy.intConstOf(arg);
        if (cv != null) return new ArgVal(true, cv);
        Integer ls = UnreachableHierarchy.intLoadSlot(arg);
        return ls != null ? new ArgVal(false, ls) : null;
    }

    private static String findParamKeyBySlot(String callerKey, int slot, int callIdx,
            Map<String, List<ParamInfo>> byMethod) {
        for (ParamInfo pi : byMethod.getOrDefault(callerKey, List.of())) {
            if (pi.slot() == slot && callIdx < pi.safeLim()) return pi.key();
        }
        return null;
    }

    private record ParamInfo(String mkey, String owner, String sig, int tailLen, int argIdx, int slot,
            int safeLim, boolean isStatic) {
        String key() { return mkey + ":" + argIdx; }
    }

    private record Site(String callerKey, int callIdx) { }
    private record ArgVal(boolean isConst, int val) { }
}
