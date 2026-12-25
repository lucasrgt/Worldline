import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Sound Rapid Type Analysis (RTA) with iterative CFG constant-branch pruning over closed JAR
 * bytecode. Proves dead classes, overridden-away and zero-caller methods, and provably one-sided
 * conditional branches without relying on decompiled sources or mapping tables.
 */
final class UnreachableAnalyzer {
    private UnreachableAnalyzer() { }

    static Result analyze(Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> thirdParty = new HashSet<>();
        for (String name : classes.keySet()) if (isThirdParty(name)) thirdParty.add(name);
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> factoryGuards =
                UnreachableFactoryProofs.findConstFactoryGuards(classes);
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> allGuards = factoryGuards;
        Map<String, Integer> constFields = new HashMap<>(), constParams = new HashMap<>();
        Map<String, String> fieldProofs = new HashMap<>();
        Set<String> deadTypes = new HashSet<>();
        UnreachableEscapeProofs.EscapeResult escape = UnreachableEscapeProofs.EscapeResult.EMPTY;
        UnreachableNewProofs.ExtraState extra = UnreachableNewProofs.ExtraState.EMPTY;
        State state = runRta(classes, thirdParty, constFields, deadTypes, allGuards, escape, extra);
        Set<String> prevReach = Set.of(), prevInst = Set.of();
        for (int iter = 0; iter < 8; iter++) {
            boolean graphChanged = !state.reachable.equals(prevReach) || !state.instantiated.equals(prevInst);
            prevReach = state.reachable; prevInst = state.instantiated;
            Map<String, Integer> nextConst = new HashMap<>(), nextParams = new HashMap<>();
            Map<String, String> nextProofs = new HashMap<>();
            UnreachableProofs.findConstantFields(
                    classes, state.reachable, state.cfgs, constParams, nextConst, nextProofs);
            UnreachableFieldRangeProofs.findCoinductiveZeroFields(
                    classes, state.reachable, constFields, deadTypes, allGuards, nextConst, nextProofs);
            Set<String> nextDead = new HashSet<>();
            for (UnreachableClassFile.Cls c : classes.values()) {
                if (!state.instantiated.contains(c.name()) && !UnreachableHierarchy.hasInstantiatedSubtype(
                        c.name(), state.instantiated, classes)) nextDead.add(c.name());
            }
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> nextGuards = new HashMap<>(factoryGuards);
            UnreachableMathProofs.mergeGuards(nextGuards,
                    UnreachableDoubleBounds.findConstDoubleArgGuards(classes, state.reachable, state.cfgs));
            UnreachableMathProofs.mergeGuards(nextGuards, UnreachableMathProofs.findAllInterproc(
                    classes, state.reachable, state.instantiated, state.ldcClasses,
                    state.unboundedReflection, state.cfgs, nextConst, nextDead, allGuards, nextParams));
            UnreachableClosedTypeProofs.TypeState ts = UnreachableClosedTypeProofs.analyze(
                    classes, state.reachable, state.instantiated, state.ldcClasses,
                    state.unboundedReflection, state.cfgs);
            UnreachableNewProofs.ExtraState nextExtra = UnreachableNewProofs.runAll(classes, state.reachable,
                    state.instantiated, state.ldcClasses, state.reflectedArities,
                    state.unboundedReflection, state.cfgs, ts, nextGuards);
            UnreachableEscapeProofs.EscapeResult nextEsc = UnreachableEscapeProofs.analyze(
                    classes, state.reachable, state.instantiated, state.ldcClasses,
                    state.reflectedArities, state.unboundedReflection, state.cfgs, ts, escape, graphChanged);
            if (nextConst.equals(constFields) && nextParams.equals(constParams) && nextDead.equals(deadTypes)
                    && nextGuards.equals(allGuards) && nextEsc.equals(escape) && nextExtra.equals(extra)) break;
            constFields = nextConst; constParams = nextParams; fieldProofs = nextProofs; deadTypes = nextDead;
            allGuards = nextGuards; escape = nextEsc; extra = nextExtra;
            state = runRta(classes, thirdParty, constFields, deadTypes, allGuards, escape, extra);
        }
        return collectFindings(classes, thirdParty, state, constFields, fieldProofs, deadTypes, allGuards, extra);
    }

