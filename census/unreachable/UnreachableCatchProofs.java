import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR unthrowable {@code catch} handler proof: proves a non-finally exception handler
 * unreachable when no live instruction or reachable callee inside {@code [startPc, endPc)} can
 * throw an instance of {@code catchType}, distinguishing checked exceptions from JVM implicit
 * runtime exceptions and never pruning {@code Throwable} or {@code Error} handlers.
 */
final class UnreachableCatchProofs {
    private UnreachableCatchProofs() { }

    static Map<String, Set<Integer>> findDeadHandlers(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNullFields) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return Map.of();
        }
        Map<String, Integer> staticArrLens =
                UnreachableCatchHelpers.findStaticArrayLens(classes, reachable, cfgs);
        Map<String, Set<String>> classFields =
                UnreachableCatchHelpers.findClosedClassFields(classes, reachable, cfgs);
        Map<String, List<String>> dispatchCache = new HashMap<>();
        Set<String> noThrowAny = computeNoThrowAny(classes, reachable, instantiated, cfgs,
                nonNullFields, staticArrLens, classFields, dispatchCache);
        Map<String, Set<Integer>> dead = new HashMap<>();
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || m.handlers().isEmpty()
                    || UnreachableBounds.hasWide(m.insns())) continue;
            Map<Integer, int[]> loopBounds = UnreachableBitmaskArgs.findLoopBounds(m);
            for (int hi = 0; hi < m.handlers().size(); hi++) {
                UnreachableClassFile.ExEntry ex = m.handlers().get(hi);
                String ct = ex.catchType();
                if (ct == null || !UnreachableCatchHelpers.isNonErrorException(ct, classes)) continue;
                boolean checked = UnreachableCatchHelpers.isCheckedException(ct, classes);
                if (rangeCannotThrow(m, cfg, ex, ct, checked, classes, instantiated, cfgs,
                        nonNullFields, staticArrLens, classFields, loopBounds,
                        noThrowAny, dispatchCache)) {
                    dead.computeIfAbsent(mkey, k -> new LinkedHashSet<>()).add(hi);
                }
            }
        }
        return dead;
    }

    private static Set<String> computeNoThrowAny(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNullFields,
            Map<String, Integer> staticArrLens, Map<String, Set<String>> classFields,
            Map<String, List<String>> dispatchCache) {
        Set<String> noThrow = new HashSet<>();
        noThrow.add("java/lang/Object#<init>()V");
        for (int iter = 0; iter < 6; iter++) {
            boolean changed = false;
            for (String mk : reachable) {
                if (noThrow.contains(mk)) continue;
                UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(mk);
                if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
                if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT
                        | UnreachableClassFile.ACC_NATIVE)) != 0) continue;
                Map<Integer, int[]> loops = UnreachableBitmaskArgs.findLoopBounds(m);
                if (allLiveNoThrowAny(m, cfg, 0, Integer.MAX_VALUE, classes, instantiated,
                        nonNullFields, staticArrLens, classFields, loops, noThrow, dispatchCache)) {
                    noThrow.add(mk);
                    changed = true;
                }
            }
            if (!changed) break;
        }
        return noThrow;
    }

    private static boolean rangeCannotThrow(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            UnreachableClassFile.ExEntry ex, String catchType, boolean checked,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> nonNullFields,
            Map<String, Integer> staticArrLens, Map<String, Set<String>> classFields,
            Map<Integer, int[]> loopBounds, Set<String> noThrowAny,
            Map<String, List<String>> dispatchCache) {
        if (!checked) {
            return allLiveNoThrowAny(m, cfg, ex.startPc(), ex.endPc(), classes, instantiated,
                    nonNullFields, staticArrLens, classFields, loopBounds, noThrowAny, dispatchCache);
        }
        List<UnreachableClassFile.Insn> insns = m.insns();
        boolean sawLive = false;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (!cfg.live().get(i) || ins.pc() < ex.startPc() || ins.pc() >= ex.endPc()) continue;
            sawLive = true;
            int op = ins.op();
            if (op == 191) return false;
            if (op >= 182 && op <= 185 && callMayThrowChecked(ins, op, catchType, classes,
                    instantiated, cfgs, noThrowAny, dispatchCache, new HashSet<>())) return false;
        }
        return sawLive;
    }

    private static boolean allLiveNoThrowAny(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            int startPc, int endPc, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Set<String> nonNullFields, Map<String, Integer> staticArrLens,
            Map<String, Set<String>> classFields, Map<Integer, int[]> loopBounds,
            Set<String> noThrowAny, Map<String, List<String>> dispatchCache) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        boolean saw = false;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (!cfg.live().get(i) || ins.pc() < startPc || ins.pc() >= endPc) continue;
            saw = true;
            if (!insnNoThrowAny(insns, i, targets, classes, instantiated, nonNullFields,
                    staticArrLens, classFields, loopBounds, noThrowAny, dispatchCache)) return false;
        }
        return saw;
    }

    private static boolean insnNoThrowAny(List<UnreachableClassFile.Insn> insns, int i,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Set<String> nonNullFields, Map<String, Integer> staticArrLens,
            Map<String, Set<String>> classFields, Map<Integer, int[]> loopBounds,
            Set<String> noThrowAny, Map<String, List<String>> dispatchCache) {
        UnreachableClassFile.Insn ins = insns.get(i);
        int op = ins.op();
        if (op <= 45 || (op >= 54 && op <= 78) || (op >= 87 && op <= 107) || op == 110 || op == 111
                || (op >= 114 && op <= 179) || op == 187 || op == 193 || (op >= 198 && op <= 200)) {
            return true;
        }
        if ((op == 188 || op == 189) && i > 0 && !targets.contains(ins.pc())) {
            Integer len = UnreachableHierarchy.intConstOf(insns.get(i - 1));
            return len != null && len >= 0;
        }
        if (op == 180) {
            return i > 0 && !targets.contains(ins.pc()) && insns.get(i - 1).op() == 42;
        }
        if (op == 181) return UnreachableNonNullInit.isThisPutField(insns, i, targets);
        if ((op >= 46 && op <= 53) || (op >= 79 && op <= 86)) {
            return UnreachableCatchHelpers.isSafeArrayOp(
                    insns, i, op, targets, classes, staticArrLens, loopBounds);
        }
        if (op == 192) {
            return UnreachableCatchHelpers.isSafeCheckcastAfterNewInstance(
                    insns, i, classes, classFields);
        }
        if (op >= 182 && op <= 185) {
            return UnreachableCatchHelpers.isSafeCallAny(insns, i, op, targets, classes,
                    instantiated, nonNullFields, classFields, noThrowAny, dispatchCache);
        }
        return false;
    }

    private static boolean callMayThrowChecked(UnreachableClassFile.Insn ins, int op,
            String catchType, Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> noThrowAny,
            Map<String, List<String>> dispatchCache, Set<String> visiting) {
        if (!classes.containsKey(ins.owner())) {
            return UnreachableCatchHelpers.externalMayThrowChecked(
                    ins.owner(), ins.name(), ins.desc(), catchType);
        }
        List<String> callees = UnreachableNonNullProofs.resolveTargets(
                ins, op, classes, instantiated, dispatchCache);
        if (callees.isEmpty()) return true;
        for (String tk : callees) {
            if (noThrowAny.contains(tk) || !visiting.add(tk)) continue;
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(tk, classes);
            UnreachableCfg.CfgResult ccfg = cfgs.get(tk);
            if (cm == null || ccfg == null || (cm.access() & (UnreachableClassFile.ACC_ABSTRACT
                    | UnreachableClassFile.ACC_NATIVE)) != 0) return true;
            for (int j = 0; j < cm.insns().size(); j++) {
                if (!ccfg.live().get(j)) continue;
                UnreachableClassFile.Insn ci = cm.insns().get(j);
                if (isCaughtInMethod(cm, ci.pc(), catchType, classes)) continue;
                if (ci.op() == 191 && mayAthrowType(cm.insns(), j, catchType, classes)) return true;
                if (ci.op() >= 182 && ci.op() <= 185 && callMayThrowChecked(ci, ci.op(), catchType,
                        classes, instantiated, cfgs, noThrowAny, dispatchCache, visiting)) return true;
            }
        }
        return false;
    }

    private static boolean isCaughtInMethod(UnreachableClassFile.Mth cm, int pc, String catchType,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.ExEntry h : cm.handlers()) {
            if (pc >= h.startPc() && pc < h.endPc() && h.catchType() != null
                    && catchesAll(h.catchType(), catchType, classes)) {
                return true;
            }
        }
        return false;
    }

    private static boolean mayAthrowType(List<UnreachableClassFile.Insn> insns, int i,
            String catchType, Map<String, UnreachableClassFile.Cls> classes) {
        if (i > 0 && insns.get(i - 1).op() == 183 && "<init>".equals(insns.get(i - 1).name())) {
            String thrown = insns.get(i - 1).owner();
            if (!catchesAll(catchType, thrown, classes)
                    && !catchesAll(thrown, catchType, classes)) return false;
        }
        return true;
    }

    private static boolean catchesAll(String handlerType, String thrownType,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (handlerType.equals(thrownType) || "java/lang/Throwable".equals(handlerType)) return true;
        if (classes.containsKey(thrownType) && UnreachableHierarchy.isSubtype(thrownType, handlerType, classes)) {
            return true;
        }
        try {
            ClassLoader cl = UnreachableCatchProofs.class.getClassLoader();
            Class<?> h = Class.forName(handlerType.replace('/', '.'), false, cl);
            Class<?> t = Class.forName(thrownType.replace('/', '.'), false, cl);
            return h.isAssignableFrom(t);
        } catch (Throwable unavailable) {
            return false;
        }
    }
}
