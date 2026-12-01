import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR constant and bounded-non-negative {@code double} field proofs, plus
 * interprocedural constant-double-argument floor-fixup proofs ({@code arg + rand * K >= 0}).
 */
final class UnreachableDoubleFieldProofs {
    private UnreachableDoubleFieldProofs() { }

    static void findDoubleFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Double> constOut, Map<String, Double> nonNegMaxOut) {
        Map<String, Set<Double>> exact = new HashMap<>();
        Map<String, Double> rngMax = new HashMap<>();
        Set<String> badExact = new HashSet<>(), badRng = new HashSet<>(), nonInit = new HashSet<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 181 || !"D".equals(ins.desc())) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), "D", classes);
                if (fk == null) continue;
                if (!owner.equals(fk.substring(0, fk.indexOf('#'))) || !"<init>".equals(m.name())) {
                    Double argC = resolveParamConstDouble(
                            owner, m, insns, i, classes, reachable, cfgs);
                    if (argC != null && Double.isFinite(argC)) {
                        exact.computeIfAbsent(fk, k -> new HashSet<>()).add(argC);
                        badRng.add(fk);
                        continue;
                    }
                    nonInit.add(fk);
                }
                Double cv = (i > 0 && cfg.live().get(i - 1) && !cfg.liveTargets().contains(ins.pc()))
                        ? UnreachableHierarchy.doubleConstOf(insns.get(i - 1)) : null;
                if (cv != null && Double.isFinite(cv)) {
                    exact.computeIfAbsent(fk, k -> new HashSet<>()).add(cv);
                } else badExact.add(fk);
                Double rMax = matchRandomNextDoubleScale(insns, i, cfg);
                if (rMax != null) rngMax.merge(fk, rMax, Math::max);
                else badRng.add(fk);
            }
        }
        for (Map.Entry<String, Set<Double>> e : exact.entrySet()) {
            String fk = e.getKey();
            if (!badExact.contains(fk) && !nonInit.contains(fk) && e.getValue().size() == 1
                    && allReachableInitsWrite(fk, classes, reachable)) {
                constOut.put(fk, e.getValue().iterator().next());
            }
        }
        for (Map.Entry<String, Double> e : rngMax.entrySet()) {
            String fk = e.getKey();
            if (!badRng.contains(fk) && !nonInit.contains(fk)
                    && allReachableInitsWrite(fk, classes, reachable)) {
                nonNegMaxOut.put(fk, e.getValue());
            }
        }
    }

    static void findNonNegFloorGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Double> nonNegBounds,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            if (m == null || !"(DDD)D".equals(m.desc())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || UnreachableBounds.hasWide(m.insns())
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            Double arg2 = uniqueConstLastDoubleArg(owner, m, classes, reachable, cfgs);
            if (arg2 == null || !Double.isFinite(arg2) || arg2 < 0.0 || arg2 > 1.0e9) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Set<Integer> nonNegDoubles = new HashSet<>();
            for (int i = 0; i + 4 < insns.size(); i++) {
                if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 4)) continue;
                if (Integer.valueOf(5).equals(UnreachableHierarchy.doubleLoadSlot(insns.get(i)))
                        && insns.get(i + 1).op() == 42 && insns.get(i + 2).op() == 180
                        && insns.get(i + 3).op() == 99) {
                    String fk = UnreachableHierarchy.resolveField(
                            insns.get(i + 2).owner(), insns.get(i + 2).name(), "D", classes);
                    Integer ds = UnreachableHierarchy.doubleStoreSlot(insns.get(i + 4));
                    Double hi = fk != null ? nonNegBounds.get(fk) : null;
                    if (ds != null && hi != null && arg2 + hi <= Integer.MAX_VALUE) {
                        nonNegDoubles.add(ds);
                    }
                }
            }
            if (nonNegDoubles.isEmpty()) continue;
            Map<Integer, Integer> dToInt = new HashMap<>();
            for (int i = 0; i + 2 < insns.size(); i++) {
                Integer ds = UnreachableHierarchy.doubleLoadSlot(insns.get(i));
                if (ds == null || !nonNegDoubles.contains(ds) || insns.get(i + 1).op() != 142) {
                    continue;
                }
                Integer is = UnreachableHierarchy.intStoreSlot(insns.get(i + 2));
                if (is != null && !UnreachableBounds.anyTarget(insns, targets, i + 1, i + 2)) {
                    dToInt.put(ds, is);
                }
            }
            for (int i = 0; i + 4 < insns.size(); i++) {
                Integer ds = UnreachableHierarchy.doubleLoadSlot(insns.get(i));
                if (ds == null || !dToInt.containsKey(ds)
                        || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 4)) continue;
                Integer is = UnreachableHierarchy.intLoadSlot(insns.get(i + 1));
                if (dToInt.get(ds).equals(is) && insns.get(i + 2).op() == 135
                        && (insns.get(i + 3).op() == 151 || insns.get(i + 3).op() == 152)
                        && insns.get(i + 4).op() == 156) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 4,
                            new UnreachableCfg.GuardReason(
                                    "double-bound", "nonneg-floor:arg2=" + arg2, true));
                }
            }
        }
    }

    private static Double resolveParamConstDouble(String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int putIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (putIdx < 1 || !"(DDD)V".equals(m.desc())) return null;
        Integer ds = UnreachableHierarchy.doubleLoadSlot(insns.get(putIdx - 1));
        if (ds == null || (ds != 1 && ds != 3 && ds != 5)) return null;
        int argIdx = (ds - 1) / 2;
        Double seen = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ci = cm.insns();
            for (int i = 3; i < ci.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = ci.get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !m.name().equals(ins.name())
                        || !m.desc().equals(ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), owner, classes)) continue;
                sites++;
                Double d0 = UnreachableHierarchy.doubleConstOf(ci.get(i - 3));
                Double d1 = UnreachableHierarchy.doubleConstOf(ci.get(i - 2));
                Double d2 = UnreachableHierarchy.doubleConstOf(ci.get(i - 1));
                if (d0 == null || d1 == null || d2 == null) return null;
                Double v = argIdx == 0 ? d0 : (argIdx == 1 ? d1 : d2);
                if (seen == null) seen = v;
                else if (Double.compare(seen, v) != 0) return null;
            }
        }
        return sites > 0 ? seen : null;
    }

    private static Double uniqueConstLastDoubleArg(String targetOwner,
            UnreachableClassFile.Mth target, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Double seen = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !target.name().equals(ins.name())
                        || !target.desc().equals(ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(targetOwner, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), targetOwner, classes)) {
                    continue;
                }
                sites++;
                if (i < 1 || targets.contains(ins.pc())) return null;
                Double v = UnreachableHierarchy.doubleConstOf(insns.get(i - 1));
                if (v == null) return null;
                if (seen == null) seen = v;
                else if (Double.compare(seen, v) != 0) return null;
            }
        }
        return sites > 0 ? seen : null;
    }

    private static Double matchRandomNextDoubleScale(List<UnreachableClassFile.Insn> insns,
            int putIdx, UnreachableCfg.CfgResult cfg) {
        if (putIdx < 3 || insns.get(putIdx - 1).op() != 107) return null;
        for (int k = putIdx - 2; k <= putIdx; k++) {
            if (!cfg.live().get(k) || cfg.liveTargets().contains(insns.get(k).pc())) return null;
        }
        Double scale = UnreachableHierarchy.doubleConstOf(insns.get(putIdx - 2));
        UnreachableClassFile.Insn call = insns.get(putIdx - 3);
        if (scale == null || !Double.isFinite(scale) || scale < 0.0 || scale > 1.0e9) return null;
        return (call.op() == 182 && "java/util/Random".equals(call.owner())
                && "nextDouble".equals(call.name()) && "()D".equals(call.desc())) ? scale : null;
    }

    private static boolean allReachableInitsWrite(String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        String decl = fk.substring(0, fk.indexOf('#'));
        UnreachableClassFile.Cls c = classes.get(decl);
        if (c == null) return false;
        int seen = 0;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (!"<init>".equals(m.name()) || !reachable.contains(decl + "#" + m.sig())) continue;
            seen++;
            if (!writesFieldBeforeBranch(decl, m, fk, classes)) return false;
        }
        return seen > 0;
    }

    private static boolean writesFieldBeforeBranch(String owner, UnreachableClassFile.Mth m,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        boolean seenSuper = false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (targets.contains(ins.pc())) return false;
            if (ins.op() == 183 && "<init>".equals(ins.name())) {
                if (!seenSuper && owner.equals(ins.owner())) return true;
                if (!seenSuper) { seenSuper = true; continue; }
            }
            if (ins.op() == 181 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return true;
            if ((ins.op() >= 153 && ins.op() <= 171) || ins.op() == 198 || ins.op() == 199
                    || ins.op() == 200) return false;
        }
        return false;
    }
}
