import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Companion-class discovery and call-site receiver narrowing for {@link UnreachableCorrelatedFieldProofs}. */
final class UnreachableCorrelatedFieldOps {
    private UnreachableCorrelatedFieldOps() { }

    static Map<String, Set<String>> findHostCompGetters(UnreachableCorrelatedFieldProofs.Pair pair,
            Set<String> compFks, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated) {
        Map<String, Set<String>> out = new HashMap<>();
        UnreachableClassFile.Cls hc = classes.get(pair.host());
        if (hc == null) return out;
        for (UnreachableClassFile.Mth m : hc.methods()) {
            if (!m.desc().startsWith("()L")) continue;
            String retFk = matchGetterField(m, pair.pField(), compFks, classes);
            if (retFk == null) continue;
            boolean ok = true;
            for (String ic : instantiated) {
                if (!UnreachableHierarchy.isSubtype(ic, pair.host(), classes)) continue;
                String res = UnreachableHierarchy.resolveMethod(ic, m.sig(), classes);
                UnreachableClassFile.Mth om = res != null
                        ? UnreachableFreshInstanceProofs.methodOf(res, classes) : null;
                if (om == null || !retFk.equals(matchGetterField(om, pair.pField(), compFks, classes))) {
                    ok = false; break;
                }
            }
            if (ok) out.computeIfAbsent(retFk, k -> new HashSet<>()).add(m.sig());
        }
        return out;
    }

