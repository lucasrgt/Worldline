import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR non-escaping single-use instance proof: if concrete class {@code C} never
 * escapes to any field/array, every live producer invokes {@code target} at most once per fresh
 * {@code new C}, and field {@code C.f} is initialized to 0 and only mutated inside {@code target}
 * after the {@code if (this.f != 0)} guard, then that guard is never taken.
 */
final class UnreachableFreshInstanceProofs {
    private UnreachableFreshInstanceProofs() { }

    static void findFreshSingleUseZeroGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null || hasLiveSubtype(owner, instantiated, classes)) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            if (m == null || "<init>".equals(m.name()) || "<clinit>".equals(m.name())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                UnreachableClassFile.Insn br = insns.get(i);
                if (br.op() != 154 || UnreachableBounds.anyTarget(insns, targets, i - 1, i)) continue;
                if (insns.get(i - 2).op() != 42 || insns.get(i - 1).op() != 180
                        || !"I".equals(insns.get(i - 1).desc())) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes);
                if (fk == null || !fk.startsWith(owner + "#")) continue;
                if (onlyWrittenInsideTargetAfterGuard(owner, m, i, fk, classes, reachable, cfgs)
                        && isSingleUseNonEscaping(owner, m, classes, reachable, cfgs)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i,
                            new UnreachableCfg.GuardReason("fresh-zero", fk, false));
                }
            }
        }
    }

    private static boolean hasLiveSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes)) return true;
        }
        return false;
    }

    private static boolean onlyWrittenInsideTargetAfterGuard(String owner,
            UnreachableClassFile.Mth target, int guardIdx, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String targetKey = owner + "#" + target.sig();
        for (String ck : reachable) {
            int hash = ck.indexOf('#');
            String co = ck.substring(0, hash);
            UnreachableClassFile.Mth cm = methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(insns.get(i).owner(),
                        insns.get(i).name(), insns.get(i).desc(), classes))) continue;
                if (co.equals(owner) && "<init>".equals(cm.name())) {
                    if (i == 0 || !Integer.valueOf(0).equals(
                            UnreachableHierarchy.intConstOf(insns.get(i - 1)))) return false;
                    continue;
                }
                if (ck.equals(targetKey)) {
                    if (i < guardIdx) return false;
                    continue;
                }
                if (!co.equals(owner) || !soleLiveCallerIsAfterGuard(
                        owner, cm, targetKey, guardIdx, classes, reachable, cfgs)) return false;
            }
        }
        return true;
    }

    private static boolean soleLiveCallerIsAfterGuard(String owner, UnreachableClassFile.Mth helper,
            String targetKey, int guardIdx, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        int calls = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !helper.name().equals(ins.name())
                        || !helper.desc().equals(ins.desc())
                        || !UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)) continue;
                if (!ck.equals(targetKey) || i <= guardIdx) return false;
                calls++;
            }
        }
        return calls > 0;
    }

    private static boolean isSingleUseNonEscaping(String owner, UnreachableClassFile.Mth target,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> factories = new HashSet<>();
        int allocSites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() == 179 || ins.op() == 181) && ins.desc().startsWith("L")) {
                    String ft = ins.desc().substring(1, ins.desc().length() - 1);
                    if (UnreachableHierarchy.isSubtype(owner, ft, classes)
                            && !"java/lang/Object".equals(ft)) return false;
                }
                if (ins.op() != 187 || !owner.equals(ins.owner())) continue;
                allocSites++;
                if (cm.desc().endsWith(")L" + classes.get(owner).superName() + ";")
                        || cm.desc().endsWith(")L" + owner + ";")) {
                    factories.add(ck);
                } else if (!localUsedOnceStraightLine(cm, i, owner, target, classes)) {
                    return false;
                }
            }
        }
        if (allocSites == 0) return false;
        for (String fk : factories) {
            int hash = fk.indexOf('#');
            String fo = fk.substring(0, hash);
            UnreachableClassFile.Mth fm = methodOf(fk, classes);
            for (String ck : reachable) {
                UnreachableClassFile.Mth cm = methodOf(ck, classes);
                UnreachableCfg.CfgResult cfg = cfgs.get(ck);
                if (cm == null || cfg == null) continue;
                List<UnreachableClassFile.Insn> insns = cm.insns();
                for (int i = 0; i < insns.size(); i++) {
                    if (!cfg.live().get(i)) continue;
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if ((ins.op() == 182 || ins.op() == 183 || ins.op() == 184)
                            && fm.name().equals(ins.name()) && fm.desc().equals(ins.desc())
                            && (UnreachableHierarchy.isSubtype(fo, ins.owner(), classes)
                                    || UnreachableHierarchy.isSubtype(ins.owner(), fo, classes))) {
                        if (!localUsedOnceStraightLine(cm, i, owner, target, classes)) return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean localUsedOnceStraightLine(UnreachableClassFile.Mth cm, int producerIdx,
            String owner, UnreachableClassFile.Mth target,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        Integer slot = null;
        int storeIdx = -1;
        for (int j = producerIdx + 1; j < Math.min(insns.size(), producerIdx + 6); j++) {
            Integer st = astoreSlot(insns.get(j));
            if (st != null) { slot = st; storeIdx = j; break; }
            if (insns.get(j).op() == 167 && j + 1 < insns.size()) {
                int tgt = insns.get(j).branchTargets()[0];
                for (int k = j + 1; k < insns.size(); k++) {
                    if (insns.get(k).pc() == tgt) {
                        Integer st2 = astoreSlot(insns.get(k));
                        if (st2 != null) { slot = st2; storeIdx = k; }
                        break;
                    }
                }
                break;
            }
        }
        if (slot == null) return false;
        int targetCalls = 0;
        for (int j = storeIdx + 1; j < insns.size(); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (slot.equals(astoreSlot(ins))) break;
            if (ins.op() == 176 || ins.op() == 83 || ins.op() == 181 || ins.op() == 179) {
                if (j > 0 && slot.equals(aloadSlot(insns.get(j - 1)))) return false;
            }
            if ((ins.op() == 182 || ins.op() == 183) && target.name().equals(ins.name())
                    && target.desc().equals(ins.desc())
                    && UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)) targetCalls++;
            if (ins.branchTargets() != null) {
                int prodPc = insns.get(producerIdx).pc(), stPc = insns.get(storeIdx).pc();
                for (int tpc : ins.branchTargets()) {
                    if (tpc < ins.pc() && tpc > prodPc && tpc <= stPc) return false;
                }
            }
        }
        return targetCalls <= 1;
    }

    static UnreachableClassFile.Mth methodOf(String mkey,
            Map<String, UnreachableClassFile.Cls> classes) {
        int h = mkey.indexOf('#');
        UnreachableClassFile.Cls c = classes.get(mkey.substring(0, h));
        return c == null ? null : c.bySig().get(mkey.substring(h + 1));
    }

    static Integer aloadSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 25) return ins.intVal();
        return (ins.op() >= 42 && ins.op() <= 45) ? ins.op() - 42 : null;
    }

    static Integer astoreSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 58) return ins.intVal();
        return (ins.op() >= 75 && ins.op() <= 78) ? ins.op() - 75 : null;
    }
}
