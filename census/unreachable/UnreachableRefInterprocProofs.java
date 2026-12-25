import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR reference interprocedural proofs: constant-null parameters, always-true
 * {@code instanceof} on non-null subtype-bounded parameters, and subclass-only field write
 * exclusion when every writing subclass overrides the reading method.
 */
final class UnreachableRefInterprocProofs {
    private UnreachableRefInterprocProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, UnreachableNonNullProofs.NonNullResult nn,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection) return;
        Map<String, List<String>> dispatchCache = new HashMap<>();
        findConstNullArgs(classes, reachable, instantiated, ldcClasses, cfgs, dispatchCache, out);
        findAlwaysInstanceof(classes, reachable, instantiated, ldcClasses, cfgs, nn, dispatchCache, out);
        findSubclassOnlyZeroFields(classes, reachable, instantiated, cfgs, out);
    }

    private static void findConstNullArgs(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatchCache,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> nonNull = new HashSet<>(), seen = new HashSet<>();
        for (String mk : reachable) {
            if (isEntry(mk, classes, ldcClasses)) markAllRefParams(mk, classes, nonNull);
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
                List<String> callees = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatchCache);
                if (callees.isEmpty()) continue;
                for (int a = 0; a < pds.size(); a++) {
                    if (!pds.get(a).startsWith("L") && !pds.get(a).startsWith("[")) continue;
                    int pos = UnreachableRefFieldProofs.locateArg(insns, i, a, pds.size(), targets);
                    boolean isNull = pos >= 0 && insns.get(pos).op() == 1;
                    for (String tk : callees) {
                        String key = tk + "#" + a;
                        seen.add(key);
                        if (!isNull) nonNull.add(key);
                    }
                }
            }
        }
        for (String key : seen) {
            if (nonNull.contains(key)) continue;
            int h = key.lastIndexOf('#');
            String mk = key.substring(0, h);
            int argIdx = Integer.parseInt(key.substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            if (UnreachableLocalNullProofs.writesAnyRefSlot(m.insns(), slot)) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i < insns.size(); i++) {
                int op = insns.get(i).op();
                if (!cfg.live().get(i) || (op != 198 && op != 199) || targets.contains(insns.get(i).pc())) {
                    continue;
                }
                Integer ld = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                if (ld != null && ld == slot) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("const-null-arg", mk + ":arg" + argIdx, op == 198));
                }
            }
        }
    }

    private static void findAlwaysInstanceof(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, UnreachableNonNullProofs.NonNullResult nn,
            Map<String, List<String>> dispatchCache,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Set<String>> argTypes = new HashMap<>();
        Set<String> unknown = new HashSet<>();
        for (String mk : reachable) {
            if (isEntry(mk, classes, ldcClasses)) markAllRefParams(mk, classes, unknown);
        }
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null || UnreachableBounds.hasWide(cm.insns())) continue;
            Map<Integer, String> paramSlotType = immutableRefParamTypes(cm);
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                List<String> callees = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatchCache);
                if (callees.isEmpty()) continue;
                for (int a = 0; a < pds.size(); a++) {
                    if (!pds.get(a).startsWith("L")) continue;
                    int pos = UnreachableRefFieldProofs.locateArg(insns, i, a, pds.size(), targets);
                    String ty = pos >= 0 ? refExprType(ck, cm, insns, pos, paramSlotType) : null;
                    for (String tk : callees) {
                        String key = tk + "#" + a;
                        if (ty == null) unknown.add(key);
                        else argTypes.computeIfAbsent(key, k -> new HashSet<>()).add(ty);
                    }
                }
            }
        }
        for (Map.Entry<String, Set<String>> e : argTypes.entrySet()) {
            String key = e.getKey();
            if (unknown.contains(key) || !nn.nonNullParams().contains(key)) continue;
            int h = key.lastIndexOf('#');
            String mk = key.substring(0, h);
            int argIdx = Integer.parseInt(key.substring(h + 1));
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            int slot = UnreachablePhase3Proofs.paramSlotOf(m, argIdx);
            if (UnreachableLocalNullProofs.writesAnyRefSlot(m.insns(), slot)) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 1; i + 1 < insns.size(); i++) {
                UnreachableClassFile.Insn io = insns.get(i), br = insns.get(i + 1);
                if (!cfg.live().get(i) || io.op() != 193 || (br.op() != 153 && br.op() != 154)
                        || targets.contains(io.pc()) || targets.contains(br.pc())) continue;
                Integer ld = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                if (ld == null || ld != slot) continue;
                String targetCls = io.owner();
                boolean allSub = true;
                for (String ty : e.getValue()) {
                    if (!UnreachableHierarchy.isSubtype(ty, targetCls, classes)) { allSub = false; break; }
                }
                if (allSub) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 1,
                            new UnreachableCfg.GuardReason("always-instanceof", targetCls, br.op() == 154));
                }
            }
        }
    }

    private static void findSubclassOnlyZeroFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Set<String>> nonZeroWriters = new HashMap<>();
        Set<String> superCalled = new HashSet<>();
        for (String ck : reachable) {
            String owner = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 183 && !"<init>".equals(ins.name())) {
                    String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                    if (res != null) superCalled.add(res);
                }
                if (ins.op() != 181 || (!"Z".equals(ins.desc()) && !"I".equals(ins.desc()))) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                Integer cv = (i > 0 && cfg.live().get(i - 1) && !cfg.liveTargets().contains(ins.pc()))
                        ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                if (cv != null && cv == 0) continue;
                boolean selfWrite = i >= 2 && insns.get(i - 2).op() == 42;
                nonZeroWriters.computeIfAbsent(fk, k -> new HashSet<>()).add(selfWrite ? owner : "*");
            }
        }
        for (String mk : reachable) {
            if (superCalled.contains(mk)) continue;
            int h = mk.indexOf('#');
            String owner = mk.substring(0, h), sig = mk.substring(h + 1);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                int op = insns.get(i).op();
                if (!cfg.live().get(i) || op < 153 || op > 158 || targets.contains(insns.get(i).pc())
                        || targets.contains(insns.get(i - 1).pc())
                        || insns.get(i - 2).op() != 42 || insns.get(i - 1).op() != 180) continue;
                UnreachableClassFile.Insn gf = insns.get(i - 1);
                if (!"Z".equals(gf.desc()) && !"I".equals(gf.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
                Set<String> ws = fk == null ? null : nonZeroWriters.get(fk);
                if (ws == null || ws.isEmpty() || ws.contains("*")) continue;
                if (allWritersOverridden(owner, sig, mk, ws, instantiated, classes)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("subclass-only-field", fk,
                                    UnreachableFieldRangeProofs.evalCmp(op, 0, 0)));
                }
            }
        }
    }

    private static boolean allWritersOverridden(String owner, String sig, String mk, Set<String> ws,
            Set<String> instantiated, Map<String, UnreachableClassFile.Cls> classes) {
        for (String w : ws) {
            if (w.equals(owner) || !UnreachableHierarchy.isSubtype(w, owner, classes)
                    || mk.equals(UnreachableHierarchy.resolveMethod(w, sig, classes))) return false;
            for (String ic : instantiated) {
                if (UnreachableHierarchy.isSubtype(ic, w, classes)
                        && mk.equals(UnreachableHierarchy.resolveMethod(ic, sig, classes))) return false;
            }
        }
        return true;
    }

    private static boolean isEntry(String mk, Map<String, UnreachableClassFile.Cls> classes, Set<String> ldcClasses) {
        String owner = mk.substring(0, mk.indexOf('#'));
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        return m == null || UnreachableAnalyzer.isThirdParty(owner)
                || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                || ("<init>".equals(m.name()) && ldcClasses.contains(owner))
                || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
    }

    private static void markAllRefParams(String mk, Map<String, UnreachableClassFile.Cls> classes, Set<String> set) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (pds.get(p).startsWith("L") || pds.get(p).startsWith("[")) set.add(mk + "#" + p);
        }
    }

    private static Map<Integer, String> immutableRefParamTypes(UnreachableClassFile.Mth m) {
        Map<Integer, String> out = new HashMap<>();
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        if (slot == 1) out.put(0, null);
        for (String pd : UnreachableRefFieldProofs.paramDescs(m.desc())) {
            if (pd.startsWith("L") && !UnreachableLocalNullProofs.writesAnyRefSlot(m.insns(), slot)) {
                out.put(slot, pd.substring(1, pd.length() - 1));
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return out;
    }

    private static String refExprType(String ck, UnreachableClassFile.Mth cm, List<UnreachableClassFile.Insn> insns,
            int pos, Map<Integer, String> paramSlotType) {
        UnreachableClassFile.Insn ins = insns.get(pos);
        if (ins.op() == 42 && (cm.access() & UnreachableClassFile.ACC_STATIC) == 0) {
            return ck.substring(0, ck.indexOf('#'));
        }
        Integer ld = UnreachableFreshInstanceProofs.aloadSlot(ins);
        if (ld != null) return paramSlotType.get(ld);
        if ((ins.op() == 178 || ins.op() == 180) && ins.desc().startsWith("L")) {
            return ins.desc().substring(1, ins.desc().length() - 1);
        }
        return null;
    }
}
