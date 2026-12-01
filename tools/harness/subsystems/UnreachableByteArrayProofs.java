import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR fresh {@code byte[]} written-value-set proof: traces fresh {@code newarray byte}
 * allocations across non-escaping call chains, collects the exact finite set of written bytes
 * flow-insensitively across the root's transitive call graph, and proves comparisons against
 * absent byte constants unreachable.
 */
final class UnreachableByteArrayProofs {
    private UnreachableByteArrayProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> staticIds = UnreachableStaticIds.resolveStaticFieldIds(classes);
        if (staticIds.isEmpty()) return;
        Map<String, Set<Integer>> byteFieldVals =
                UnreachableStaticIds.resolveByteFieldValues(classes, reachable, cfgs, staticIds);
        Map<String, String> exactFieldTypes =
                UnreachableStaticIds.findExactFieldTypes(classes, reachable, cfgs);
        Set<String> candidates = findByteArrayCmpMethods(classes, reachable, staticIds);
        if (candidates.isEmpty()) return;

        Map<String, Set<Integer>> targetWritten = new HashMap<>();
        Set<String> tracedCallers = new HashSet<>(), poisoned = new HashSet<>();
        for (String ck : reachable) {
            String co = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            traceFreshByteArrays(ck, co, cm, cfg, classes, cfgs, staticIds, byteFieldVals,
                    exactFieldTypes, targetWritten, tracedCallers, poisoned);
        }
        for (String cand : candidates) {
            if (poisoned.contains(cand) || !targetWritten.containsKey(cand)) continue;
            if (!allCallersInsideTracedChains(cand, tracedCallers, classes, reachable, cfgs)) continue;
            markAbsentByteComparisons(cand, targetWritten.get(cand), classes, staticIds, out);
        }
    }

    private static Set<String> findByteArrayCmpMethods(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, Integer> staticIds) {
        Set<String> out = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (m == null || !m.desc().contains("[B")) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 2; i + 2 < insns.size(); i++) {
                if (insns.get(i).op() == 51
                        && (UnreachableStaticIds.resolveStaticIdLoad(insns, i + 1, classes, staticIds) != null
                                || UnreachableHierarchy.intStoreSlot(insns.get(i + 1)) != null)) {
                    out.add(ck);
                    break;
                }
            }
        }
        return out;
    }

    private static void traceFreshByteArrays(String rootKey, String owner,
            UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> staticIds, Map<String, Set<Integer>> byteFieldVals,
            Map<String, String> exactFieldTypes, Map<String, Set<Integer>> targetWritten,
            Set<String> tracedCallers, Set<String> poisoned) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i + 2 < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 188 || insns.get(i).intVal() != 8) continue;
            Integer arrSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i + 1));
            if (arrSlot == null) continue;
            Set<Integer> rootWrites = new HashSet<>();
            rootWrites.add(0);
            boolean straightLine = !UnreachableStaticIds.hasBackEdge(insns, i + 2);
            Set<String> reachedAll = new HashSet<>();
            boolean ok = true;
            for (int j = i + 2; j < insns.size() && ok; j++) {
                UnreachableClassFile.Insn ins = insns.get(j);
                if (arrSlot.equals(UnreachableFreshInstanceProofs.astoreSlot(ins))) break;
                if ((ins.op() == 176 || ins.op() == 83 || ins.op() == 181 || ins.op() == 179)
                        && j > 0 && arrSlot.equals(
                                UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 1)))) {
                    ok = false;
                    break;
                }
                if ((ins.op() != 182 && ins.op() != 183) || !ins.desc().contains("[B")
                        || !UnreachableStaticIds.passesSlotInCall(insns, j, arrSlot)) continue;
                if ("<init>".equals(ins.name())) {
                    if (!ctorOnlyStoresByteArray(ins.owner(), ins.desc(), classes)) ok = false;
                    continue;
                }
                String recvCls = resolveReceiver(owner, insns, j, ins, exactFieldTypes, classes);
                String callee = recvCls != null
                        ? UnreachableHierarchy.resolveMethod(recvCls, ins.name() + ins.desc(), classes)
                        : null;
                Set<String> stepReached = new HashSet<>();
                Set<Integer> stepWrites = new HashSet<>();
                if (callee == null || !collectTransitiveWrites(recvCls, callee, classes, cfgs,
                        staticIds, byteFieldVals, new HashSet<>(), stepReached, stepWrites)) {
                    ok = false;
                    if (!straightLine) poisoned.addAll(reachedAll);
                    poisoned.addAll(stepReached);
                    break;
                }
                rootWrites.addAll(stepWrites);
                reachedAll.addAll(stepReached);
                if (straightLine) {
                    tracedCallers.add(rootKey);
                    tracedCallers.addAll(stepReached);
                    for (String r : stepReached) {
                        targetWritten.computeIfAbsent(r, k -> new HashSet<>()).addAll(rootWrites);
                    }
                }
            }
            if (!straightLine) {
                if (ok && !reachedAll.isEmpty()) {
                    tracedCallers.add(rootKey);
                    tracedCallers.addAll(reachedAll);
                    for (String r : reachedAll) {
                        targetWritten.computeIfAbsent(r, k -> new HashSet<>()).addAll(rootWrites);
                    }
                } else {
                    poisoned.addAll(reachedAll);
                }
            }
        }
    }

    private static boolean collectTransitiveWrites(String recvCls, String mkey,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> staticIds, Map<String, Set<Integer>> byteFieldVals,
            Set<String> visiting, Set<String> reached, Set<Integer> writesOut) {
        if (!visiting.add(recvCls + "->" + mkey)) return true;
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
        if (m == null || cfg == null) return false;
        int arrSlot = UnreachableStaticIds.byteArrayParamSlot(m);
        if (arrSlot < 0) return false;
        reached.add(mkey);
        List<UnreachableClassFile.Insn> insns = m.insns();
        Map<Integer, Set<Integer>> locals = inferLocalIntSets(insns, classes, staticIds, byteFieldVals);
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 84) {
                Set<Integer> wv = inferValSet(insns, i, classes, staticIds, byteFieldVals, locals, Set.of());
                if (wv == null) return false;
                writesOut.addAll(wv);
            } else if ((ins.op() == 182 || ins.op() == 183) && ins.desc().contains("[B")) {
                if (!UnreachableStaticIds.passesSlotInCall(insns, i, arrSlot)) return false;
                String next = UnreachableHierarchy.resolveMethod(recvCls, ins.name() + ins.desc(), classes);
                if (next == null || !collectTransitiveWrites(recvCls, next, classes, cfgs,
                        staticIds, byteFieldVals, visiting, reached, writesOut)) return false;
            }
        }
        return true;
    }

    private static Map<Integer, Set<Integer>> inferLocalIntSets(List<UnreachableClassFile.Insn> insns,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds,
            Map<String, Set<Integer>> byteFieldVals) {
        Map<Integer, Set<Integer>> map = new HashMap<>();
        Set<Integer> bad = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st == null) continue;
            Set<Integer> vals = inferValSet(insns, i, classes, staticIds, byteFieldVals, map, bad);
            if (vals == null) bad.add(st);
            else map.computeIfAbsent(st, k -> new HashSet<>()).addAll(vals);
        }
        map.keySet().removeAll(bad);
        return map;
    }

    private static Set<Integer> inferValSet(List<UnreachableClassFile.Insn> insns, int idx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds,
            Map<String, Set<Integer>> byteFieldVals, Map<Integer, Set<Integer>> locals, Set<Integer> bad) {
        int p = idx - 1;
        if (p >= 0 && insns.get(p).op() == 145) p--;
        if (p < 0) return null;
        Integer cv = UnreachableHierarchy.intConstOf(insns.get(p));
        if (cv != null) return Set.of((int) (byte) cv.intValue());
        Integer sid = UnreachableStaticIds.resolveStaticIdLoadEndingAt(insns, p, classes, staticIds);
        if (sid != null) return Set.of((int) (byte) sid.intValue());
        if (insns.get(p).op() == 180 && "B".equals(insns.get(p).desc())) {
            String fk = UnreachableHierarchy.resolveField(insns.get(p).owner(), insns.get(p).name(), "B", classes);
            return fk != null ? byteFieldVals.get(fk) : null;
        }
        Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(p));
        return (ld != null && !bad.contains(ld) && locals.containsKey(ld)) ? locals.get(ld) : null;
    }

    private static void markAbsentByteComparisons(String mkey, Set<Integer> written,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticIds,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        if (m == null) return;
        int arrSlot = UnreachableStaticIds.byteArrayParamSlot(m);
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Set<Integer> byteLocals = new HashSet<>();
        for (int i = 2; i + 1 < insns.size(); i++) {
            if (insns.get(i).op() == 51 && Integer.valueOf(arrSlot).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2)))) {
                Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
                if (st != null && onlyWrittenByArrBaload(insns, st, arrSlot)) byteLocals.add(st);
            }
        }
        for (int i = 2; i + 3 < insns.size(); i++) {
            boolean isBaload = insns.get(i).op() == 51 && Integer.valueOf(arrSlot).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2)));
            Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (!isBaload && (ld == null || !byteLocals.contains(ld))) continue;
            if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 3)) continue;
            Integer sid = UnreachableStaticIds.resolveStaticIdLoad(insns, i + 1, classes, staticIds);
            int brOp = insns.get(i + 3).op();
            if (sid != null && (brOp == 159 || brOp == 160)
                    && !written.contains((int) (byte) sid.intValue())) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 3,
                        new UnreachableCfg.GuardReason(
                                "byte-array-value-set", "absent=" + sid, brOp == 160));
            }
        }
    }

    private static boolean onlyWrittenByArrBaload(List<UnreachableClassFile.Insn> insns, int slot, int arr) {
        for (int i = 0; i < insns.size(); i++) {
            if (insns.get(i).op() == 132 && insns.get(i).intVal() == slot) return false;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st != null && st == slot && (i < 3 || insns.get(i - 1).op() != 51
                    || !Integer.valueOf(arr).equals(
                            UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 3))))) return false;
        }
        return true;
    }

    private static boolean allCallersInsideTracedChains(String cand, Set<String> traced,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String owner = cand.substring(0, cand.indexOf('#'));
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(cand, classes);
        if (m == null) return false;
        int callers = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if ((ins.op() == 182 || ins.op() == 183) && m.name().equals(ins.name())
                        && m.desc().equals(ins.desc())
                        && (UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                                || UnreachableHierarchy.isSubtype(ins.owner(), owner, classes))) {
                    callers++;
                    if (!traced.contains(ck)) return false;
                }
            }
        }
        return callers > 0;
    }

    private static boolean ctorOnlyStoresByteArray(String owner, String desc,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(owner + "#<init>" + desc, classes);
        if (m == null) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() == 84 || ins.op() == 182 || ins.op() == 184 || ins.op() == 185) return false;
        }
        return true;
    }

    private static String resolveReceiver(String callerOwner, List<UnreachableClassFile.Insn> insns,
            int callIdx, UnreachableClassFile.Insn call, Map<String, String> exactFieldTypes,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (callerOwner.equals(call.owner())) return callerOwner;
        for (int k = callIdx - 1; k >= Math.max(0, callIdx - 16); k--) {
            if (insns.get(k).op() == 180 && ("L" + call.owner() + ";").equals(insns.get(k).desc())) {
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(k).owner(), insns.get(k).name(), insns.get(k).desc(), classes);
                if (fk != null && exactFieldTypes.containsKey(fk)) return exactFieldTypes.get(fk);
            }
        }
        return null;
    }
}
