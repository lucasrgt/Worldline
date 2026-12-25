import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Constant array-length, clamped-slot, and call-arg helpers for {@link UnreachableIntFieldRange}. */
final class UnreachableIntFieldOps {
    private UnreachableIntFieldOps() { }

    static Map<String, Integer> findConstArrayFieldLengths(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> lens = new HashMap<>();
        Set<String> varied = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 179 && ins.op() != 181) || !ins.desc().startsWith("[")) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null || varied.contains(fk)) continue;
                Integer n = i >= 2 && !UnreachableBounds.anyTarget(insns, targets, i - 1, i)
                        && (insns.get(i - 1).op() == 188 || insns.get(i - 1).op() == 189)
                        ? UnreachableHierarchy.intConstOf(insns.get(i - 2)) : null;
                if (n == null || n < 0) { varied.add(fk); continue; }
                Integer prev = lens.putIfAbsent(fk, n);
                if (prev != null && !prev.equals(n)) varied.add(fk);
            }
        }
        lens.keySet().removeAll(varied);
        return lens;
    }

    static Map<Integer, int[]> collectClampedSlots(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> arrLens) {
        Map<Integer, int[]> out = new HashMap<>();
        for (int i = 0; i + 10 < insns.size(); i++) {
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (slot == null || insns.get(i + 1).op() != 156) continue;
            Integer afterLo = pcToIdx.get(insns.get(i + 1).branchTargets()[0]);
            if (afterLo == null || afterLo != i + 4
                    || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 3)) continue;
            Integer lo = UnreachableHierarchy.intConstOf(insns.get(i + 2));
            if (lo == null || lo < 0 || !slot.equals(UnreachableHierarchy.intStoreSlot(insns.get(i + 3)))) {
                continue;
            }
            int p = afterLo;
            if (p + 5 >= insns.size() || !slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(p)))) continue;
            int[] hiMatch = matchUpperClamp(insns, p + 1, slot, lo, targets, pcToIdx, classes, arrLens);
            if (hiMatch != null && !writesSlotAfter(insns, slot, hiMatch[1])) {
                out.put(slot, new int[] { lo, hiMatch[0], hiMatch[1] });
            }
        }
        return out;
    }

    private static int[] matchUpperClamp(List<UnreachableClassFile.Insn> insns, int idx, int slot, int lo,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> arrLens) {
        Integer hi = UnreachableHierarchy.intConstOf(insns.get(idx));
        if (hi != null && hi > lo && idx + 4 < insns.size() && insns.get(idx + 1).op() == 161) {
            Integer afterHi = pcToIdx.get(insns.get(idx + 1).branchTargets()[0]);
            Integer hs = UnreachableHierarchy.intConstOf(insns.get(idx + 2));
            if (afterHi != null && afterHi == idx + 4 && hs != null && hs >= lo && hs < hi
                    && Integer.valueOf(slot).equals(UnreachableHierarchy.intStoreSlot(insns.get(idx + 3)))
                    && !UnreachableBounds.anyTarget(insns, targets, idx, idx + 3)) {
                return new int[] { hi - 1, afterHi };
            }
        }
        Integer arrLen = matchThisArrayLen(insns, idx, classes, arrLens);
        if (arrLen != null && arrLen > lo && idx + 9 < insns.size() && insns.get(idx + 3).op() == 161) {
            Integer afterHi = pcToIdx.get(insns.get(idx + 3).branchTargets()[0]);
            Integer arrLen2 = matchThisArrayLen(insns, idx + 4, classes, arrLens);
            if (afterHi != null && afterHi == idx + 10 && arrLen.equals(arrLen2)
                    && insns.get(idx + 7).op() == 4 && insns.get(idx + 8).op() == 100
                    && Integer.valueOf(slot).equals(UnreachableHierarchy.intStoreSlot(insns.get(idx + 9)))
                    && !UnreachableBounds.anyTarget(insns, targets, idx, idx + 9)) {
                return new int[] { arrLen - 1, afterHi };
            }
        }
        return null;
    }

    static Integer matchThisArrayLen(List<UnreachableClassFile.Insn> insns, int idx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> arrLens) {
        if (idx + 2 >= insns.size() || insns.get(idx).op() != 42
                || insns.get(idx + 1).op() != 180 || insns.get(idx + 2).op() != 190) return null;
        String fk = UnreachableHierarchy.resolveField(
                insns.get(idx + 1).owner(), insns.get(idx + 1).name(), insns.get(idx + 1).desc(), classes);
        return fk == null ? null : arrLens.get(fk);
    }

    static void emitCallArgGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, Integer> arrLens, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, List<String>> dispatch = new HashMap<>();
        Map<String, int[]> argRanges = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String mk : reachable) {
            String o = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || UnreachableAnalyzer.isThirdParty(o)
                    || ("<init>".equals(m.name()) && ldcClasses.contains(o))
                    || UnreachableHierarchy.isExternalOverride(o, m.name(), m.desc(), classes)) {
                markIntParams(mk, classes, unknown);
            }
        }
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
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
                    int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, a, pds.size(), targets);
                    int[] r = pos >= 0 ? argExprRange(insns.get(pos), classes, fields) : null;
                    for (String tk : ts) {
                        String key = tk + "#" + a;
                        if (r == null) unknown.add(key);
                        else mergeRange(argRanges, key, r[0], r[1]);
                    }
                }
            }
        }
        for (Map.Entry<String, int[]> e : argRanges.entrySet()) {
            String key = e.getKey();
            if (unknown.contains(key)) continue;
            int h = key.lastIndexOf('#');
            String mk = key.substring(0, h);
            int argIdx = Integer.parseInt(key.substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            int[] r = e.getValue();
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if (op < 153 || op > 164) continue;
                if (writesIntSlotLiveBefore(insns, cfg, slot, i)) continue;
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (rhs == null && op >= 159 && i >= 4
                        && !UnreachableBounds.anyTarget(insns, targets, i - 3, i)
                        && Integer.valueOf(slot).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 4)))) {
                    rhs = matchThisArrayLen(insns, i - 3, classes, arrLens);
                }
                if (rhs == null) continue;
                Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(op, r[0], r[1], rhs);
                if (fixed != null) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("call-arg-range",
                                    "arg" + argIdx + "in[" + r[0] + "," + r[1] + "]", fixed));
                }
            }
        }
    }

    private static int[] argExprRange(UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> fields) {
        Integer cv = UnreachableHierarchy.intConstOf(ins);
        if (cv != null) return new int[] { cv, cv };
        if (ins.op() == 178 || ins.op() == 180) {
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            return fk == null ? null : fields.get(fk);
        }
        return null;
    }

    private static boolean writesIntSlotLiveBefore(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, int slot, int idx) {
        int pc = insns.get(idx).pc();
        for (int j = 0; j < insns.size(); j++) {
            if (!cfg.live().get(j)) continue;
            UnreachableClassFile.Insn ins = insns.get(j);
            int[] bt = ins.branchTargets();
            if (j >= idx && bt != null) {
                for (int t : bt) if (t <= pc) return true;
            }
            if (j < idx) {
                Integer st = UnreachableHierarchy.intStoreSlot(ins);
                if ((st != null && st == slot) || (ins.op() == 132 && ins.intVal() == slot)
                        || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) return true;
            }
        }
        return false;
    }

    private static boolean writesSlotAfter(List<UnreachableClassFile.Insn> insns, int slot, int from) {
        for (int j = from; j < insns.size(); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if ((st != null && st == slot) || (ins.op() == 132 && ins.intVal() == slot)
                    || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) return true;
        }
        return false;
    }

    static void mergeRange(Map<String, int[]> map, String key, int lo, int hi) {
        int[] cur = map.get(key);
        if (cur == null) map.put(key, new int[] { lo, hi });
        else { cur[0] = Math.min(cur[0], lo); cur[1] = Math.max(cur[1], hi); }
    }

    static void markIntParams(String mk, Map<String, UnreachableClassFile.Cls> classes, Set<String> out) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) if ("I".equals(pds.get(p))) out.add(mk + "#" + p);
    }
}
