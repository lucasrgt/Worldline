import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR field-value proofs: coinductive zero-field fixed point, bounded constant/ternary
 * integer field ranges, and intraprocedural clamped-integer guard proofs.
 */
final class UnreachableFieldRangeProofs {
    private UnreachableFieldRangeProofs() { }

    static void findCoinductiveZeroFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, Integer> constFields, Set<String> deadTypes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> allGuards,
            Map<String, Integer> outVals, Map<String, String> outProofs) {
        if (usesReflectiveFieldWrite(classes, reachable)) return;
        Set<String> candidates = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(c.name())) continue;
            for (UnreachableClassFile.Fld f : c.fields()) {
                if (!"Z".equals(f.desc()) && !"I".equals(f.desc())) continue;
                String fk = c.name() + "#" + f.name() + ":" + f.desc();
                if (!outVals.containsKey(fk)) candidates.add(fk);
            }
        }
        if (candidates.isEmpty()) return;
        while (!candidates.isEmpty()) {
            Map<String, Integer> assumed = new HashMap<>(constFields);
            assumed.putAll(outVals);
            for (String fk : candidates) assumed.put(fk, 0);
            Set<String> refuted = new HashSet<>();
            for (String mkey : reachable) {
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
                if (m == null) continue;
                UnreachableCfg.CfgResult cfg = UnreachableCfg.analyzeMethod(
                        mkey, m, classes, assumed, deadTypes, allGuards);
                List<UnreachableClassFile.Insn> insns = m.insns();
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() != 179 && ins.op() != 181) continue;
                    String fk = UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk == null || !candidates.contains(fk)) continue;
                    Integer cv = (i > 0 && cfg.live().get(i - 1) && !cfg.liveTargets().contains(ins.pc()))
                            ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                    if (cv == null || cv != 0) refuted.add(fk);
                }
            }
            if (refuted.isEmpty()) break;
            candidates.removeAll(refuted);
        }
        for (String fk : candidates) {
            outVals.put(fk, 0);
            outProofs.put(fk, "const-field-zero:" + fk);
        }
    }

    static void findIntFieldRangeGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> constFields,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, int[]> ranges = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 179 && ins.op() != 181) || !"I".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "I", classes);
                if (fk == null || unknown.contains(fk)) continue;
                int[] wb = inferConstOrTernaryWrite(insns, i, cfg);
                if (wb == null) { unknown.add(fk); continue; }
                int[] cur = ranges.computeIfAbsent(fk, k -> new int[] { 0, 0 });
                cur[0] = Math.min(cur[0], wb[0]);
                cur[1] = Math.max(cur[1], wb[1]);
            }
        }
        ranges.keySet().removeAll(unknown);
        ranges.entrySet().removeIf(e -> constFields.containsKey(e.getKey())
                || e.getValue()[0] >= e.getValue()[1]);
        if (ranges.isEmpty()) return;
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                UnreachableClassFile.Insn br = insns.get(i);
                int op = br.op();
                if (targets.contains(br.pc())) continue;
                if (op >= 153 && op <= 158) {
                    UnreachableClassFile.Insn p = insns.get(i - 1);
                    if (p.op() == 178 || p.op() == 180) {
                        checkRangeGuard(mkey, i, op, 0, p, classes, ranges, out);
                    }
                } else if (op >= 159 && op <= 164 && i >= 2 && !targets.contains(insns.get(i - 1).pc())) {
                    Integer rhs = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                    UnreachableClassFile.Insn p2 = insns.get(i - 2);
                    if (rhs != null && (p2.op() == 178 || p2.op() == 180)) {
                        checkRangeGuard(mkey, i, op, rhs, p2, classes, ranges, out);
                    }
                }
            }
        }
    }

    static void findClampedIntGuards(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 10 < insns.size(); i++) {
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (slot == null || insns.get(i + 1).op() != 156) continue;
            Integer afterLo = pcToIdx.get(insns.get(i + 1).branchTargets()[0]);
            if (afterLo == null || afterLo != i + 4 || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 3)) {
                continue;
            }
            Integer lo = UnreachableHierarchy.intConstOf(insns.get(i + 2));
            if (lo == null || lo < 0 || !slot.equals(UnreachableHierarchy.intStoreSlot(insns.get(i + 3)))) {
                continue;
            }
            int p = afterLo;
            if (p + 5 >= insns.size() || !slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(p)))) continue;
            Integer hi = UnreachableHierarchy.intConstOf(insns.get(p + 1));
            if (hi == null || hi <= lo || insns.get(p + 2).op() != 161) continue;
            Integer afterHi = pcToIdx.get(insns.get(p + 2).branchTargets()[0]);
            if (afterHi == null || afterHi != p + 5 || UnreachableBounds.anyTarget(insns, targets, p + 1, p + 4)) {
                continue;
            }
            Integer hiSet = UnreachableHierarchy.intConstOf(insns.get(p + 3));
            if (hiSet == null || hiSet < lo || hiSet >= hi
                    || !slot.equals(UnreachableHierarchy.intStoreSlot(insns.get(p + 4)))) continue;
            scanClampedUses(insns, targets, afterHi, slot, lo, hi - 1, out);
        }
    }

    private static void scanClampedUses(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int start, int slot, int lo, int hi, Map<Integer, UnreachableCfg.GuardReason> out) {
        int limit = Math.min(insns.size(), start + 12);
        for (int j = start; j < limit; j++) {
            if (j > start && targets.contains(insns.get(j).pc())) break;
            UnreachableClassFile.Insn ins = insns.get(j);
            int op = ins.op();
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if ((st != null && st == slot) || (op == 132 && ins.intVal() == slot)) break;
            if ((op >= 172 && op <= 177) || op == 191 || op == 167 || op == 200 || op == 170 || op == 171) break;
            if (op >= 153 && op <= 164) {
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, j, slot, targets);
                if (rhs != null) {
                    Boolean fixed = evalRangeFixed(op, lo, hi, rhs);
                    if (fixed != null) {
                        out.putIfAbsent(j, new UnreachableCfg.GuardReason(
                                "int-range", "slot" + slot + "in[" + lo + "," + hi + "]", fixed));
                    }
                }
            }
        }
    }

    private static void checkRangeGuard(String mkey, int idx, int op, int rhs,
            UnreachableClassFile.Insn get, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, int[]> ranges, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        String fk = UnreachableHierarchy.resolveField(get.owner(), get.name(), get.desc(), classes);
        int[] r = fk != null ? ranges.get(fk) : null;
        if (r == null) return;
        Boolean fixed = evalRangeFixed(op, r[0], r[1], rhs);
        if (fixed != null) {
            out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(idx,
                    new UnreachableCfg.GuardReason(
                            "int-field-range", fk + "in[" + r[0] + "," + r[1] + "]", fixed));
        }
    }

    private static int[] inferConstOrTernaryWrite(List<UnreachableClassFile.Insn> insns, int i,
            UnreachableCfg.CfgResult cfg) {
        if (i < 1) return null;
        if (!cfg.liveTargets().contains(insns.get(i).pc()) && cfg.live().get(i - 1)) {
            Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
            if (cv != null) return new int[] { cv, cv };
        }
        if (i >= 4 && cfg.live().get(i - 1) && cfg.live().get(i - 2) && cfg.live().get(i - 3)
                && cfg.live().get(i - 4)) {
            UnreachableClassFile.Insn armB = insns.get(i - 1), jump = insns.get(i - 2);
            UnreachableClassFile.Insn armA = insns.get(i - 3), cond = insns.get(i - 4);
            if (jump.op() == 167 && jump.branchTargets() != null
                    && jump.branchTargets()[0] == insns.get(i).pc()
                    && cond.branchTargets() != null && cond.branchTargets()[0] == armB.pc()
                    && !cfg.liveTargets().contains(armA.pc())
                    && !cfg.liveTargets().contains(jump.pc())) {
                Integer a = UnreachableHierarchy.intConstOf(armA);
                Integer b = UnreachableHierarchy.intConstOf(armB);
                if (a != null && b != null) return new int[] { Math.min(a, b), Math.max(a, b) };
            }
        }
        return null;
    }

    static Boolean evalRangeFixed(int op, int lo, int hi, int rhs) {
        boolean allTrue = true, allFalse = true;
        int min = lo, max = hi;
        if (max - min > 64) {
            boolean tLo = evalCmp(op, min, rhs), tHi = evalCmp(op, max, rhs);
            if (op == 153 || op == 159) return (rhs < min || rhs > max) ? Boolean.FALSE : null;
            if (op == 154 || op == 160) return (rhs < min || rhs > max) ? Boolean.TRUE : null;
            return tLo == tHi ? tLo : null;
        }
        for (int v = min; v <= max; v++) {
            if (evalCmp(op, v, rhs)) allFalse = false; else allTrue = false;
        }
        return allTrue ? Boolean.TRUE : allFalse ? Boolean.FALSE : null;
    }

    static boolean evalCmp(int op, int v, int c) {
        return switch (op) {
            case 153, 159 -> v == c; case 154, 160 -> v != c; case 155, 161 -> v < c;
            case 156, 162 -> v >= c; case 157, 163 -> v > c; case 158, 164 -> v <= c;
            default -> false;
        };
    }

    static boolean usesReflectiveFieldWrite(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable) {
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if ("java/lang/reflect/Field".equals(ins.owner())
                        || "sun/misc/Unsafe".equals(ins.owner())) return true;
            }
        }
        return false;
    }

    record InitSite(String ck, int ci) { }

    static Map<String, List<InitSite>> indexInitCalls(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, List<InitSite>> out = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cCfg = cfgs.get(ck);
            if (cm == null || cCfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int ci = 0; ci < insns.size(); ci++) {
                UnreachableClassFile.Insn ins = insns.get(ci);
                if (cCfg.live().get(ci) && ins.op() == 183 && "<init>".equals(ins.name())) {
                    out.computeIfAbsent(ins.owner() + "#" + ins.name() + ins.desc(),
                            x -> new ArrayList<>()).add(new InitSite(ck, ci));
                }
            }
        }
        return out;
    }

    static int[] inferInitParamBound(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs, String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int i, UnreachableCfg.CfgResult cfg,
            Map<String, List<InitSite>> initCalls) {
        if (i < 2 || !cfg.live().get(i - 2) || !cfg.live().get(i - 1)
                || cfg.liveTargets().contains(insns.get(i).pc())
                || cfg.liveTargets().contains(insns.get(i - 1).pc())
                || insns.get(i - 2).op() != 42) return null;
        Integer ps = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
        if (ps == null || UnreachableCallRangeProofs.writesIntSlot(insns, ps)) return null;
        UnreachableWorldBounds.ParamSlot match = null;
        for (UnreachableWorldBounds.ParamSlot p : UnreachableWorldBounds.intParams(m)) {
            if (p.slot() == ps) { match = p; break; }
        }
        if (match == null) return null;
        int minLo = Integer.MAX_VALUE, maxHi = Integer.MIN_VALUE;
        List<InitSite> sites = initCalls.getOrDefault(owner + "#" + m.sig(), List.of());
        if (sites.isEmpty()) return null;
        for (InitSite s : sites) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(s.ck(), classes);
            UnreachableCfg.CfgResult cCfg = cfgs.get(s.ck());
            List<UnreachableClassFile.Insn> cIns = cm.insns();
            int ci = s.ci();
            if (ci < match.tailLen() || cCfg.liveTargets().contains(cIns.get(ci).pc())) return null;
            int afterArg = ci - match.tailLen() + 1;
            for (int k = afterArg; k < ci; k++) {
                int op = cIns.get(k).op();
                if (op < 1 || op > 45 || cCfg.liveTargets().contains(cIns.get(k).pc())) return null;
            }
            int[] ab = UnreachableMathProofs.inferIntWriteBound(cIns, afterArg, cCfg);
            if (ab == null) return null;
            minLo = Math.min(minLo, ab[0]);
            maxHi = Math.max(maxHi, ab[1]);
        }
        return new int[] { minLo, maxHi };
    }
}
