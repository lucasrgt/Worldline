import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-3 multi-hop constant int-arg propagation (with arity-aware reflection checks)
 * propagated into single-def derived local copies and sums, plus Phase-3 orchestration.
 */
final class UnreachablePhase3Proofs {
    private UnreachablePhase3Proofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            boolean unboundedReflection, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> retRange,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, List<String>> dispatch = new HashMap<>();
        findDerivedConstArgGuards(classes, reachable, instantiated, ldcClasses, reflectedArities,
                cfgs, dispatch, out);
        UnreachablePhase3ClampedArgs.findAll(classes, reachable, instantiated, ldcClasses,
                reflectedArities, cfgs, dispatch, out);
        UnreachablePhase3CallerProofs.findAll(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase3DomMetaProofs.findAll(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase3LoopProofs.findAll(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase3FloatLoopProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, retRange, out);
        UnreachablePhase3OwnerProofs.findAll(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findDerivedConstArgGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Set<Integer> reflectedArities, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> cParams = new HashMap<>();
        Set<String> unknown = seedUnknownIntParams(classes, reachable, ldcClasses, reflectedArities);
        for (int iter = 0; iter < 5; iter++) {
            Map<String, Integer> next = new HashMap<>();
            Set<String> nextUnk = new HashSet<>(unknown);
            Set<String> seen = new HashSet<>();
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
                List<UnreachableClassFile.Insn> insns = cm.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
                Map<Integer, Integer> callerConstSlots = immutableConstParamSlots(ck, cm, cParams);
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    int op = ins.op();
                    if (op < 182 || op > 185) continue;
                    List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                    if (!pds.contains("I")) continue;
                    List<String> ts = UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch);
                    for (int a = 0; a < pds.size(); a++) {
                        if (!"I".equals(pds.get(a))) continue;
                        int pos = UnreachableClosedTypeOps.locateArgOrRecv(
                                insns, i, a, pds.size(), targets);
                        Integer val = pos >= 0 ? constOrParamVal(insns.get(pos), callerConstSlots) : null;
                        for (String tk : ts) {
                            String key = tk + "#" + a;
                            seen.add(key);
                            if (val == null || nextUnk.contains(key)) { nextUnk.add(key); continue; }
                            Integer prev = next.putIfAbsent(key, val);
                            if (prev != null && !prev.equals(val)) nextUnk.add(key);
                        }
                    }
                }
            }
            next.keySet().removeAll(nextUnk);
            next.keySet().retainAll(seen);
            cParams = next; unknown = nextUnk;
        }
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            Map<Integer, Integer> pSlots = immutableConstParamSlots(mk, m, cParams);
            if (!pSlots.isEmpty()) emitDerivedLocalConstGuards(mk, m, cfg, pSlots, out);
        }
    }

    static Set<String> seedUnknownIntParams(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Set<Integer> reflectedArities) {
        Set<String> unknown = new HashSet<>();
        for (String mk : reachable) {
            String o = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || UnreachableAnalyzer.isThirdParty(o)
                    || ("<init>".equals(m.name()) && isCtorReflected(
                            o, m.desc(), ldcClasses, reflectedArities))
                    || (!"<init>".equals(m.name())
                            && UnreachableHierarchy.isExternalOverride(o, m.name(), m.desc(), classes))) {
                UnreachableIntFieldOps.markIntParams(mk, classes, unknown);
            }
        }
        return unknown;
    }

    private static boolean isCtorReflected(String owner, String desc, Set<String> ldcClasses,
            Set<Integer> reflectedArities) {
        if (!ldcClasses.contains(owner)) return false;
        return reflectedArities.contains(UnreachableRefFieldProofs.paramDescs(desc).size());
    }

    private static void emitDerivedLocalConstGuards(String mk, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, Map<Integer, Integer> pSlots,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Map<Integer, Integer> liveWrites = new HashMap<>();
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st != null) liveWrites.merge(st, 1, Integer::sum);
            else if (insns.get(i).op() == 132) liveWrites.merge(insns.get(i).intVal(), 2, Integer::sum);
        }
        Map<Integer, int[]> derived = new HashMap<>();
        for (int i = 1; i < insns.size(); i++) {
            if (!cfg.live().get(i) || targets.contains(insns.get(i).pc())) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st == null || pSlots.containsKey(st)) continue;
            Integer s1 = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
            if (s1 != null && pSlots.containsKey(s1)) {
                derived.putIfAbsent(st, new int[] { pSlots.get(s1), i });
            } else if (i >= 3 && insns.get(i - 1).op() == 96
                    && !UnreachableBounds.anyTarget(insns, targets, i - 2, i)) {
                Integer a = UnreachableHierarchy.intLoadSlot(insns.get(i - 3));
                Integer b = UnreachableHierarchy.intLoadSlot(insns.get(i - 2));
                if (a != null && b != null && pSlots.containsKey(a) && pSlots.containsKey(b)) {
                    long sum = (long) pSlots.get(a) + pSlots.get(b);
                    if (sum >= Integer.MIN_VALUE && sum <= Integer.MAX_VALUE) {
                        derived.putIfAbsent(st, new int[] { (int) sum, i });
                    }
                }
            }
        }
        for (int i = 1; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            int op = insns.get(i).op();
            if (op < 153 || op > 164) continue;
            for (Map.Entry<Integer, int[]> e : derived.entrySet()) {
                int slot = e.getKey(), val = e.getValue()[0], defIdx = e.getValue()[1];
                if (i <= defIdx) continue;
                if (liveWrites.getOrDefault(slot, 0) > 1
                        && !noWriteOrLoopBetween(insns, cfg, slot, defIdx, i)) continue;
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (rhs == null) continue;
                boolean taken = UnreachableFieldRangeProofs.evalCmp(op, val, rhs);
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("derived-call-arg",
                                "local" + slot + "=" + val, taken));
            }
        }
    }

    private static boolean noWriteOrLoopBetween(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, int slot, int defIdx, int useIdx) {
        int defPc = insns.get(defIdx).pc(), usePc = insns.get(useIdx).pc();
        for (int j = defIdx + 1; j < useIdx; j++) {
            if (!cfg.live().get(j)) continue;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(j));
            if ((st != null && st == slot) || (insns.get(j).op() == 132 && insns.get(j).intVal() == slot)) {
                return false;
            }
        }
        for (int j = useIdx; j < insns.size(); j++) {
            if (!cfg.live().get(j)) continue;
            int[] bt = insns.get(j).branchTargets();
            if (bt != null) {
                for (int t : bt) if (t > defPc && t <= usePc) return false;
            }
        }
        return true;
    }

    private static Map<Integer, Integer> immutableConstParamSlots(String mk,
            UnreachableClassFile.Mth m, Map<String, Integer> cParams) {
        Map<Integer, Integer> out = new HashMap<>();
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if ("I".equals(pds.get(p)) && !UnreachableCallRangeProofs.writesIntSlot(m.insns(), slot)) {
                Integer v = cParams.get(mk + "#" + p);
                if (v != null) out.put(slot, v);
            }
            slot += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return out;
    }

    private static Integer constOrParamVal(UnreachableClassFile.Insn ins, Map<Integer, Integer> pSlots) {
        Integer cv = UnreachableHierarchy.intConstOf(ins);
        if (cv != null) return cv;
        Integer ld = UnreachableHierarchy.intLoadSlot(ins);
        return ld == null ? null : pSlots.get(ld);
    }

    static int paramSlotOf(UnreachableClassFile.Mth m, int argIdx) {
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int i = 0; i < argIdx; i++) {
            slot += ("J".equals(pds.get(i)) || "D".equals(pds.get(i))) ? 2 : 1;
        }
        return slot;
    }
}
