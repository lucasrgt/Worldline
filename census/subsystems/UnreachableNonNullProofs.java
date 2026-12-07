import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR non-null dataflow analysis: proves reference fields, parameters, and return
 * values never {@code null} across constructors, factory post-inits, null-dereference refinements,
 * and call chains, eliminating impossible {@code == null}/{@code != null} branch guards.
 */
final class UnreachableNonNullProofs {
    private static final Set<String> NONNULL_EXT = Set.of(
            "java/lang/StringBuilder#toString()Ljava/lang/String;",
            "java/lang/StringBuffer#toString()Ljava/lang/String;",
            "java/lang/Object#getClass()Ljava/lang/Class;",
            "java/lang/Byte#valueOf(B)Ljava/lang/Byte;",
            "java/lang/Short#valueOf(S)Ljava/lang/Short;",
            "java/lang/Integer#valueOf(I)Ljava/lang/Integer;",
            "java/lang/Long#valueOf(J)Ljava/lang/Long;",
            "java/lang/Float#valueOf(F)Ljava/lang/Float;",
            "java/lang/Double#valueOf(D)Ljava/lang/Double;",
            "java/lang/Boolean#valueOf(Z)Ljava/lang/Boolean;",
            "java/lang/Character#valueOf(C)Ljava/lang/Character;",
            "java/io/DataInput#readUTF()Ljava/lang/String;",
            "java/io/DataInputStream#readUTF()Ljava/lang/String;",
            "java/util/List#iterator()Ljava/util/Iterator;",
            "java/util/Set#iterator()Ljava/util/Iterator;",
            "java/util/Collection#iterator()Ljava/util/Iterator;",
            "java/util/Map#keySet()Ljava/util/Set;",
            "java/util/Map#values()Ljava/util/Collection;",
            "java/util/Map#entrySet()Ljava/util/Set;");

    private UnreachableNonNullProofs() { }

