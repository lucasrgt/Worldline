import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR bounded integer field-range analysis covering constants, clamped locals (with
 * literal or constant-length array bounds), and constructor-parameter chains, plus guard
 * propagation to field reads, dominated equality checks, return ranges, and call arguments.
 */
final class UnreachableIntFieldRange {
    private UnreachableIntFieldRange() { }

    static Map<String, int[]> findAll(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            boolean unboundedReflection, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return Map.of();
        }
        Map<String, Integer> arrLens = UnreachableIntFieldOps.findConstArrayFieldLengths(
                classes, reachable, cfgs);
        Map<String, int[]> ctorParams = computeCtorParamRanges(classes, reachable, ldcClasses, cfgs);
        Map<String, int[]> fields = computeFieldRanges(
                classes, reachable, ldcClasses, cfgs, ctorParams, arrLens);
        if (fields.isEmpty()) return Map.of();
        Map<String, int[]> nonConst = new HashMap<>();
        for (Map.Entry<String, int[]> e : fields.entrySet()) {
            if (e.getValue()[0] < e.getValue()[1]) nonConst.put(e.getKey(), e.getValue());
        }
        if (!nonConst.isEmpty()) emitFieldAndDomEqGuards(classes, reachable, cfgs, nonConst, out);
        UnreachableIntFieldOps.emitCallArgGuards(
                classes, reachable, instantiated, ldcClasses, cfgs, fields, arrLens, out);
        return fields;
    }

    private static Map<String, int[]> computeCtorParamRanges(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, int[]> ranges = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String mk : reachable) {
            if (!mk.contains("#<init>(")) continue;
            String o = mk.substring(0, mk.indexOf('#'));
            if (ldcClasses.contains(o) || UnreachableAnalyzer.isThirdParty(o)) {
                UnreachableIntFieldOps.markIntParams(mk, classes, unknown);
            }
        }
        for (int iter = 0; iter < 8; iter++) {
            Map<String, int[]> next = new HashMap<>();
            Set<String> nextUnk = new HashSet<>(unknown);
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
                List<UnreachableClassFile.Insn> insns = cm.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
                Map<Integer, String> immKeys = immutableCtorParamKeys(ck, cm);
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() != 183 || !"<init>".equals(ins.name())) continue;
                    String tk = ins.owner() + "#" + ins.name() + ins.desc();
                    if (!reachable.contains(tk)) continue;
                    List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                    for (int a = 0; a < pds.size(); a++) {
                        if (!"I".equals(pds.get(a))) continue;
                        String key = tk + "#" + a;
                        if (nextUnk.contains(key)) continue;
                        int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, a, pds.size(), targets);
                        if (pos < 0) { nextUnk.add(key); continue; }
                        Integer cv = UnreachableHierarchy.intConstOf(insns.get(pos));
                        if (cv != null) { UnreachableIntFieldOps.mergeRange(next, key, cv, cv); continue; }
                        Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(pos));
                        String srcKey = ld != null ? immKeys.get(ld) : null;
                        if (srcKey == null || unknown.contains(srcKey)) { nextUnk.add(key); continue; }
                        int[] ab = ranges.get(srcKey);
                        if (ab != null) UnreachableIntFieldOps.mergeRange(next, key, ab[0], ab[1]);
                        else if (iter == 7) nextUnk.add(key);
                    }
                }
            }
            next.keySet().removeAll(nextUnk);
            ranges = next; unknown = nextUnk;
        }
        return ranges;
    }

    private static Map<Integer, String> immutableCtorParamKeys(String mk, UnreachableClassFile.Mth m) {
        Map<Integer, String> out = new HashMap<>();
        if (!"<init>".equals(m.name())) return out;
        int slot = 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if ("I".equals(pd) && !UnreachableCallRangeProofs.writesIntSlot(m.insns(), slot)) {
                out.put(slot, mk + "#" + p);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return out;
    }

    private static Map<String, int[]> computeFieldRanges(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> ctorParams, Map<String, Integer> arrLens) {
        Map<String, int[]> ranges = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            Map<Integer, int[]> clamped = UnreachableIntFieldOps.collectClampedSlots(
                    insns, targets, pcToIdx, classes, arrLens);
            Map<Integer, int[]> ctorSlots = immutableCtorSlotRanges(mk, m, ctorParams, Set.of());
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 179 && ins.op() != 181) || !"I".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "I", classes);
                if (fk == null || unknown.contains(fk)) continue;
                int[] wb = i > 0 && !targets.contains(ins.pc())
                        ? writeExprRange(insns, i - 1, ctorSlots, clamped) : null;
                if (wb == null) { unknown.add(fk); continue; }
                UnreachableIntFieldOps.mergeRange(ranges, fk, wb[0], wb[1]);
            }
        }
        ranges.keySet().removeAll(unknown);
        Map<String, int[]> verified = new HashMap<>();
        for (Map.Entry<String, int[]> e : ranges.entrySet()) {
            String fk = e.getKey();
            int[] r = e.getValue();
            if ((r[0] > 0 || r[1] < 0)
                    && !isInitOnNormalReturn(fk, classes, reachable, ldcClasses, cfgs)) {
                r = new int[] { Math.min(r[0], 0), Math.max(r[1], 0) };
            }
            if (r[0] <= r[1]) verified.put(fk, r);
        }
        return verified;
    }

    private static boolean isInitOnNormalReturn(String fk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Map<String, UnreachableCfg.CfgResult> cfgs) {
        int h = fk.indexOf('#');
        String owner = fk.substring(0, h);
        UnreachableClassFile.Cls c = classes.get(owner);
        if (c == null || UnreachableAnalyzer.isThirdParty(owner) || ldcClasses.contains(owner)) return false;
        int seen = 0;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (!"<init>".equals(m.name()) || !reachable.contains(owner + "#" + m.sig())) continue;
            seen++;
            UnreachableCfg.CfgResult cfg = cfgs.get(owner + "#" + m.sig());
            if (cfg == null || !UnreachableNonNullOps.setsOnNormalPaths(owner, m, fk, classes, cfg)) {
                return false;
            }
        }
        return seen > 0;
    }

    private static void emitFieldAndDomEqGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || targets.contains(insns.get(i).pc())) continue;
                int op = insns.get(i).op();
                if (op >= 153 && op <= 158) {
                    checkFieldAt(mk, i, op, 0, insns.get(i - 1), classes, fields, out);
                    checkDomFieldEq(mk, insns, targets, i, classes, fields, out);
                } else if (op >= 159 && op <= 164 && i >= 2 && !targets.contains(insns.get(i - 1).pc())) {
                    Integer rhs = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                    if (rhs != null) checkFieldAt(mk, i, op, rhs, insns.get(i - 2), classes, fields, out);
                }
            }
        }
    }

    private static void checkDomFieldEq(String mk, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int i, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, int[]> fields, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (i < 5 || UnreachableBounds.anyTarget(insns, targets, i - 4, i)) return;
        Integer s = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
        if (s == null || insns.get(i - 2).op() != 160 || insns.get(i - 3).op() != 180
                || !s.equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 5)))) return;
        String fk = UnreachableHierarchy.resolveField(
                insns.get(i - 3).owner(), insns.get(i - 3).name(), insns.get(i - 3).desc(), classes);
        int[] r = fk == null ? null : fields.get(fk);
        if (r == null) return;
        Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(insns.get(i).op(), r[0], r[1], 0);
        if (fixed != null) {
            out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                    new UnreachableCfg.GuardReason("int-field-range",
                            fk + "in[" + r[0] + "," + r[1] + "]", fixed));
        }
    }

    private static void checkFieldAt(String mk, int idx, int op, int rhs, UnreachableClassFile.Insn get,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> fields,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (get.op() != 178 && get.op() != 180) return;
        String fk = UnreachableHierarchy.resolveField(get.owner(), get.name(), get.desc(), classes);
        int[] r = fk == null ? null : fields.get(fk);
        if (r == null) return;
        Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(op, r[0], r[1], rhs);
        if (fixed != null) {
            out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(idx,
                    new UnreachableCfg.GuardReason("int-field-range",
                            fk + "in[" + r[0] + "," + r[1] + "]", fixed));
        }
    }

    private static int[] writeExprRange(List<UnreachableClassFile.Insn> insns, int pos,
            Map<Integer, int[]> ctorSlots, Map<Integer, int[]> clamped) {
        int[] r = intExprRange(insns, pos, ctorSlots);
        if (r != null) return r;
        Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(pos));
        if (ld != null) {
            int[] cl = clamped.get(ld);
            if (cl != null && pos >= cl[2]) return new int[] { cl[0], cl[1] };
        }
        return null;
    }

    private static int[] intExprRange(List<UnreachableClassFile.Insn> insns, int pos,
            Map<Integer, int[]> slotRanges) {
        UnreachableClassFile.Insn ins = insns.get(pos);
        Integer cv = UnreachableHierarchy.intConstOf(ins);
        if (cv != null) return new int[] { cv, cv };
        Integer ld = UnreachableHierarchy.intLoadSlot(ins);
        return ld == null ? null : slotRanges.get(ld);
    }

    private static Map<Integer, int[]> immutableCtorSlotRanges(String mk, UnreachableClassFile.Mth m,
            Map<String, int[]> ctorParams, Set<String> unknown) {
        Map<Integer, int[]> out = new HashMap<>();
        if (!"<init>".equals(m.name())) return out;
        int slot = 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if ("I".equals(pd) && !UnreachableCallRangeProofs.writesIntSlot(m.insns(), slot)) {
                String key = mk + "#" + p;
                int[] r = unknown.contains(key) ? null : ctorParams.get(key);
                if (r != null) out.put(slot, r);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return out;
    }
}