    private static String matchGetterField(UnreachableClassFile.Mth m, String pField,
            Set<String> compFks, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() != 4 || insns.get(0).op() != 42 || insns.get(1).op() != 180
                || insns.get(2).op() != 180 || insns.get(3).op() != 176) return null;
        String f1 = UnreachableHierarchy.resolveField(
                insns.get(1).owner(), insns.get(1).name(), insns.get(1).desc(), classes);
        String f2 = UnreachableHierarchy.resolveField(
                insns.get(2).owner(), insns.get(2).name(), insns.get(2).desc(), classes);
        return pField.equals(f1) && compFks.contains(f2) ? f2 : null;
    }

    static Map<String, Set<String>> findCompanionProviders(UnreachableCorrelatedFieldProofs.Pair pair,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<UnreachableCorrelatedFieldProofs.WriteSite>> writes,
            Map<String, Set<String>> recvTypes) {
        Map<String, Set<String>> out = new HashMap<>();
        for (String k : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(k) || ldcClasses.contains(k)) continue;
            if (hasStrictLiveSubtype(k, instantiated, classes)) continue;
            UnreachableClassFile.Cls kc = classes.get(k);
            if (kc == null) continue;
            for (UnreachableClassFile.Fld f : kc.fields()) {
                if (!("L" + pair.host() + ";").equals(f.desc())) continue;
                String fk = k + "#" + f.name() + ":" + f.desc();
                List<UnreachableCorrelatedFieldProofs.WriteSite> ws = writes.getOrDefault(fk, List.of());
                if (ws.size() != 1 || !ws.get(0).mk().startsWith(k + "#<init>(")) continue;
                Integer pIdx = ctorParamIndexOfWrite(ws.get(0).mk(), ws.get(0).idx(), classes);
                if (pIdx == null) continue;
                Set<String> provs = collectCompanionCtorProviders(
                        k, ws.get(0).mk(), pIdx, pair, classes, reachable, cfgs, recvTypes);
                if (provs != null && !provs.isEmpty()) out.put(k + "|" + fk, provs);
            }
        }
        return out;
    }

    private static boolean hasStrictLiveSubtype(String base, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(base) && UnreachableHierarchy.isSubtype(ic, base, classes)) return true;
        }
        return false;
    }

    private static Integer ctorParamIndexOfWrite(String ctorMk, int putIdx,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ctorMk, classes);
        if (m == null || putIdx < 2) return null;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (UnreachableBounds.anyTarget(insns, targets, putIdx - 1, putIdx)
                || insns.get(putIdx - 2).op() != 42) return null;
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(putIdx - 1));
        if (slot == null || slot < 1) return null;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        int cur = 1;
        for (int p = 0; p < pds.size(); p++) {
            if (cur == slot) return p;
            cur += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        return null;
    }

    private static Set<String> collectCompanionCtorProviders(String k, String ctorMk, int pIdx,
            UnreachableCorrelatedFieldProofs.Pair pair, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Set<String>> recvTypes) {
        String ctorDesc = ctorMk.substring(ctorMk.indexOf('('));
        int arity = UnreachableRefFieldProofs.paramDescs(ctorDesc).size();
        Set<String> provs = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = null;
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 183 || !"<init>".equals(ins.name()) || !k.equals(ins.owner())) continue;
                if (!ctorDesc.equals(ins.desc())) return null;
                Set<String> subs = recvTypes.get(ck);
                if (subs == null || subs.isEmpty()) return null;
                if (targets == null) targets = UnreachableHierarchy.allBranchTargets(cm);
                int argPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, pIdx, arity, targets);
                if (argPos < 1 || targets.contains(insns.get(argPos).pc())
                        || insns.get(argPos - 1).op() != 42 || insns.get(argPos).op() != 180) return null;
                UnreachableClassFile.Insn gf = insns.get(argPos);
                if (!pair.backField().equals(UnreachableHierarchy.resolveField(
                        gf.owner(), gf.name(), gf.desc(), classes))) return null;
                for (String sub : subs) {
                    if (!UnreachableHierarchy.isSubtype(sub, pair.prov(), classes)) return null;
                    provs.add(sub);
                }
            }
        }
        return provs;
    }

    static void narrowCompanionCalls(String key, Set<String> provs,
            UnreachableCorrelatedFieldProofs.Pair pair, Map<String, Map<String, Set<String>>> compTypes,
            Map<String, Set<String>> compGetters, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, Set<String>>> out) {
        int bar = key.indexOf('|');
        String k = key.substring(0, bar), hostFk = key.substring(bar + 1);
        for (String mk : reachable) {
            if (!mk.startsWith(k + "#")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 182 && ins.op() != 185) continue;
                int arity = UnreachableRefFieldProofs.paramDescs(ins.desc()).size();
                int rPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, i, -1, arity, targets);
                String compFk = matchCompReceiver(insns, rPos, targets, hostFk, pair, compGetters, classes);
                if (compFk == null) continue;
                Map<String, Set<String>> perSub = compTypes.get(compFk);
                if (perSub == null) continue;
                Set<String> allowed = new HashSet<>();
                for (String sub : provs) {
                    for (String ty : perSub.getOrDefault(sub, Set.of())) {
                        if (instantiated.contains(ty)
                                && UnreachableHierarchy.isSubtype(ty, ins.owner(), classes)) {
                            allowed.add(ty);
                        }
                    }
                }
                out.computeIfAbsent(mk, x -> new HashMap<>()).put(i, allowed);
            }
        }
    }

    private static String matchCompReceiver(List<UnreachableClassFile.Insn> insns, int rPos,
            Set<Integer> targets, String hostFk, UnreachableCorrelatedFieldProofs.Pair pair,
            Map<String, Set<String>> compGetters, Map<String, UnreachableClassFile.Cls> classes) {
        if (rPos < 2) return null;
        UnreachableClassFile.Insn last = insns.get(rPos);
        if (last.op() == 182 && !UnreachableBounds.anyTarget(insns, targets, rPos - 1, rPos)
                && insns.get(rPos - 2).op() == 42 && insns.get(rPos - 1).op() == 180) {
            UnreachableClassFile.Insn gf = insns.get(rPos - 1);
            if (!hostFk.equals(UnreachableHierarchy.resolveField(
                    gf.owner(), gf.name(), gf.desc(), classes))) return null;
            String sig = last.name() + last.desc();
            for (Map.Entry<String, Set<String>> ge : compGetters.entrySet()) {
                if (ge.getValue().contains(sig)) return ge.getKey();
            }
        } else if (last.op() == 180 && rPos >= 3
                && !UnreachableBounds.anyTarget(insns, targets, rPos - 2, rPos)
                && insns.get(rPos - 3).op() == 42 && insns.get(rPos - 2).op() == 180
                && insns.get(rPos - 1).op() == 180) {
            String f0 = UnreachableHierarchy.resolveField(
                    insns.get(rPos - 2).owner(), insns.get(rPos - 2).name(),
                    insns.get(rPos - 2).desc(), classes);
            String f1 = UnreachableHierarchy.resolveField(
                    insns.get(rPos - 1).owner(), insns.get(rPos - 1).name(),
                    insns.get(rPos - 1).desc(), classes);
            if (hostFk.equals(f0) && pair.pField().equals(f1)) {
                return UnreachableHierarchy.resolveField(
                        last.owner(), last.name(), last.desc(), classes);
            }
        }
        return null;
    }
}
