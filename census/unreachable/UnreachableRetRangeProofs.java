import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR bounded integer return-interval inference and local return-interval branch /
 * switch guard proofs.
 */
final class UnreachableRetRangeProofs {
    private UnreachableRetRangeProofs() { }

    static Map<String, int[]> findAll(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fieldRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection) return Map.of();
        Map<String, List<String>> dispatchCache = new HashMap<>();
        Map<String, int[]> retRange = computeReturnIntervals(
                classes, reachable, instantiated, cfgs, dispatchCache, fieldRanges);
        if (retRange.isEmpty()) return retRange;
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, int[]> slotRanges = singleWriteRetSlots(
                    m, insns, targets, cfg, classes, instantiated, dispatchCache, retRange);
            for (Map.Entry<Integer, int[]> e : slotRanges.entrySet()) {
                int[] r = e.getValue();
                analyzeSingleWriteSlot(insns, targets, cfg, e.getKey(), r[0], r[1], out, mk);
            }
        }
        return retRange;
    }

    static Map<Integer, int[]> singleWriteRetSlots(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Map<String, int[]> retRange) {
        if (retRange.isEmpty()) return Map.of();
        int ps = UnreachableBounds.paramSlotCount(m);
        Map<Integer, int[]> slotRanges = new LinkedHashMap<>();
        Map<Integer, Integer> slotWrites = new HashMap<>();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null) {
                slotWrites.merge(st, 1, Integer::sum);
                if (i > 0 && st >= ps && !targets.contains(ins.pc()) && cfg.live().get(i)) {
                    int[] r = callRetRange(insns.get(i - 1), classes, instantiated, dispatchCache, retRange);
                    if (r != null && r[0] >= 0) slotRanges.put(st, r);
                }
            } else if (ins.op() == 132) {
                slotWrites.merge(ins.intVal(), 2, Integer::sum);
            }
        }
        Map<Integer, int[]> out = new LinkedHashMap<>();
        for (Map.Entry<Integer, int[]> e : slotRanges.entrySet()) {
            int slot = e.getKey();
            if (slotWrites.getOrDefault(slot, 0) == 1 && !writesNonInt(insns, slot)) {
                out.put(slot, e.getValue());
            }
        }
        return out;
    }

    static int[] callRetRange(UnreachableClassFile.Insn ins, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache, Map<String, int[]> retRange) {
        int op = ins.op();
        if (op < 182 || op > 185 || !ins.desc().endsWith(")I")) return null;
        List<String> targets = UnreachableNonNullProofs.resolveTargets(
                ins, op, classes, instantiated, dispatchCache);
        if (targets.isEmpty()) return null;
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        for (String t : targets) {
            int[] r = retRange.get(t);
            if (r == null) return null;
            lo = Math.min(lo, r[0]);
            hi = Math.max(hi, r[1]);
        }
        return new int[] { lo, hi };
    }

    private static Map<String, int[]> computeReturnIntervals(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatchCache, Map<String, int[]> fieldRanges) {
        Map<String, int[]> retRange = new HashMap<>();
        for (int iter = 0; iter < 6; iter++) {
            boolean changed = false;
            for (String mk : reachable) {
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(mk);
                if (m == null || cfg == null || !m.desc().endsWith(")I")
                        || (m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE)) != 0
                        || UnreachableBounds.hasWide(m.insns())) continue;
                int[] r = inferMethodRetRange(m, cfg, classes, instantiated, dispatchCache, retRange, fieldRanges);
                if (r != null) {
                    int[] prev = retRange.get(mk);
                    if (prev == null || prev[0] != r[0] || prev[1] != r[1]) {
                        retRange.put(mk, r);
                        changed = true;
                    }
                } else if (retRange.remove(mk) != null) changed = true;
            }
            if (!changed) break;
        }
        return retRange;
    }

    private static int[] inferMethodRetRange(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Map<String, int[]> retRange,
            Map<String, int[]> fieldRanges) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
        int rets = 0;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 172) continue;
            rets++;
            if (i == 0 || targets.contains(insns.get(i).pc())) return null;
            UnreachableClassFile.Insn prev = insns.get(i - 1);
            Integer cv = UnreachableHierarchy.intConstOf(prev);
            if (cv != null) { lo = Math.min(lo, cv); hi = Math.max(hi, cv); continue; }
            Integer mask = UnreachableBitmaskProofs.bitmaskUpperAt(insns, i - 1, targets);
            if (mask != null) { lo = Math.min(lo, 0); hi = Math.max(hi, mask); continue; }
            if (prev.op() == 178 || prev.op() == 180) {
                String fk = UnreachableHierarchy.resolveField(prev.owner(), prev.name(), prev.desc(), classes);
                int[] fr = fk == null ? null : fieldRanges.get(fk);
                if (fr != null) { lo = Math.min(lo, fr[0]); hi = Math.max(hi, fr[1]); continue; }
            }
            int[] cr = callRetRange(prev, classes, instantiated, dispatchCache, retRange);
            if (cr != null) { lo = Math.min(lo, cr[0]); hi = Math.max(hi, cr[1]); continue; }
            return null;
        }
        return rets > 0 && lo <= hi ? new int[] { lo, hi } : null;
    }

    private static boolean writesNonInt(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            if (UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) return true;
        }
        return false;
    }

    private static void analyzeSingleWriteSlot(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int slot, int lo, int hi,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out, String mk) {
        for (int i = 1; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            int op = insns.get(i).op();
            if (op == 170 && UnreachableBitmaskProofs.isIntervalSwitchDead(insns, i, slot, targets, lo, hi)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason("bitmask-switch", "ret[" + lo + "," + hi + "]", false));
            } else if (op >= 153 && op <= 164) {
                Integer c = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (c != null) {
                    Boolean fixed = UnreachableBitmaskInterval.evalIntervalFixed(op, lo, hi, c);
                    if (fixed != null) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("bitmask-range",
                                        "ret[" + lo + "," + hi + "]", fixed));
                    }
                }
            }
        }
    }
}