    static NonNullResult analyze(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Set<Integer> reflectedArities, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return NonNullResult.EMPTY;
        }
        Set<String> mayFields = UnreachableNonNullInit.findUninitRefFields(
                classes, reachable, instantiated, ldcClasses, cfgs);
        Set<String> mayParams = seedEntryParams(classes, reachable, ldcClasses, reflectedArities);
        Set<String> mayReturns = seedExternalReturns(classes, reachable);
        Map<String, Set<String>> fieldReaders = collectFieldReaders(classes, reachable);
        Map<String, List<String>> dispatchCache = new HashMap<>();
        Map<String, Set<String>> callersOf = collectCallers(classes, reachable, instantiated, dispatchCache);
        Set<String> dirty = new HashSet<>(reachable);
        for (int iter = 0; iter < 16 && !dirty.isEmpty(); iter++) {
            Set<String> nextF = new HashSet<>(), nextP = new HashSet<>(), nextR = new HashSet<>();
            for (String mkey : dirty) {
                UnreachableNonNullStepper.stepMethod(mkey, classes, instantiated, dispatchCache,
                        cfgs.get(mkey), mayFields, mayParams, mayReturns, nextF, nextP, nextR, null, null);
            }
            Set<String> nextDirty = new HashSet<>();
            for (String fk : nextF) {
                if (mayFields.add(fk)) {
                    Set<String> rs = fieldReaders.get(fk);
                    if (rs != null) nextDirty.addAll(rs);
                }
            }
            for (String pk : nextP) {
                if (mayParams.add(pk)) nextDirty.add(pk.substring(0, pk.lastIndexOf('#')));
            }
            for (String rk : nextR) {
                if (mayReturns.add(rk)) {
                    Set<String> cs = callersOf.get(rk);
                    if (cs != null) nextDirty.addAll(cs);
                }
            }
            dirty = nextDirty;
        }
        emitGuards(classes, reachable, instantiated, dispatchCache, cfgs,
                mayFields, mayParams, mayReturns, out);
        Set<String> nnFields = collectNonNullFields(classes, mayFields);
        Set<String> nnParams = collectNonNullParams(classes, reachable, mayParams);
        return new NonNullResult(nnFields, nnParams);
    }

    private static void emitGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Map<String, UnreachableCfg.CfgResult> cfgs,
            Set<String> mayFields, Set<String> mayParams, Set<String> mayReturns,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> df = new HashSet<>(), dp = new HashSet<>(), dr = new HashSet<>();
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            if (!hasLiveNullCheck(insns, cfg)) continue;
            int n = insns.size();
            boolean[] hit = new boolean[n], sawMay = new boolean[n];
            if (!UnreachableNonNullStepper.stepMethod(mkey, classes, instantiated, dispatchCache,
                    cfg, mayFields, mayParams, mayReturns, df, dp, dr, hit, sawMay)) continue;
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < n; i++) {
                if (!hit[i] || sawMay[i] || !cfg.live().get(i)) continue;
                UnreachableClassFile.Insn br = insns.get(i);
                if ((br.op() != 198 && br.op() != 199) || targets.contains(br.pc())) continue;
                String kind = "nonnull-ref", detail = "ref";
                if (i > 0 && !targets.contains(insns.get(i - 1).pc())) {
                    UnreachableClassFile.Insn prev = insns.get(i - 1);
                    if (prev.op() == 178 || prev.op() == 180) {
                        String fk = UnreachableHierarchy.resolveField(
                                prev.owner(), prev.name(), prev.desc(), classes);
                        if (fk != null && !mayFields.contains(fk)) { kind = "nonnull-field"; detail = fk; }
                    } else if (prev.op() >= 182 && prev.op() <= 185) {
                        detail = prev.owner() + "#" + prev.name() + prev.desc();
                    }
                }
                out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putIfAbsent(i,
                        new UnreachableCfg.GuardReason(kind, detail, br.op() == 199));
            }
        }
    }

    private static boolean hasLiveNullCheck(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg) {
        for (int i = 0; i < insns.size(); i++) {
            int op = insns.get(i).op();
            if ((op == 198 || op == 199) && cfg.live().get(i)) return true;
        }
        return false;
    }

    static List<String> resolveTargets(UnreachableClassFile.Insn ins, int op,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> cache) {
        String sig = ins.name() + ins.desc();
        if (op == 183 || op == 184) {
            String res = UnreachableHierarchy.resolveMethod(ins.owner(), sig, classes);
            return res == null ? List.of() : List.of(res);
        }
        String key = ins.owner() + "#" + sig;
        List<String> cached = cache.get(key);
        if (cached != null) return cached;
        Set<String> res = new LinkedHashSet<>();
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)) continue;
            String t = UnreachableHierarchy.resolveMethod(ic, sig, classes);
            if (t != null) res.add(t);
        }
        List<String> list = List.copyOf(res);
        cache.put(key, list);
        return list;
    }

    static boolean isKnownNonNullExternal(UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        String sig = ins.owner() + "#" + ins.name() + ins.desc();
        if (NONNULL_EXT.contains(sig)) return true;
        if ("java/lang/String".equals(ins.owner()) && ("valueOf".equals(ins.name())
                || "substring".equals(ins.name()) || "trim".equals(ins.name())
                || "toLowerCase".equals(ins.name()) || "toUpperCase".equals(ins.name())
                || "replace".equals(ins.name()) || "concat".equals(ins.name()))) return true;
        UnreachableClassFile.Cls c = classes.get(ins.owner());
        return c != null && (c.access() & UnreachableClassFile.ACC_ENUM) != 0
                && "values".equals(ins.name()) && ins.desc().startsWith("()[L");
    }

    private static Set<String> seedEntryParams(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, Set<Integer> reflectedArities) {
        Set<String> out = new HashSet<>();
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            boolean entry = UnreachableAnalyzer.isThirdParty(owner)
                    || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldcClasses.contains(owner)
                            && reflectedArities.contains(UnreachableHierarchy.countArgs(m.desc())))
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
            if (!entry) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            for (int p = 0; p < pds.size(); p++) {
                if (pds.get(p).startsWith("L") || pds.get(p).startsWith("[")) out.add(mkey + "#" + p);
            }
        }
        return out;
    }

    private static Set<String> seedExternalReturns(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable) {
        Set<String> out = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            String ret = m.desc().substring(m.desc().indexOf(')') + 1);
            if ((ret.startsWith("L") || ret.startsWith("["))
                    && ((m.access() & (UnreachableClassFile.ACC_ABSTRACT
                            | UnreachableClassFile.ACC_NATIVE)) != 0
                            || UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#'))))) {
                out.add(mkey);
            }
        }
        return out;
    }

    private static Map<String, Set<String>> collectFieldReaders(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Set<String>> out = new HashMap<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 178 || ins.op() == 180) {
                    String fk = UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null) out.computeIfAbsent(fk, k -> new HashSet<>()).add(mkey);
                }
            }
        }
        return out;
    }

    private static Map<String, Set<String>> collectCallers(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, List<String>> dispatchCache) {
        Map<String, Set<String>> out = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() < 182 || ins.op() > 185) continue;
                String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
                if (!ret.startsWith("L") && !ret.startsWith("[")) continue;
                for (String tk : resolveTargets(ins, ins.op(), classes, instantiated, dispatchCache)) {
                    out.computeIfAbsent(tk, k -> new HashSet<>()).add(ck);
                }
            }
        }
        return out;
    }

    private static Set<String> collectNonNullFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> mayFields) {
        Set<String> out = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Fld f : c.fields()) {
                if (f.desc().startsWith("L") || f.desc().startsWith("[")) {
                    String fk = c.name() + "#" + f.name() + ":" + f.desc();
                    if (!mayFields.contains(fk)) out.add(fk);
                }
            }
        }
        return out;
    }

    private static Set<String> collectNonNullParams(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> mayParams) {
        Set<String> out = new HashSet<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            for (int p = 0; p < pds.size(); p++) {
                if ((pds.get(p).startsWith("L") || pds.get(p).startsWith("["))
                        && !mayParams.contains(mkey + "#" + p)) {
                    out.add(mkey + "#" + p);
                }
            }
        }
        return out;
    }

    record NonNullResult(Set<String> nonNullFields, Set<String> nonNullParams) {
        static final NonNullResult EMPTY = new NonNullResult(Set.of(), Set.of());
    }
}
