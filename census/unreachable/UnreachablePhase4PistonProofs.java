import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ synchronous pre-checked {@code playBlock} dispatch proof
 * ({@code canPushBlock} before {@code tryExtend} + binary event-id guard).
 */
final class UnreachablePhase4PistonProofs {
    private UnreachablePhase4PistonProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findSyncPrecheckedPlayBlock(classes, reachable, instantiated, cfgs, dispatch, out);
        UnreachablePhase4NotifyProofs.findAll(classes, reachable, cfgs, out);
    }

    private static void findSyncPrecheckedPlayBlock(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner) || !mk.endsWith(";IIIII)V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || m.insns().size() < 20) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            int cmp0 = -1, tryIdx = -1, cmp1 = -1;
            for (int i = 2; i < Math.min(75, insns.size()); i++) {
                if (!cfg.live().get(i)) continue;
                if (cmp0 < 0 && insns.get(i).op() == 154
                        && Integer.valueOf(5).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))) {
                    cmp0 = i;
                }
                if (cmp0 >= 0 && tryIdx < 0 && insns.get(i).op() == 153
                        && (insns.get(i - 1).op() == 183 || insns.get(i - 1).op() == 182)
                        && insns.get(i - 1).desc().endsWith(";IIII)Z")
                        && owner.equals(insns.get(i - 1).owner())) {
                    tryIdx = i;
                }
                if (cmp0 >= 0 && cmp1 < 0 && insns.get(i).op() == 160 && insns.get(i - 1).op() == 4
                        && Integer.valueOf(5).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 2)))) {
                    cmp1 = i;
                }
            }
            if (cmp0 < 0 || tryIdx < 0 || cmp1 < 0) continue;
            String tryMk = owner + "#" + insns.get(tryIdx - 1).name() + insns.get(tryIdx - 1).desc();
            UnreachableClassFile.Mth tryM = UnreachableFreshInstanceProofs.methodOf(tryMk, classes);
            UnreachableCfg.CfgResult tryCfg = cfgs.get(tryMk);
            if (tryM == null || tryCfg == null || (tryM.access() & 2) == 0) continue;
            String preMk = verifyAllPlayBlockEventsAndPrecheck(
                    owner, mk, classes, reachable, instantiated, cfgs, dispatch);
            if (preMk == null) continue;
            out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(cmp1,
                    new UnreachableCfg.GuardReason("playblock-event-enum", "event in {0,1}", false));
            UnreachableClassFile.Mth preM = UnreachableFreshInstanceProofs.methodOf(preMk, classes);
            if (preM != null && matchLoopPrecheckGuards(tryMk, tryM, tryCfg, preM, out)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(tryIdx,
                        new UnreachableCfg.GuardReason("canpush-before-extend", preMk + "=>true", false));
            }
        }
    }

    private static String verifyAllPlayBlockEventsAndPrecheck(String owner, String playMk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String playSig = playMk.substring(playMk.indexOf('#') + 1);
        Set<String> dispatchers = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if (ins.op() >= 182 && ins.op() <= 185 && playSig.equals(ins.name() + ins.desc())
                        && UnreachableNonNullProofs.resolveTargets(
                                ins, ins.op(), classes, instantiated, dispatch).contains(playMk)) {
                    dispatchers.add(ck);
                }
            }
        }
        if (dispatchers.size() != 1) return null;
        String dispMk = dispatchers.iterator().next();
        String dispSig = dispMk.substring(dispMk.indexOf('#') + 1);
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null || !dispSig.equals(cm.sig())) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if (cfg.live().get(i) && ins.op() == 183 && dispSig.equals(ins.name() + ins.desc())
                        && dispMk.equals(UnreachableHierarchy.resolveMethod(ins.owner(), dispSig, classes))) {
                    dispatchers.add(ck);
                }
            }
        }
        String preMk = null;
        int ownerCalls = 0;
        for (String ck : reachable) {
            String cOwner = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !dispSig.equals(ins.name() + ins.desc())) continue;
                List<String> targets = UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch);
                boolean hitsDisp = false;
                for (String t : targets) if (dispatchers.contains(t)) { hitsDisp = true; break; }
                if (!hitsDisp || (ins.op() == 183 && dispatchers.contains(ck))) continue;
                if (!cOwner.equals(owner)) {
                    if (!isDisjointTileEntityCaller(cOwner, owner, classes, reachable, cfgs)) return null;
                    continue;
                }
                ownerCalls++;
                Integer ev = i >= 2 ? UnreachableHierarchy.intConstOf(insns.get(i - 2)) : null;
                if (ev == null || (ev != 0 && ev != 1)) return null;
                if (ev == 0) {
                    String found = findPrecheckBefore(insns, i, owner);
                    if (found == null || (preMk != null && !preMk.equals(found))) return null;
                    preMk = found;
                }
            }
        }
        return ownerCalls > 0 ? preMk : null;
    }

    private static boolean isDisjointTileEntityCaller(String cOwner, String blockOwner,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (UnreachableHierarchy.isSubtype(cOwner, blockOwner, classes)) return false;
        int allocators = 0;
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                if (cfg.live().get(i) && m.insns().get(i).op() == 187
                        && cOwner.equals(m.insns().get(i).owner())) {
                    if (UnreachableHierarchy.isSubtype(mk.substring(0, mk.indexOf('#')), blockOwner, classes)) {
                        return false;
                    }
                    allocators++;
                }
            }
        }
        return allocators > 0;
    }

    private static String findPrecheckBefore(List<UnreachableClassFile.Insn> insns, int callIdx,
            String owner) {
        int callPc = insns.get(callIdx).pc();
        for (int j = callIdx - 1; j >= Math.max(1, callIdx - 22); j--) {
            if (insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > callPc
                    && insns.get(j - 1).op() == 184 && owner.equals(insns.get(j - 1).owner())
                    && insns.get(j - 1).desc().endsWith(";IIII)Z")) {
                return owner + "#" + insns.get(j - 1).name() + insns.get(j - 1).desc();
            }
        }
        return null;
    }

    private static boolean matchLoopPrecheckGuards(String tryMk, UnreachableClassFile.Mth tryM,
            UnreachableCfg.CfgResult tryCfg, UnreachableClassFile.Mth preM,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> ti = tryM.insns(), pi = preM.insns();
        boolean preHasY = false, preHasPush = false, preHas12 = false;
        for (int i = 2; i < pi.size(); i++) {
            if (pi.get(i).op() != 172 || pi.get(i - 1).op() != 3) continue;
            int g = i - 2;
            if (pi.get(g).op() == 161 && g >= 3 && pi.get(g - 3).op() == 158) preHasY = true;
            if (pi.get(g).op() == 154 && g >= 1 && pi.get(g - 1).op() == 184) preHasPush = true;
            if (pi.get(g).op() == 160 && g >= 1
                    && Integer.valueOf(12).equals(UnreachableHierarchy.intConstOf(pi.get(g - 1)))) {
                preHas12 = true;
            }
        }
        if (!preHasY || !preHasPush || !preHas12) return false;
        int matched = 0;
        for (int i = 2; i < ti.size(); i++) {
            if (ti.get(i).op() != 172 || ti.get(i - 1).op() != 3) continue;
            int g1 = i - 2;
            if (!tryCfg.live().get(g1)) continue;
            int op = ti.get(g1).op();
            if (op == 161 && g1 >= 3 && ti.get(g1 - 3).op() == 158) {
                out.computeIfAbsent(tryMk, k -> new LinkedHashMap<>()).putIfAbsent(g1 - 3,
                        new UnreachableCfg.GuardReason("canpush-before-extend", "y>0", false));
                out.computeIfAbsent(tryMk, k -> new LinkedHashMap<>()).putIfAbsent(g1,
                        new UnreachableCfg.GuardReason("canpush-before-extend", "y<127", true));
                matched += 2;
            } else if ((op == 154 && ti.get(g1 - 1).op() == 184)
                    || (op == 160 && Integer.valueOf(12).equals(
                            UnreachableHierarchy.intConstOf(ti.get(g1 - 1))))) {
                out.computeIfAbsent(tryMk, k -> new LinkedHashMap<>()).putIfAbsent(g1,
                        new UnreachableCfg.GuardReason("canpush-before-extend", "prechecked", true));
                matched++;
            }
        }
        return matched >= 4;
    }
}