    static boolean isThirdParty(String n) {
        return n.startsWith("com/jcraft/") || n.startsWith("paulscode/") || n.startsWith("argo/");
    }

    private static Result collectFindings(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> thirdParty, State state, Map<String, Integer> constFields,
            Map<String, String> fieldProofs, Set<String> deadTypes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> factoryGuards,
            UnreachableNewProofs.ExtraState extra) {
        Map<String, Finding> findings = new TreeMap<>();
        Map<String, String> factoryBlocked = UnreachableFactoryProofs.deadFactoryTargets(
                classes, state.cfgs, factoryGuards);
        Set<String> deadClasses = new TreeSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (thirdParty.contains(c.name()) || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            if (!isDeadClass(c, state, classes)) continue;
            deadClasses.add(c.name());
            findings.put("class\t" + c.name(), new Finding("class", c.name(),
                    UnreachableClassFile.countJaCoCoMethods(c), UnreachableClassFile.countClassBranches(c),
                    factoryBlocked.getOrDefault(c.name(), "dead-class:rta-unreachable")));
        }
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (thirdParty.contains(c.name()) || deadClasses.contains(c.name())
                    || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            boolean isEnum = (c.access() & UnreachableClassFile.ACC_ENUM) != 0;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE
                        | UnreachableClassFile.ACC_SYNTHETIC)) != 0) continue;
                if (isEnum && ("values".equals(m.name()) || "valueOf".equals(m.name()))) continue;
                String mkey = c.name() + "#" + m.sig();
                if (state.reachable.contains(mkey)) continue;
                String proof = UnreachableHierarchy.isOverriddenAway(c, m, state.instantiated, classes)
                        ? "dead-method:overridden-away" : "dead-method:rta-zero-callers";
                findings.put("method\t" + mkey, new Finding(
                        "method", mkey, 1, UnreachableClassFile.countMethodBranches(m), proof));
            }
        }
        for (String mkey : new TreeSet<>(state.reachable)) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            if (thirdParty.contains(owner) || deadClasses.contains(owner)) continue;
            UnreachableClassFile.Mth m = classes.get(owner).bySig().get(mkey.substring(mkey.indexOf('#') + 1));
            UnreachableCfg.CfgResult cfg = state.cfgs.get(mkey);
            if (m == null || cfg == null || cfg.guardReasons().isEmpty()) continue;
            Map<Integer, Integer> attributed = UnreachableCfg.attributeDeadBranches(m, cfg, classes,
                    constFields, deadTypes, factoryGuards.getOrDefault(mkey, Map.of()),
                    extra.deadHandlers().getOrDefault(mkey, Set.of()));
            for (Map.Entry<Integer, UnreachableCfg.GuardReason> ge : cfg.guardReasons().entrySet()) {
                String target = mkey + "@" + m.insns().get(ge.getKey()).pc();
                findings.put("branch\t" + target, new Finding("branch", target, 0,
                        attributed.getOrDefault(ge.getKey(), 1), ge.getValue().proof(fieldProofs)));
            }
        }
        UnreachableNewProofs.collectExtraFindings(classes, thirdParty, deadClasses, state.reachable,
                state.cfgs, constFields, deadTypes, factoryGuards, extra, findings);
        return new Result(findings, state.reachable, state.instantiated);
    }

    private static boolean isDeadClass(UnreachableClassFile.Cls c, State state,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (state.instantiated.contains(c.name()) || UnreachableHierarchy.hasInstantiatedSubtype(
                c.name(), state.instantiated, classes)) return false;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (state.reachable.contains(c.name() + "#" + m.sig())) return false;
        }
        return true;
    }

    private static State runRta(Map<String, UnreachableClassFile.Cls> classes, Set<String> thirdParty,
            Map<String, Integer> constFields, Set<String> deadTypes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> factoryGuards,
            UnreachableEscapeProofs.EscapeResult escape, UnreachableNewProofs.ExtraState extra) {
        State s = new State(escape, extra);
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (thirdParty.contains(c.name())) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc())
                        && (m.access() & UnreachableClassFile.ACC_STATIC) != 0) {
                    s.addMethod(c.name() + "#" + m.sig()); s.initClass(c.name(), classes);
                }
            }
            if (!UnreachableHierarchy.isSubtype(c.name(), "java/applet/Applet", classes)) continue;
            s.instClass(c.name(), classes);
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ("<init>".equals(m.name()) || "init".equals(m.name()) || "start".equals(m.name())
                        || "stop".equals(m.name()) || "destroy".equals(m.name())) {
                    s.addMethod(c.name() + "#" + m.sig());
                }
            }
        }
        while (!s.worklist.isEmpty()) {
            String mkey = s.worklist.poll();
            int hash = mkey.indexOf('#');
            UnreachableClassFile.Cls c = classes.get(mkey.substring(0, hash));
            UnreachableClassFile.Mth m = c == null ? null : c.bySig().get(mkey.substring(hash + 1));
            if (m == null) continue;
            UnreachableCfg.CfgResult cfg = UnreachableCfg.analyzeMethod(mkey, m, classes,
                    constFields, deadTypes, factoryGuards, extra.deadHandlers().getOrDefault(mkey, Set.of()));
            s.cfgs.put(mkey, cfg); processInsns(m, cfg, classes, s);
        }
        return s;
    }

    private static void processInsns(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, State s) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 187) s.instClass(ins.owner(), classes);
            else if (op == 178 || op == 179) s.initClass(ins.owner(), classes);
            else if (op == 184) {
                s.initClass(ins.owner(), classes);
                String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                if (res != null) s.addMethod(res);
                inspectReflection(ins, insns, i, cfg, classes, s);
            } else if (op == 183) {
                String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                if (res != null) s.addMethod(res);
            } else if (op == 182 || op == 185) {
                inspectReflection(ins, insns, i, cfg, classes, s);
                String vkey = ins.owner() + "#" + ins.name() + ins.desc();
                if (s.virtualCalls.add(vkey)) {
                    String sig = ins.name() + ins.desc();
                    for (String ic : List.copyOf(s.instantiated)) {
                        if (UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)
                                && s.allowVirtual(ic, ins.owner(), sig)) {
                            String res = UnreachableHierarchy.resolveMethod(ic, sig, classes);
                            if (res != null) s.addMethod(res);
                        }
                    }
                }
            } else if ((op == 18 || op == 19) && ins.classConst() != null) {
                if (s.ldcClasses.add(ins.classConst())) s.activateReflected(ins.classConst(), classes);
            }
        }
    }

    private static void inspectReflection(UnreachableClassFile.Insn ins,
            List<UnreachableClassFile.Insn> insns, int idx, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, State s) {
        if (!"java/lang/Class".equals(ins.owner())) return;
        if (ins.op() == 184 && "forName".equals(ins.name())) {
            String target = (idx > 0 && cfg.live().get(idx - 1) && !cfg.liveTargets().contains(ins.pc()))
                    ? insns.get(idx - 1).strConst() : null;
            if (target == null) { s.markUnboundedReflection(classes); return; }
            String internal = target.replace('.', '/');
            if (classes.containsKey(internal)) {
                s.instClass(internal, classes); s.ldcClasses.add(internal); s.activateReflected(internal, classes);
            }
        } else if ("newInstance".equals(ins.name()) && "()Ljava/lang/Object;".equals(ins.desc())) {
            s.addReflectedArity(0, classes);
        } else if (("getConstructor".equals(ins.name()) || "getDeclaredConstructor".equals(ins.name()))
                && "([Ljava/lang/Class;)Ljava/lang/reflect/Constructor;".equals(ins.desc())) {
            Integer arity = null;
            for (int j = idx - 1; j >= Math.max(1, idx - 12); j--) {
                if (insns.get(j).op() == 189 && "java/lang/Class".equals(insns.get(j).owner())) {
                    arity = UnreachableHierarchy.intConstOf(insns.get(j - 1)); break;
                }
            }
            if (arity != null) s.addReflectedArity(arity, classes); else s.markUnboundedReflection(classes);
        }
    }

    private static final class State {
        final UnreachableEscapeProofs.EscapeResult escape;
        final UnreachableNewProofs.ExtraState extra;
        final Set<String> reachable = new HashSet<>(), instantiated = new HashSet<>();
        final Set<String> initialized = new HashSet<>(), virtualCalls = new HashSet<>();
        final Set<String> ldcClasses = new HashSet<>();
        final Set<Integer> reflectedArities = new HashSet<>();
        final Map<String, UnreachableCfg.CfgResult> cfgs = new HashMap<>();
        final Deque<String> worklist = new ArrayDeque<>();
        boolean unboundedReflection;

        State(UnreachableEscapeProofs.EscapeResult e, UnreachableNewProofs.ExtraState x) { escape = e; extra = x; }
        boolean allowVirtual(String ic, String o, String sig) {
            return escape.allowVirtual(ic, o, sig) && extra.registry().allowVirtual(ic, o, sig);
        }
        void addMethod(String mkey) { if (escape.allowMethod(mkey) && reachable.add(mkey)) worklist.add(mkey); }

        void initClass(String name, Map<String, UnreachableClassFile.Cls> classes) {
            for (String cur = name; cur != null && initialized.add(cur); ) {
                UnreachableClassFile.Cls c = classes.get(cur);
                if (c == null) break;
                if (c.bySig().containsKey("<clinit>()V")) addMethod(cur + "#<clinit>()V");
                cur = c.superName();
            }
        }

        void instClass(String name, Map<String, UnreachableClassFile.Cls> classes) {
            if (!instantiated.add(name)) return;
            initClass(name, classes);
            if (!classes.containsKey(name)) return;
            for (String vc : virtualCalls) {
                int hash = vc.indexOf('#');
                String callOwner = vc.substring(0, hash), sig = vc.substring(hash + 1);
                if (UnreachableHierarchy.isSubtype(name, callOwner, classes)
                        && allowVirtual(name, callOwner, sig)) {
                    String res = UnreachableHierarchy.resolveMethod(name, sig, classes);
                    if (res != null) addMethod(res);
                }
            }
            Set<String> seen = new HashSet<>();
            for (String cur = name; cur != null && seen.add(cur); ) {
                UnreachableClassFile.Cls cc = classes.get(cur);
                if (cc == null) break;
                for (UnreachableClassFile.Mth m : cc.methods()) {
                    if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_STATIC)) == 0
                            && !"<init>".equals(m.name()) && !"<clinit>".equals(m.name())
                            && escape.allowExternal(name, m.name(), m.desc())
                            && UnreachableHierarchy.isExternalOverride(cur, m.name(), m.desc(), classes)) {
                        String res = UnreachableHierarchy.resolveMethod(name, m.sig(), classes);
                        if (res != null) addMethod(res);
                    }
                }
                cur = cc.superName();
            }
        }

        void addReflectedArity(int arity, Map<String, UnreachableClassFile.Cls> classes) {
            if (!reflectedArities.add(arity)) return;
            for (String cls : List.copyOf(ldcClasses)) activateReflected(cls, classes);
        }

        void markUnboundedReflection(Map<String, UnreachableClassFile.Cls> classes) {
            if (unboundedReflection) return;
            unboundedReflection = true;
            for (String cls : List.copyOf(ldcClasses)) activateReflected(cls, classes);
        }

        void activateReflected(String target, Map<String, UnreachableClassFile.Cls> classes) {
            UnreachableClassFile.Cls tc = classes.get(target);
            if (tc == null || (tc.access() & (UnreachableClassFile.ACC_INTERFACE
                    | UnreachableClassFile.ACC_ABSTRACT)) != 0) return;
            List<String> matching = new ArrayList<>();
            for (UnreachableClassFile.Mth m : tc.methods()) {
                if ("<init>".equals(m.name()) && (unboundedReflection
                        || reflectedArities.contains(UnreachableHierarchy.countArgs(m.desc())))) {
                    matching.add(target + "#" + m.sig());
                }
            }
            if (!matching.isEmpty()) { instClass(target, classes); for (String init : matching) addMethod(init); }
        }
    }

    record Finding(String kind, String obfTarget, int deadMethods, int deadBranches, String proof) { }
    record Result(Map<String, Finding> findings, Set<String> reachableMethods, Set<String> instantiated) { }
}
