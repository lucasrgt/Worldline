import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 interprocedural int-range propagation (field +/- const, constructor-field
 * feedback, and dominated field-equality guards).
 */
final class UnreachablePhase4RangeProofs {
    private UnreachablePhase4RangeProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> baseFieldRanges,
            Map<String, int[]> retRange, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, int[]> fields = new HashMap<>(baseFieldRanges);
        Map<String, int[]> argRanges = propagateCallAndFieldRanges(classes, reachable, instantiated,
                ldcClasses, reflectedArities, cfgs, fields, dispatch);
        emitParamGuards(classes, cfgs, argRanges, out);
        UnreachablePhase4DomProofs.findDomFieldEqGuards(classes, reachable, cfgs, fields, out);
        UnreachablePhase4RangeOps.findAll(
                classes, reachable, instantiated, cfgs, fields, argRanges, retRange, dispatch, out);
    }

    private static Map<String, int[]> propagateCallAndFieldRanges(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> fields,
            Map<String, List<String>> dispatch) {
        Map<String, int[]> argRanges = new HashMap<>();
        Set<String> entryUnknown = UnreachablePhase3Proofs.seedUnknownIntParams(
                classes, reachable, ldcClasses, reflectedArities);
        Set<String> unknown = new HashSet<>(entryUnknown);
        Map<String, int[]> subCtorId = collectSubclassCtorFirstIntArg(classes, reachable, cfgs);
        for (int iter = 0; iter < 5; iter++) {
            Map<String, int[]> nextArgs = new HashMap<>();
            Set<String> nextUnk = new HashSet<>(entryUnknown);
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
                String callerOwner = ck.substring(0, ck.indexOf('#'));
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
                        int pos = UnreachableClosedTypeOps.locateArgOrRecv(
                                insns, i, a, pds.size(), targets);
                        int[] r = evalArgRange(ck, callerOwner, cm, insns, pos, targets, fields,
                                argRanges, unknown, subCtorId, classes);
                        if (r == null && pos < 0 && a == pds.size() - 2) {
                            r = matchPenultimateIntArg(ck, callerOwner, cm, insns, i, fields,
                                    argRanges, unknown, subCtorId, classes);
                        }
                        for (String tk : ts) {
                            String key = tk + "#" + a;
                            if (r == null) nextUnk.add(key);
                            else UnreachableIntFieldOps.mergeRange(nextArgs, key, r[0], r[1]);
                        }
                    }
                }
            }
            nextArgs.keySet().removeAll(nextUnk);
            argRanges = nextArgs;
            unknown = nextUnk;
            updateCtorAssignedFields(classes, reachable, cfgs, argRanges, fields);
        }
        return argRanges;
    }

    private static int[] matchPenultimateIntArg(String ck, String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int callIdx, Map<String, int[]> fields,
            Map<String, int[]> argRanges, Set<String> unknown, Map<String, int[]> subCtorId,
            Map<String, UnreachableClassFile.Cls> classes) {
        int depth = 0;
        for (int j = callIdx - 1; j >= Math.max(0, callIdx - 22); j--) {
            UnreachableClassFile.Insn ins = insns.get(j);
            int op = ins.op();
            if (op >= 153 && op <= 167) return null;
            if (op == 180 && "I".equals(ins.desc()) && j >= 1
                    && (insns.get(j - 1).op() == 42 || insns.get(j - 1).op() == 178)
                    && depth == -1) {
                return evalArgRange(ck, owner, m, insns, j, Set.of(), fields,
                        argRanges, unknown, subCtorId, classes);
            }
            int d = (op == 46) ? -1 : UnreachableNonNullOps.simplePushPop(ins);
            if (d == Integer.MIN_VALUE) return null;
            depth -= d;
        }
        return null;
    }

    private static int[] evalArgRange(String ck, String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int pos, Set<Integer> targets,
            Map<String, int[]> fields, Map<String, int[]> argRanges, Set<String> unknown,
            Map<String, int[]> subCtorId, Map<String, UnreachableClassFile.Cls> classes) {
        if (pos < 0) return null;
        UnreachableClassFile.Insn ins = insns.get(pos);
        Integer cv = UnreachableHierarchy.intConstOf(ins);
        if (cv != null) return new int[] { cv, cv };
        Integer ld = UnreachableHierarchy.intLoadSlot(ins);
        if (ld != null) {
            int pIdx = paramIdxOf(m, ld);
            if (pIdx >= 0 && !UnreachableCallRangeProofs.writesIntSlot(insns, ld)) {
                String key = ck + "#" + pIdx;
                if (!unknown.contains(key)) return argRanges.get(key);
            }
            return null;
        }
        if (ins.op() == 180 && "I".equals(ins.desc())) {
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "I", classes);
            if (fk == null) return null;
            int[] r = fields.get(fk);
            if (pos >= 1 && insns.get(pos - 1).op() == 42) {
                int[] sub = subCtorId.get(owner + "|" + fk);
                if (sub != null) r = sub;
            }
            return r;
        }
        if ((ins.op() == 96 || ins.op() == 100) && pos >= 2) {
            Integer c = UnreachableHierarchy.intConstOf(insns.get(pos - 1));
            int[] lhs = c != null ? evalArgRange(ck, owner, m, insns, pos - 2, targets, fields,
                    argRanges, unknown, subCtorId, classes) : null;
            if (lhs != null) {
                int delta = ins.op() == 96 ? c : -c;
                long lo = (long) lhs[0] + delta, hi = (long) lhs[1] + delta;
                if (lo >= Integer.MIN_VALUE && hi <= Integer.MAX_VALUE) {
                    return new int[] { (int) lo, (int) hi };
                }
            }
        }
        return null;
    }

    private static Map<String, int[]> collectSubclassCtorFirstIntArg(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, int[]> subArg0 = new HashMap<>();
        Set<String> badSub = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 183 || !"<init>".equals(ins.name())) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                if (pds.isEmpty() || !"I".equals(pds.get(0))) continue;
                int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, 0, pds.size(), targets);
                Integer cv = pos >= 0 ? UnreachableHierarchy.intConstOf(insns.get(pos)) : null;
                if (cv == null) badSub.add(ins.owner());
                else UnreachableIntFieldOps.mergeRange(subArg0, ins.owner(), cv, cv);
            }
        }
        subArg0.keySet().removeAll(badSub);
        Map<String, int[]> out = new HashMap<>();
        for (Map.Entry<String, int[]> e : subArg0.entrySet()) {
            String sf = findSuperCtorArg0Field(e.getKey(), classes);
            if (sf != null && !writtenOutsideInit(sf, classes, reachable, cfgs)) {
                out.put(e.getKey() + "|" + sf, e.getValue());
            }
        }
        return out;
    }

    private static String findSuperCtorArg0Field(String cls,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String cur = cls; cur != null; ) {
            UnreachableClassFile.Cls c = classes.get(cur);
            if (c == null) return null;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if (!"<init>".equals(m.name()) || !m.desc().startsWith("(I")) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                for (int i = 2; i < insns.size(); i++) {
                    if (insns.get(i).op() == 181 && "I".equals(insns.get(i).desc())
                            && Integer.valueOf(1).equals(
                                    UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))
                            && insns.get(i - 2).op() == 42) {
                        return UnreachableHierarchy.resolveField(
                                insns.get(i).owner(), insns.get(i).name(), "I", classes);
                    }
                }
            }
            cur = c.superName();
        }
        return null;
    }

    private static boolean writtenOutsideInit(String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (String mk : reachable) {
            if (mk.contains("#<init>(")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                if (cfg.live().get(i) && m.insns().get(i).op() == 181
                        && fk.equals(UnreachableHierarchy.resolveField(m.insns().get(i).owner(),
                                m.insns().get(i).name(), "I", classes))) return true;
            }
        }
        return false;
    }

    private static void updateCtorAssignedFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> argRanges, Map<String, int[]> fields) {
        Map<String, int[]> cand = new HashMap<>();
        Set<String> bad = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181
                        || !"I".equals(insns.get(i).desc())) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), "I", classes);
                if (fk == null || fields.containsKey(fk)) continue;
                int[] r = null;
                if ("<init>".equals(m.name()) && i >= 2 && insns.get(i - 2).op() == 42) {
                    Integer ld = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
                    int pIdx = ld != null ? paramIdxOf(m, ld) : -1;
                    if (pIdx >= 0) r = argRanges.get(mk + "#" + pIdx);
                }
                if (r == null) bad.add(fk);
                else UnreachableIntFieldOps.mergeRange(cand, fk, r[0], r[1]);
            }
        }
        cand.keySet().removeAll(bad);
        fields.putAll(cand);
    }

    private static void emitParamGuards(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> argRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (Map.Entry<String, int[]> e : argRanges.entrySet()) {
            int h = e.getKey().lastIndexOf('#');
            String mk = e.getKey().substring(0, h);
            int argIdx = Integer.parseInt(e.getKey().substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            if (UnreachableCallRangeProofs.writesIntSlot(m.insns(), slot)) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if (op < 153 || op > 164) continue;
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (rhs == null) continue;
                Boolean fixed = UnreachableFieldRangeProofs.evalRangeFixed(
                        op, e.getValue()[0], e.getValue()[1], rhs);
                if (fixed != null) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("interproc-arg-range",
                                    "[" + e.getValue()[0] + "," + e.getValue()[1] + "]", fixed));
                }
            }
        }
    }

    static int paramIdxOf(UnreachableClassFile.Mth m, int slot) {
        int cur = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (cur == slot && "I".equals(pds.get(p))) return p;
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return -1;
    }
}
