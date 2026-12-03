import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Sound virtual-guard dispatch narrowing over closed JAR bytecode: when every caller of a
 * {@code this}-call family lies inside a virtual boolean guard {@code this.g()Z} whose concrete
 * receiver classes override {@code g()Z} to constant {@code true}/{@code false}, target methods
 * reachable only under contradictory {@code g()} values are proven dead.
 */
final class UnreachableVirtualGuardProofs {
    private static final int ALLOW_0 = 1, ALLOW_1 = 2, ALLOW_ANY = 3;

    private UnreachableVirtualGuardProofs() { }

    static Set<String> findBlocked(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated) {
        if (usesReflectiveMethodInvoke(classes, reachable)) return Set.of();
        Map<String, UnreachableCfg.CfgResult> baseCfg = new HashMap<>(reachable.size() * 2);
        Map<String, boolean[]> thisRecv = new HashMap<>(reachable.size() * 2);
        Set<String> candidates = new TreeSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            UnreachableCfg.CfgResult cfg = UnreachableCfg.analyzeMethod(
                    mk, m, classes, Map.of(), Set.of(), Map.of());
            baseCfg.put(mk, cfg);
            if (!UnreachableVirtualGuardStepper.writesLocal0(m)) {
                thisRecv.put(mk, UnreachableVirtualGuardStepper.computeThisReceivers(m));
            }
            collectGuards(m, cfg, candidates);
        }
        Set<String> blocked = new HashSet<>();
        for (String gk : candidates) {
            analyzeGuard(gk, classes, reachable, instantiated, baseCfg, thisRecv, blocked);
        }
        return blocked;
    }

    private static void collectGuards(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            Set<String> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 2; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn br = insns.get(i), inv = insns.get(i - 1), al = insns.get(i - 2);
            if ((br.op() == 153 || br.op() == 154) && inv.op() == 182 && "()Z".equals(inv.desc())
                    && UnreachableVirtualGuardStepper.isLoad0(al)
                    && !targets.contains(inv.pc()) && !targets.contains(br.pc())) {
                out.add(inv.owner() + "#" + inv.name() + "()Z");
            }
        }
    }

    private static void analyzeGuard(String gk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> baseCfg,
            Map<String, boolean[]> thisRecv, Set<String> blocked) {
        int h = gk.indexOf('#');
        String go = gk.substring(0, h), gs = gk.substring(h + 1);
        Map<String, Integer> valByInst = new HashMap<>();
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, go, classes)) continue;
            String rm = UnreachableHierarchy.resolveMethod(ic, gs, classes);
            Integer v = rm == null ? null : constBool(UnreachableFreshInstanceProofs.methodOf(rm, classes));
            if (v != null) valByInst.put(ic, v);
        }
        if (valByInst.isEmpty()) return;
        Map<String, Integer> reachMask = new HashMap<>();
        Deque<String> q = new ArrayDeque<>();
        seedRoots(go, classes, reachable, instantiated, valByInst, reachMask, q);
        Map<String, UnreachableCfg.CfgResult> c0 = new HashMap<>(), c1 = new HashMap<>();
        while (!q.isEmpty()) {
            String mk = q.poll();
            int curMask = reachMask.getOrDefault(mk, 0);
            UnreachableCfg.CfgResult cfgB = baseCfg.get(mk);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (cfgB == null || m == null) continue;
            String mo = mk.substring(0, mk.indexOf('#'));
            boolean inFam = inFamily(mo, go, classes);
            UnreachableCfg.CfgResult cfg0 = guardedCfg(mk, m, gk, 0, cfgB, classes, c0);
            UnreachableCfg.CfgResult cfg1 = guardedCfg(mk, m, gk, 1, cfgB, classes, c1);
            propagateInsns(m, inFam, thisRecv.get(mk), curMask, cfgB, cfg0, cfg1, classes,
                    reachable, instantiated, valByInst, reachMask, q);
        }
        for (String mk : reachable) if (reachMask.getOrDefault(mk, 0) == 0) blocked.add(mk);
    }

    private static void seedRoots(String go, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, Integer> valByInst,
            Map<String, Integer> reachMask, Deque<String> q) {
        for (String mk : reachable) {
            int mh = mk.indexOf('#');
            String mo = mk.substring(0, mh), ms = mk.substring(mh + 1);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            boolean inFam = inFamily(mo, go, classes);
            if (!inFam || "<clinit>()V".equals(ms) || "<init>".equals(m.name())
                    || UnreachableHierarchy.isExternalOverride(mo, m.name(), m.desc(), classes)
                    || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))) {
                addMask(mk, inFam ? externalMask(mo, ms, instantiated, valByInst, classes) : ALLOW_ANY,
                        reachable, reachMask, q);
            }
        }
    }

    private static void propagateInsns(UnreachableClassFile.Mth m, boolean inFam, boolean[] recvIsThis,
            int curMask, UnreachableCfg.CfgResult cfgB, UnreachableCfg.CfgResult cfg0,
            UnreachableCfg.CfgResult cfg1, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, Integer> valByInst,
            Map<String, Integer> reachMask, Deque<String> q) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            if (!cfgB.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            int edge = (cfg0.live().get(i) ? ALLOW_0 : 0) | (cfg1.live().get(i) ? ALLOW_1 : 0);
            if (op == 184) {
                String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                if (res != null) addMask(res, ALLOW_ANY, reachable, reachMask, q);
            } else if (op == 183) {
                String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                if (res != null) {
                    int msk = (inFam && recvIsThis != null && recvIsThis[i] && !"<init>".equals(ins.name()))
                            ? (curMask & edge) : ALLOW_ANY;
                    addMask(res, msk, reachable, reachMask, q);
                }
            } else if (op == 182 || op == 185) {
                int siteMask = (inFam && recvIsThis != null && recvIsThis[i]) ? (curMask & edge) : ALLOW_ANY;
                for (String ic : instantiated) {
                    if (!UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)) continue;
                    Integer v = valByInst.get(ic);
                    int allowed = (v == null) ? ALLOW_ANY : (v == 0 ? ALLOW_0 : ALLOW_1);
                    int pass = siteMask & allowed;
                    if (pass == 0) continue;
                    String res = UnreachableHierarchy.resolveMethod(ic, ins.name() + ins.desc(), classes);
                    if (res != null) addMask(res, pass, reachable, reachMask, q);
                }
            }
        }
    }

    private static UnreachableCfg.CfgResult guardedCfg(String mk, UnreachableClassFile.Mth m, String gk,
            int assumedVal, UnreachableCfg.CfgResult base, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cache) {
        return cache.computeIfAbsent(mk, k -> {
            Map<Integer, UnreachableCfg.GuardReason> gm = buildSelfGuardMap(m, gk, assumedVal);
            return gm.isEmpty() ? base
                    : UnreachableCfg.analyzeMethod(mk, m, classes, Map.of(), Set.of(), Map.of(mk, gm));
        });
    }

    private static boolean inFamily(String cls, String go, Map<String, UnreachableClassFile.Cls> classes) {
        return UnreachableHierarchy.isSubtype(cls, go, classes)
                || UnreachableHierarchy.isSubtype(go, cls, classes);
    }

    private static int externalMask(String mo, String ms, Set<String> instantiated,
            Map<String, Integer> valByInst, Map<String, UnreachableClassFile.Cls> classes) {
        int m = 0;
        for (String ic : instantiated) {
            if ((mo + "#" + ms).equals(UnreachableHierarchy.resolveMethod(ic, ms, classes))) {
                Integer v = valByInst.get(ic);
                m |= (v == null) ? ALLOW_ANY : (v == 0 ? ALLOW_0 : ALLOW_1);
            }
        }
        return m == 0 ? ALLOW_ANY : m;
    }

    private static void addMask(String mk, int mask, Set<String> reachable,
            Map<String, Integer> reachMask, Deque<String> q) {
        if (mask == 0 || !reachable.contains(mk)) return;
        int prev = reachMask.getOrDefault(mk, 0);
        int next = prev | mask;
        if (next != prev) { reachMask.put(mk, next); q.add(mk); }
    }

    private static Map<Integer, UnreachableCfg.GuardReason> buildSelfGuardMap(
            UnreachableClassFile.Mth m, String gk, int assumedVal) {
        int h = gk.indexOf('#');
        String go = gk.substring(0, h), gs = gk.substring(h + 1);
        Map<Integer, UnreachableCfg.GuardReason> map = new HashMap<>();
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 2; i < insns.size(); i++) {
            UnreachableClassFile.Insn br = insns.get(i), inv = insns.get(i - 1), al = insns.get(i - 2);
            if ((br.op() == 153 || br.op() == 154) && inv.op() == 182
                    && UnreachableVirtualGuardStepper.isLoad0(al)
                    && !targets.contains(inv.pc()) && !targets.contains(br.pc())
                    && go.equals(inv.owner()) && gs.equals(inv.name() + inv.desc())) {
                boolean taken = (br.op() == 153) ? (assumedVal == 0) : (assumedVal != 0);
                map.put(i, new UnreachableCfg.GuardReason("selfguard", gk, taken));
            }
        }
        return map;
    }

    private static Integer constBool(UnreachableClassFile.Mth m) {
        if (m == null) return null;
        List<UnreachableClassFile.Insn> insns = m.insns();
        return (insns.size() == 2 && insns.get(1).op() == 172)
                ? UnreachableHierarchy.intConstOf(insns.get(0)) : null;
    }

    static boolean usesReflectiveMethodInvoke(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if ("java/lang/reflect/Method".equals(ins.owner())
                        || ("java/lang/Class".equals(ins.owner())
                                && ("getMethod".equals(ins.name()) || "getDeclaredMethod".equals(ins.name())))) {
                    return true;
                }
            }
        }
        return false;
    }
}
