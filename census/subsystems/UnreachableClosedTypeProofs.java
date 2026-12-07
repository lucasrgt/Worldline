import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR closed-world narrowed reference-type fixed point: tracks the over-approximating
 * set of instantiated concrete classes flowing into fields, method returns, and parameters, then
 * prunes impossible virtual dispatch targets and resolves always-true / always-false
 * {@code instanceof} guards.
 */
final class UnreachableClosedTypeProofs {
    private UnreachableClosedTypeProofs() { }

    static TypeState analyze(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)
                || UnreachableVirtualGuardProofs.usesReflectiveMethodInvoke(classes, reachable)) {
            return TypeState.EMPTY;
        }
        Map<String, List<String>> dispatch = new HashMap<>();
        Map<String, Set<String>> recvTypes = UnreachableClosedTypeOps.computeReceiverTypes(
                classes, reachable, instantiated);
        Map<String, Set<String>> fT = new HashMap<>(), rT = new HashMap<>(), pT = new HashMap<>();
        Set<String> wF = new HashSet<>(), wR = new HashSet<>(), wP = new HashSet<>();
        UnreachableClosedTypeOps.seedEntries(classes, reachable, ldcClasses, wR, wP);
        for (int iter = 0; iter < 8; iter++) {
            Map<String, Set<String>> nF = new HashMap<>(), nR = new HashMap<>(), nP = new HashMap<>();
            Set<String> nWF = new HashSet<>(wF), nWR = new HashSet<>(wR), nWP = new HashSet<>(wP);
            for (String mk : reachable) {
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(mk);
                if (m == null || cfg == null) continue;
                stepMethod(mk, m, cfg, classes, instantiated, dispatch,
                        recvTypes, fT, rT, pT, wF, wR, wP, nF, nR, nP, nWF, nWR, nWP);
            }
            if (nF.equals(fT) && nR.equals(rT) && nP.equals(pT)
                    && nWF.equals(wF) && nWR.equals(wR) && nWP.equals(wP)) break;
            fT = nF; rT = nR; pT = nP; wF = nWF; wR = nWR; wP = nWP;
        }
        return new TypeState(recvTypes, fT, rT, pT, wF, wR, wP);
    }

    static Set<String> findBlocked(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            TypeState ts, Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (ts == TypeState.EMPTY) return Set.of();
        Map<String, Map<Integer, Set<String>>> constraints = collectConstraints(
                classes, reachable, instantiated, cfgs, ts);
        Map<String, Map<Integer, Set<String>>> corr = UnreachableCorrelatedFieldProofs.findConstraints(
                classes, reachable, instantiated, ldcClasses, reflectedArities, cfgs, ts.recvTypes());
        for (Map.Entry<String, Map<Integer, Set<String>>> e : corr.entrySet()) {
            Map<Integer, Set<String>> dst = constraints.computeIfAbsent(e.getKey(), k -> new HashMap<>());
            for (Map.Entry<Integer, Set<String>> ce : e.getValue().entrySet()) {
                dst.merge(ce.getKey(), ce.getValue(), (a, b) -> {
                    Set<String> inter = new HashSet<>(a); inter.retainAll(b); return inter;
                });
            }
        }
        if (constraints.isEmpty()) return Set.of();
        return UnreachableClosedTypeOps.runConstrainedRta(
                classes, reachable, instantiated, cfgs, constraints);
    }

    static void findGuards(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, TypeState ts, Map<String, UnreachableCfg.CfgResult> cfgs,
            UnreachableNonNullProofs.NonNullResult nn,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (ts == TypeState.EMPTY) return;
        Map<String, List<String>> dispatch = new HashMap<>();
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, String> immParamKeys = UnreachableClosedTypeOps.immutableRefParamKeys(mk, m);
            Map<Integer, Set<String>> locTypes = computeLocalTypes(mk, m, cfg, insns, targets,
                    classes, instantiated, dispatch, ts.recvTypes(), ts.fieldTypes(), ts.retTypes(),
                    ts.paramTypes(), ts.wideFields(), ts.wideRets(), ts.wideParams(), immParamKeys);
            for (int i = 1; i + 1 < insns.size(); i++) {
                UnreachableClassFile.Insn io = insns.get(i), br = insns.get(i + 1);
                if (!cfg.live().get(i) || io.op() != 193 || (br.op() != 153 && br.op() != 154)
                        || targets.contains(io.pc()) || targets.contains(br.pc())) continue;
                UnreachableClassFile.Insn src = insns.get(i - 1);
                Set<String> types = null;
                boolean knownNonNull = false;
                Integer ld = UnreachableFreshInstanceProofs.aloadSlot(src);
                if (ld != null) {
                    String pk = immParamKeys.get(ld);
                    if (pk != null) {
                        if (!ts.wideParams().contains(pk)) types = ts.paramTypes().get(pk);
                        knownNonNull = nn.nonNullParams().contains(pk)
                                || UnreachableClosedTypeOps.checkedNonNullBefore(insns, targets, i - 1, ld);
                    } else if (locTypes.containsKey(ld)) {
                        types = locTypes.get(ld);
                        knownNonNull = UnreachableClosedTypeOps.checkedNonNullBefore(insns, targets, i - 1, ld)
                                || UnreachableClosedTypeOps.localFromGuardedGetter(
                                        insns, targets, i - 1, ld, classes);
                    }
                } else if (src.op() == 178 || src.op() == 180) {
                    String fk = UnreachableHierarchy.resolveField(
                            src.owner(), src.name(), src.desc(), classes);
                    if (fk != null && !ts.wideFields().contains(fk)) {
                        types = ts.fieldTypes().get(fk);
                        knownNonNull = nn.nonNullFields().contains(fk)
                                || UnreachableClosedTypeOps.fieldCheckedNonNullBefore(
                                        insns, targets, i - 1, fk, classes);
                    }
                } else if (src.op() == 182 && i >= 2 && insns.get(i - 2).op() == 42
                        && UnreachableRefFieldProofs.paramDescs(src.desc()).isEmpty()) {
                    types = evalExpr(mk, m, insns, i - 1, targets, classes, instantiated, dispatch,
                            ts.recvTypes(), ts.fieldTypes(), ts.retTypes(), ts.paramTypes(),
                            ts.wideFields(), ts.wideRets(), ts.wideParams(), immParamKeys, Map.of());
                    knownNonNull = UnreachableClosedTypeOps.callCheckedNonNullBefore(insns, targets, i - 1, src);
                }
                if (types == null) continue;
                String targetCls = io.owner();
                boolean anySub = false, allSub = !types.isEmpty();
                for (String ty : types) {
                    if (UnreachableHierarchy.isSubtype(ty, targetCls, classes)) anySub = true;
                    else allSub = false;
                }
                if (!anySub) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 1,
                            new UnreachableCfg.GuardReason("instanceof", targetCls, br.op() == 153));
                } else if (allSub && knownNonNull) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 1,
                            new UnreachableCfg.GuardReason("always-instanceof", targetCls, br.op() == 154));
                }
            }
        }
    }

    private static void stepMethod(String mk, UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatch, Map<String, Set<String>> recvTypes,
            Map<String, Set<String>> fT, Map<String, Set<String>> rT, Map<String, Set<String>> pT,
            Set<String> wF, Set<String> wR, Set<String> wP, Map<String, Set<String>> nF,
            Map<String, Set<String>> nR, Map<String, Set<String>> nP,
            Set<String> nWF, Set<String> nWR, Set<String> nWP) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Map<Integer, String> immParams = UnreachableClosedTypeOps.immutableRefParamKeys(mk, m);
        Map<Integer, Set<String>> locTypes = computeLocalTypes(mk, m, cfg, insns, targets,
                classes, instantiated, dispatch, recvTypes, fT, rT, pT, wF, wR, wP, immParams);
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 176) {
                Set<String> vt = i > 0 && !targets.contains(ins.pc())
                        ? evalExpr(mk, m, insns, i - 1, targets, classes, instantiated, dispatch,
                                recvTypes, fT, rT, pT, wF, wR, wP, immParams, locTypes) : null;
                if (vt == null) nWR.add(mk); else mergeAll(nR, mk, vt);
            } else if ((op == 179 || op == 181) && ins.desc().startsWith("L")) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null || nWF.contains(fk)) continue;
                Set<String> vt = i > 0 && !targets.contains(ins.pc())
                        ? evalExpr(mk, m, insns, i - 1, targets, classes, instantiated, dispatch,
                                recvTypes, fT, rT, pT, wF, wR, wP, immParams, locTypes) : null;
                if (vt == null) nWF.add(fk); else mergeAll(nF, fk, vt);
            } else if (op >= 182 && op <= 185) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                for (int a = 0; a < pds.size(); a++) {
                    if (!pds.get(a).startsWith("L")) continue;
                    int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, a, pds.size(), targets);
                    Set<String> vt = pos >= 0 ? evalExpr(mk, m, insns, pos, targets, classes, instantiated,
                            dispatch, recvTypes, fT, rT, pT, wF, wR, wP, immParams, locTypes) : null;
                    for (String tk : ts) {
                        String pk = tk + "#" + a;
                        if (vt == null) nWP.add(pk); else mergeAll(nP, pk, vt);
                    }
                }
            }
        }
    }

    private static Map<Integer, Set<String>> computeLocalTypes(String mk, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatch, Map<String, Set<String>> recvTypes,
            Map<String, Set<String>> fT, Map<String, Set<String>> rT, Map<String, Set<String>> pT,
            Set<String> wF, Set<String> wR, Set<String> wP, Map<Integer, String> immParams) {
        Map<Integer, Set<String>> loc = new HashMap<>();
        Set<Integer> wide = new HashSet<>();
        int pSlot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (pd.startsWith("L")) {
                String pk = mk + "#" + p;
                if (wP.contains(pk)) wide.add(pSlot);
                else loc.put(pSlot, new HashSet<>(pT.getOrDefault(pk, Set.of())));
            }
            pSlot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            Integer st = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i));
            if (st == null || wide.contains(st)) continue;
            Set<String> vt = i > 0 && !targets.contains(insns.get(i).pc())
                    ? evalExpr(mk, m, insns, i - 1, targets, classes, instantiated, dispatch,
                            recvTypes, fT, rT, pT, wF, wR, wP, immParams, Map.of()) : null;
            if (vt == null) { wide.add(st); loc.remove(st); }
            else loc.computeIfAbsent(st, k -> new HashSet<>()).addAll(vt);
        }
        return loc;
    }

    private static Set<String> evalExpr(String mk, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int pos, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatch, Map<String, Set<String>> recvTypes,
            Map<String, Set<String>> fT, Map<String, Set<String>> rT, Map<String, Set<String>> pT,
            Set<String> wF, Set<String> wR, Set<String> wP, Map<Integer, String> immParams,
            Map<Integer, Set<String>> locTypes) {
        UnreachableClassFile.Insn ins = insns.get(pos);
        int op = ins.op();
        if (op == 1) return Set.of();
        if (op == 42 && (m.access() & UnreachableClassFile.ACC_STATIC) == 0) return recvTypes.get(mk);
        Integer ld = UnreachableFreshInstanceProofs.aloadSlot(ins);
        if (ld != null) {
            String pk = immParams.get(ld);
            if (pk != null) {
                if (!wP.contains(pk)) return pT.getOrDefault(pk, Set.of());
                String pd = UnreachableClosedTypeOps.paramDescOf(m, pk);
                return pd == null ? null : UnreachableClosedTypeOps.liveSubtypes(pd, instantiated, classes);
            }
            return locTypes.get(ld);
        }
        if ((op == 178 || op == 180) && ins.desc().startsWith("L")) {
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            if (fk != null && !wF.contains(fk)) return fT.getOrDefault(fk, Set.of());
            String fc = ins.desc().substring(1, ins.desc().length() - 1);
            return UnreachableClosedTypeOps.liveSubtypes(fc, instantiated, classes);
        }
        if (op == 183 && "<init>".equals(ins.name())) {
            return instantiated.contains(ins.owner()) ? Set.of(ins.owner()) : Set.of();
        }
        if (op >= 182 && op <= 185) {
            String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
            if (!ret.startsWith("L")) return null;
            String retCls = ret.substring(1, ret.length() - 1);
            List<String> ts = UnreachableNonNullProofs.resolveTargets(ins, op, classes, instantiated, dispatch);
            if (ts.isEmpty()) return UnreachableClosedTypeOps.liveSubtypes(retCls, instantiated, classes);
            Set<String> res = new HashSet<>();
            for (String tk : ts) {
                if (wR.contains(tk)) return UnreachableClosedTypeOps.liveSubtypes(retCls, instantiated, classes);
                res.addAll(rT.getOrDefault(tk, Set.of()));
            }
            return res;
        }
        if (op == 192 && pos > 0 && !targets.contains(ins.pc())) {
            Set<String> inner = evalExpr(mk, m, insns, pos - 1, targets, classes, instantiated, dispatch,
                    recvTypes, fT, rT, pT, wF, wR, wP, immParams, locTypes);
            if (inner == null) return UnreachableClosedTypeOps.liveSubtypes(ins.owner(), instantiated, classes);
            Set<String> sub = new HashSet<>();
            for (String ty : inner) if (UnreachableHierarchy.isSubtype(ty, ins.owner(), classes)) sub.add(ty);
            return sub;
        }
        return null;
    }

    private static Map<String, Map<Integer, Set<String>>> collectConstraints(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs, TypeState ts) {
        Map<String, Map<Integer, Set<String>>> out = new HashMap<>();
        Map<String, List<String>> dispatch = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, String> immParams = UnreachableClosedTypeOps.immutableRefParamKeys(mk, m);
            Map<Integer, Set<String>> locTypes = computeLocalTypes(mk, m, cfg, insns, targets,
                    classes, instantiated, dispatch, ts.recvTypes(), ts.fieldTypes(), ts.retTypes(),
                    ts.paramTypes(), ts.wideFields(), ts.wideRets(), ts.wideParams(), immParams);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 182 && ins.op() != 185) continue;
                int argc = UnreachableRefFieldProofs.paramDescs(ins.desc()).size();
                int rPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, -1, argc, targets);
                if (rPos < 0) continue;
                Set<String> rt = evalExpr(mk, m, insns, rPos, targets, classes, instantiated, dispatch,
                        ts.recvTypes(), ts.fieldTypes(), ts.retTypes(), ts.paramTypes(),
                        ts.wideFields(), ts.wideRets(), ts.wideParams(), immParams, locTypes);
                if (rt != null) out.computeIfAbsent(mk, k -> new HashMap<>()).put(i, rt);
            }
        }
        return out;
    }

    private static void mergeAll(Map<String, Set<String>> map, String key, Set<String> vals) {
        map.computeIfAbsent(key, k -> new HashSet<>()).addAll(vals);
    }

    record TypeState(Map<String, Set<String>> recvTypes, Map<String, Set<String>> fieldTypes,
            Map<String, Set<String>> retTypes, Map<String, Set<String>> paramTypes,
            Set<String> wideFields, Set<String> wideRets, Set<String> wideParams) {
        static final TypeState EMPTY = new TypeState(
                Map.of(), Map.of(), Map.of(), Map.of(), Set.of(), Set.of(), Set.of());
    }
}
