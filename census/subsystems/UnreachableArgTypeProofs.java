import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Sound whole-JAR reference-type disjointness proof for {@code instanceof C}: for each concrete
 * class {@code C} checked by a live {@code instanceof}, runs a fail-closed two-state ({@code SAFE}
 * vs {@code MAY_C}) interprocedural flow over live CFG edges, fields, and method calls. If every
 * runtime value reaching {@code instanceof C} is provably {@code SAFE} (null or a disjoint class),
 * the following {@code ifeq}/{@code ifne} guard is provably one-sided.
 */
final class UnreachableArgTypeProofs {
    private UnreachableArgTypeProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> deadTypes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection) return;
        Map<String, List<String>> cands = collectCandidates(classes, reachable, cfgs, deadTypes);
        if (cands.isEmpty()) return;
        List<String> entries = collectEntries(classes, reachable, ldcClasses);
        Map<String, Set<String>> fieldReaders = collectFieldReaders(classes, reachable);
        Map<String, List<String>> dispatchCache = new HashMap<>();
        for (Map.Entry<String, List<String>> e : cands.entrySet()) {
            String target = e.getKey();
            Set<String> mayTypes = collectMayTypes(target, classes);
            analyzeTarget(target, e.getValue(), mayTypes, classes, reachable, instantiated,
                    entries, fieldReaders, dispatchCache, cfgs, out);
        }
    }

    private static Map<String, List<String>> collectCandidates(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> deadTypes) {
        Map<String, Set<String>> byTarget = new TreeMap<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i + 1 < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int nextOp = insns.get(i + 1).op();
                if (ins.op() != 193 || (nextOp != 153 && nextOp != 154)) continue;
                String cls = ins.owner();
                UnreachableClassFile.Cls c = classes.get(cls);
                if (c != null && (c.access() & UnreachableClassFile.ACC_INTERFACE) == 0
                        && !deadTypes.contains(cls)) {
                    byTarget.computeIfAbsent(cls, k -> new HashSet<>()).add(mkey);
                }
            }
        }
        Map<String, List<String>> out = new TreeMap<>();
        for (Map.Entry<String, Set<String>> e : byTarget.entrySet()) {
            out.put(e.getKey(), new ArrayList<>(e.getValue()));
        }
        return out;
    }

    private static Map<String, Set<String>> collectFieldReaders(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Set<String>> readers = new HashMap<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 178 || ins.op() == 180) {
                    String fk = UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null) readers.computeIfAbsent(fk, k -> new HashSet<>()).add(mkey);
                }
            }
        }
        return readers;
    }

    private static List<String> collectEntries(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses) {
        List<String> entries = new ArrayList<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            boolean entry = ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldcClasses.contains(owner))
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
            if (entry) entries.add(mkey);
        }
        return entries;
    }

    private static Set<String> collectMayTypes(String target,
            Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> may = new HashSet<>();
        for (Map.Entry<String, UnreachableClassFile.Cls> e : classes.entrySet()) {
            String name = e.getKey();
            if ((e.getValue().access() & UnreachableClassFile.ACC_INTERFACE) != 0
                    || UnreachableHierarchy.isSubtype(name, target, classes)
                    || UnreachableHierarchy.isSubtype(target, name, classes)) {
                may.add(name);
            }
        }
        return may;
    }

    private static void analyzeTarget(String target, List<String> checkMethods, Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, List<String> entries,
            Map<String, Set<String>> fieldReaders, Map<String, List<String>> dispatchCache,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> mayFields = new HashSet<>(), mayParams = new HashSet<>();
        seedEntries(mayTypes, classes, entries, mayParams);
        if (!hasSafeCandidate(target, checkMethods, mayTypes, classes, instantiated,
                dispatchCache, cfgs, mayFields, mayParams)) return;
        Set<String> dirty = new HashSet<>(reachable);
        for (int iter = 0; iter < 12 && !dirty.isEmpty(); iter++) {
            Set<String> nextFields = new HashSet<>(mayFields);
            Set<String> nextParams = new HashSet<>(mayParams);
            for (String mkey : dirty) {
                UnreachableArgTypeStepper.stepMethod(mkey, target, mayTypes, classes, instantiated,
                        dispatchCache, cfgs.get(mkey), mayFields, mayParams,
                        nextFields, nextParams, null, null);
            }
            Set<String> nextDirty = new HashSet<>();
            for (String fk : nextFields) {
                if (mayFields.add(fk)) {
                    Set<String> rs = fieldReaders.get(fk);
                    if (rs != null) nextDirty.addAll(rs);
                }
            }
            for (String pk : nextParams) {
                if (mayParams.add(pk)) nextDirty.add(pk.substring(0, pk.lastIndexOf('#')));
            }
            if (nextDirty.isEmpty()) break;
            if (!hasSafeCandidate(target, checkMethods, mayTypes, classes, instantiated,
                    dispatchCache, cfgs, mayFields, mayParams)) return;
            dirty = nextDirty;
        }
        emitDeadGuards(target, checkMethods, mayTypes, classes, instantiated, dispatchCache,
                cfgs, mayFields, mayParams, out);
    }

    private static boolean hasSafeCandidate(String target, List<String> checkMethods,
            Set<String> mayTypes, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> mayFields,
            Set<String> mayParams) {
        Set<String> dummyF = new HashSet<>(), dummyP = new HashSet<>();
        for (String mkey : checkMethods) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            int n = m.insns().size();
            boolean[] hit = new boolean[n], sawMay = new boolean[n];
            if (!UnreachableArgTypeStepper.stepMethod(mkey, target, mayTypes, classes, instantiated,
                    dispatchCache, cfg, mayFields, mayParams, dummyF, dummyP, hit, sawMay)) continue;
            for (int i = 0; i + 1 < n; i++) {
                if (hit[i] && !sawMay[i] && cfg.live().get(i)) return true;
            }
        }
        return false;
    }

    private static void emitDeadGuards(String target, List<String> checkMethods,
            Set<String> mayTypes, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> mayFields,
            Set<String> mayParams, Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> dummyF = new HashSet<>(), dummyP = new HashSet<>();
        for (String mkey : checkMethods) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            int n = m.insns().size();
            boolean[] hit = new boolean[n], sawMay = new boolean[n];
            if (!UnreachableArgTypeStepper.stepMethod(mkey, target, mayTypes, classes, instantiated,
                    dispatchCache, cfg, mayFields, mayParams, dummyF, dummyP, hit, sawMay)) continue;
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i + 1 < n; i++) {
                if (!hit[i] || sawMay[i] || !cfg.live().get(i)) continue;
                UnreachableClassFile.Insn br = insns.get(i + 1);
                if ((br.op() == 153 || br.op() == 154) && !targets.contains(br.pc())) {
                    out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putIfAbsent(
                            i + 1, new UnreachableCfg.GuardReason("arg-type", target, br.op() == 153));
                }
            }
        }
    }

    private static void seedEntries(Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes, List<String> entries,
            Set<String> mayParams) {
        for (String mkey : entries) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            for (int p = 0; p < pds.size(); p++) {
                if (mayBe(pds.get(p), mayTypes, classes)) mayParams.add(mkey + "#" + p);
            }
        }
    }

    static boolean mayBe(String desc, Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (desc == null || !desc.startsWith("L")) return false;
        String name = desc.substring(1, desc.length() - 1);
        return !classes.containsKey(name) || mayTypes.contains(name);
    }
}
