import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 table-gated {@code tickOnLoad} dispatch narrowing, plus delegation to
 * {@code forAll}-to-{@code forEach} proofs.
 */
final class UnreachablePhase4TickProofs {
    private UnreachablePhase4TickProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findTableGatedTickNarrowing(classes, reachable, cfgs, out);
        UnreachablePhase4ForAllProofs.findForAllToForEachGuard(
                classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findTableGatedTickNarrowing(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> staticTypes = UnreachablePhase4Postcond.findStaticFieldConcreteTypes(
                classes, reachable, cfgs);
        for (String mk : reachable) {
            if (!mk.endsWith("IIILjava/util/Random;)V")) continue;
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            Set<String> ownerStatics = new HashSet<>();
            for (Map.Entry<String, String> e : staticTypes.entrySet()) {
                if (owner.equals(e.getValue())) ownerStatics.add(e.getKey());
            }
            if (ownerStatics.size() < 2) continue;
            Set<String> active = findActiveTickInstances(owner, ownerStatics, classes, reachable, cfgs);
            if (active == null || active.size() != 1) continue;
            String only = active.iterator().next();
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < Math.min(20, insns.size()); i++) {
                if (!cfg.live().get(i)) continue;
                if (i >= 4 && (insns.get(i).op() == 159 || insns.get(i).op() == 160)
                        && insns.get(i - 1).op() == 180 && insns.get(i - 2).op() == 178
                        && insns.get(i - 3).op() == 180 && insns.get(i - 4).op() == 42
                        && only.equals(UnreachableHierarchy.resolveField(insns.get(i - 2).owner(),
                                insns.get(i - 2).name(), insns.get(i - 2).desc(), classes))) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason(
                                    "tick-table-single", only, insns.get(i).op() == 159));
                }
                if ((insns.get(i).op() == 165 || insns.get(i).op() == 166)
                        && insns.get(i - 1).op() == 178 && insns.get(i - 2).op() == 180
                        && insns.get(i - 3).op() == 42) {
                    String cmpMat = UnreachableHierarchy.resolveField(insns.get(i - 1).owner(),
                            insns.get(i - 1).name(), insns.get(i - 1).desc(), classes);
                    if (cmpMat != null && staticInitPassesStaticField(only, cmpMat, classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("tick-table-mat",
                                        only + ":" + cmpMat, insns.get(i).op() == 165));
                    }
                }
            }
        }
    }

    private static Set<String> findActiveTickInstances(String owner, Set<String> statics,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !owner.equals(mk.substring(0, mk.indexOf('#')))) {
                continue;
            }
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                if (insns.get(i).op() == 182 && "(IIIII)V".equals(insns.get(i).desc())
                        && insns.get(i - 2).op() == 180 && insns.get(i - 3).op() == 42) return null;
            }
        }
        Set<String> active = new HashSet<>();
        for (String sfk : statics) if (instanceEnablesTick(sfk, owner, classes)) active.add(sfk);
        return active;
    }

    private static boolean instanceEnablesTick(String sfk, String owner,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Cls cls = classes.get(owner);
        if (cls == null) return true;
        for (UnreachableClassFile.Mth c : cls.methods()) {
            if (!"<init>".equals(c.name())) continue;
            List<UnreachableClassFile.Insn> insns = c.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (insns.get(i).op() != 182 || insns.get(i - 1).op() != 4) continue;
                String d = insns.get(i).desc();
                if (!d.startsWith("(Z)L") && !"(Z)V".equals(d)) continue;
                for (int j = i - 1; j >= Math.max(1, i - 6); j--) {
                    if (insns.get(j).op() == 153) {
                        Integer sl = UnreachableHierarchy.intLoadSlot(insns.get(j - 1));
                        if (sl != null) return staticInitPassesConst1(sfk, c, sl, classes);
                    }
                    if (insns.get(j).op() == 166 && insns.get(j - 1).op() == 178) {
                        String reqMat = UnreachableHierarchy.resolveField(insns.get(j - 1).owner(),
                                insns.get(j - 1).name(), insns.get(j - 1).desc(), classes);
                        if (reqMat != null) return staticInitPassesStaticField(sfk, reqMat, classes);
                    }
                }
            }
        }
        return true;
    }

    private static boolean staticInitPassesConst1(String sfk, UnreachableClassFile.Mth ctor,
            int slot, Map<String, UnreachableClassFile.Cls> classes) {
        String base = sfk.substring(0, sfk.indexOf('#'));
        String fname = sfk.substring(sfk.indexOf('#') + 1, sfk.indexOf(':'));
        UnreachableClassFile.Mth cl = UnreachableFreshInstanceProofs.methodOf(
                base + "#<clinit>()V", classes);
        if (cl == null) return true;
        List<UnreachableClassFile.Insn> insns = cl.insns();
        for (int i = 2; i < insns.size(); i++) {
            if (insns.get(i).op() == 179 && fname.equals(insns.get(i).name())) {
                for (int j = i - 1; j >= Math.max(0, i - 14); j--) {
                    if (insns.get(j).op() == 183 && "<init>".equals(insns.get(j).name())
                            && ctor.desc().equals(insns.get(j).desc())) {
                        List<String> pds = UnreachableRefFieldProofs.paramDescs(ctor.desc());
                        int argIdx = paramIdxOfSlot(ctor, slot);
                        int pos = argIdx >= 0 ? UnreachableClosedTypeOps.locateArgOrRecv(
                                insns, j, argIdx, pds.size(), Set.of()) : -1;
                        Integer cv = pos >= 0 ? UnreachableHierarchy.intConstOf(insns.get(pos)) : null;
                        return cv == null || cv != 0;
                    }
                }
            }
        }
        return true;
    }

    private static boolean staticInitPassesStaticField(String sfk, String reqStatic,
            Map<String, UnreachableClassFile.Cls> classes) {
        String base = sfk.substring(0, sfk.indexOf('#'));
        String fname = sfk.substring(sfk.indexOf('#') + 1, sfk.indexOf(':'));
        UnreachableClassFile.Mth cl = UnreachableFreshInstanceProofs.methodOf(
                base + "#<clinit>()V", classes);
        if (cl == null) return false;
        List<UnreachableClassFile.Insn> insns = cl.insns();
        for (int i = 2; i < insns.size(); i++) {
            if (insns.get(i).op() == 179 && fname.equals(insns.get(i).name())) {
                for (int j = i - 1; j >= Math.max(0, i - 14); j--) {
                    if (insns.get(j).op() == 179) break;
                    if (insns.get(j).op() == 178 && reqStatic.equals(
                            UnreachableHierarchy.resolveField(insns.get(j).owner(),
                                    insns.get(j).name(), insns.get(j).desc(), classes))) return true;
                }
            }
        }
        return false;
    }

    private static int paramIdxOfSlot(UnreachableClassFile.Mth m, int slot) {
        int cur = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (cur == slot) return p;
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return -1;
    }
}
