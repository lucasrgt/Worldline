import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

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
        Set<String> candidates = collectCandidates(classes, reachable, cfgs, deadTypes);
        for (String target : candidates) {
            analyzeTarget(target, classes, reachable, instantiated, ldcClasses, cfgs, out);
        }
    }

    private static Set<String> collectCandidates(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> deadTypes) {
        Set<String> cands = new TreeSet<>();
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
                        && !deadTypes.contains(cls)) cands.add(cls);
            }
        }
        return cands;
    }

    private static void analyzeTarget(String target, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> mayFields = new HashSet<>(), mayParams = new HashSet<>();
        seedEntries(target, classes, reachable, ldcClasses, mayParams);
        for (int iter = 0; iter < 12; iter++) {
            Set<String> nextFields = new HashSet<>(mayFields);
            Set<String> nextParams = new HashSet<>(mayParams);
            for (String mkey : reachable) {
                UnreachableArgTypeStepper.stepMethod(mkey, target, classes, instantiated,
                        cfgs.get(mkey), mayFields, mayParams, nextFields, nextParams, null, null);
            }
            if (nextFields.equals(mayFields) && nextParams.equals(mayParams)) break;
            mayFields = nextFields;
            mayParams = nextParams;
        }
        Set<String> dummyF = new HashSet<>(), dummyP = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || !hasTargetInstanceof(m, cfg, target)) continue;
            int n = m.insns().size();
            boolean[] hit = new boolean[n], sawMay = new boolean[n];
            if (!UnreachableArgTypeStepper.stepMethod(mkey, target, classes, instantiated, cfg,
                    mayFields, mayParams, dummyF, dummyP, hit, sawMay)) continue;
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

    private static boolean hasTargetInstanceof(UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg, String target) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            if (cfg.live().get(i) && insns.get(i).op() == 193 && target.equals(insns.get(i).owner())) {
                return true;
            }
        }
        return false;
    }

    private static void seedEntries(String target, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Set<String> mayParams) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            boolean entry = ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldcClasses.contains(owner))
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
            if (!entry) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            for (int p = 0; p < pds.size(); p++) {
                if (mayBe(pds.get(p), target, classes)) mayParams.add(mkey + "#" + p);
            }
        }
    }

    static boolean mayBe(String desc, String target, Map<String, UnreachableClassFile.Cls> classes) {
        if (desc == null || !desc.startsWith("L")) return false;
        String name = desc.substring(1, desc.length() - 1);
        UnreachableClassFile.Cls c = classes.get(name);
        if (c == null || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) return true;
        return UnreachableHierarchy.isSubtype(name, target, classes)
                || UnreachableHierarchy.isSubtype(target, name, classes);
    }
}
