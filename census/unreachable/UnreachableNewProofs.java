import java.util.BitSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Orchestrates the extended mechanical proof modules (interprocedural bitmask arguments, whole-JAR
 * non-null dataflow, closed {@code Class} registry narrowing, load-exclusive field lifecycle
 * exclusion, constant boolean returns, unthrowable {@code catch} handlers, and non-terminating
 * border-lighting loops) and collects {@code handler} and {@code nonterm-branch} findings.
 */
final class UnreachableNewProofs {
    private UnreachableNewProofs() { }

    static ExtraState runAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            boolean unboundedReflection, Map<String, UnreachableCfg.CfgResult> cfgs,
            UnreachableClosedTypeProofs.TypeState ts,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, int[]> fieldRanges = UnreachableIntFieldRange.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, out);
        Map<String, int[]> retRange = UnreachableRetRangeProofs.findAll(
                classes, reachable, instantiated, unboundedReflection, cfgs, fieldRanges, out);
        UnreachableBitmaskArgs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, retRange, out);
        UnreachableNonNullProofs.NonNullResult nn = UnreachableNonNullProofs.analyze(
                classes, reachable, instantiated, ldcClasses, reflectedArities, unboundedReflection, cfgs, out);
        UnreachableRegistryProofs.RegistryResult reg = UnreachableRegistryProofs.analyze(
                classes, reachable, instantiated, unboundedReflection, cfgs);
        reg = UnreachablePhase4DispatchProofs.narrow(
                classes, reachable, instantiated, unboundedReflection, cfgs, reg);
        UnreachableLifecycleProofs.findAll(
                classes, reachable, instantiated, cfgs, reg, nn.nonNullParams(), out);
        UnreachableConstRetProofs.findAll(classes, reachable, instantiated, cfgs, out);
        UnreachableLocalNullProofs.findAll(classes, reachable, cfgs, out);
        UnreachableEnumExhaustiveProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, nn, out);
        UnreachableSimProofs.findAll(classes, reachable, instantiated, cfgs, out);
        UnreachableFloatArgProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, out);
        UnreachableFreshCallProofs.findAll(
                classes, reachable, instantiated, unboundedReflection, cfgs, out);
        UnreachableStaticArrayProofs.findAll(classes, reachable, cfgs, out);
        UnreachableRefInterprocProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, nn, out);
        UnreachableClosedTypeProofs.findGuards(classes, reachable, instantiated, ts, cfgs, nn, out);
        UnreachablePhase3Proofs.findAll(classes, reachable, instantiated, ldcClasses,
                reflectedArities, unboundedReflection, cfgs, retRange, out);
        UnreachablePhase4Proofs.findAll(classes, reachable, instantiated, ldcClasses,
                reflectedArities, unboundedReflection, cfgs, fieldRanges, retRange, ts, out);
        UnreachableButtonListProofs.findGuards(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, out);
        UnreachableStringPrefixProofs.findAll(
                classes, reachable, instantiated, ldcClasses, unboundedReflection, cfgs, out);
        UnreachableListElemProofs.findAll(
                classes, reachable, instantiated, unboundedReflection, cfgs, out);
        Map<String, Set<Integer>> deadHandlers = UnreachableCatchProofs.findDeadHandlers(
                classes, reachable, instantiated, unboundedReflection, cfgs, nn.nonNullFields());
        return new ExtraState(reg, deadHandlers);
    }

    static void collectExtraFindings(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> thirdParty, Set<String> deadClasses, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<String, Map<Integer, UnreachableCfg.GuardReason>> allGuards,
            ExtraState extra, Map<String, UnreachableAnalyzer.Finding> findings) {
        for (String mkey : new TreeSet<>(extra.deadHandlers().keySet())) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            if (!reachable.contains(mkey) || thirdParty.contains(owner)
                    || deadClasses.contains(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            Set<Integer> dhs = extra.deadHandlers().get(mkey);
            if (m == null || cfg == null || dhs == null || dhs.isEmpty()) continue;
            emitMethodHandlers(mkey, m, cfg, dhs, classes, constFields, deadTypes,
                    allGuards.getOrDefault(mkey, Map.of()), findings);
        }
        Map<String, UnreachableAnalyzer.Finding> nonterm =
                UnreachableNonTermProofs.findAll(classes, reachable, cfgs);
        for (Map.Entry<String, UnreachableAnalyzer.Finding> e : nonterm.entrySet()) {
            UnreachableAnalyzer.Finding f = e.getValue();
            String owner = f.obfTarget().substring(0, f.obfTarget().indexOf('#'));
            if (thirdParty.contains(owner) || deadClasses.contains(owner)) continue;
            if (findings.containsKey("branch\t" + f.obfTarget())) continue;
            findings.put(e.getKey(), f);
        }
    }

    private static void emitMethodHandlers(String mkey, UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult full, Set<Integer> deadHandlers,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> constFields,
            Set<String> deadTypes, Map<Integer, UnreachableCfg.GuardReason> guards,
            Map<String, UnreachableAnalyzer.Finding> findings) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        Map<Integer, List<Integer>> byPc = new LinkedHashMap<>();
        for (int hi : deadHandlers) {
            int hpc = m.handlers().get(hi).handlerPc();
            Integer idx = pcToIdx.get(hpc);
            if (idx != null && !full.live().get(idx)) {
                byPc.computeIfAbsent(hpc, k -> new java.util.ArrayList<>()).add(hi);
            }
        }
        BitSet claimed = new BitSet(insns.size());
        for (Map.Entry<Integer, List<Integer>> e : byPc.entrySet()) {
            int hpc = e.getKey();
            Set<Integer> remaining = new LinkedHashSet<>(deadHandlers);
            remaining.removeAll(e.getValue());
            UnreachableCfg.CfgResult restored = UnreachableCfg.analyzeMethod(
                    mkey, m, classes, constFields, deadTypes, Map.of(mkey, guards), remaining);
            int deadBr = 0;
            for (int i = 0; i < insns.size(); i++) {
                if (!full.live().get(i) && restored.live().get(i) && !claimed.get(i)) {
                    claimed.set(i);
                    deadBr += UnreachableClassFile.branchOutcomes(insns.get(i));
                }
            }
            String catchType = m.handlers().get(e.getValue().get(0)).catchType();
            String target = mkey + "@" + hpc;
            findings.put("handler\t" + target, new UnreachableAnalyzer.Finding(
                    "handler", target, 0, deadBr, "dead-handler:unthrowable-catch:" + catchType));
        }
    }

    record ExtraState(UnreachableRegistryProofs.RegistryResult registry,
            Map<String, Set<Integer>> deadHandlers) {
        static final ExtraState EMPTY =
                new ExtraState(UnreachableRegistryProofs.RegistryResult.EMPTY, Map.of());
    }
}
