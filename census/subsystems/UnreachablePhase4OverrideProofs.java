import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4+++ subclass-guarded super-only override ({@code super-guarded-override}) and
 * private height-relight strict-change ({@code relight-strict-change}) proofs.
 */
final class UnreachablePhase4OverrideProofs {
    private UnreachablePhase4OverrideProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findSuperGuardedOverride(classes, reachable, instantiated, cfgs, dispatch, out);
        findRelightStrictChange(classes, reachable, cfgs, out);
        UnreachablePhase4ProviderProofs.findAll(
                classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findSuperGuardedOverride(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & 8) != 0 || m.insns().size() < 4
                    || m.insns().size() > 25
                    || !cfg.live().get(2) || m.insns().get(0).op() != 27 || m.insns().get(1).op() != 184
                    || !"(I)Z".equals(m.insns().get(1).desc())) continue;
            int brOp = m.insns().get(2).op();
            if (brOp != 153 && brOp != 154) continue;
            String predMk = UnreachableHierarchy.resolveMethod(
                    m.insns().get(1).owner(), m.insns().get(1).name() + "(I)Z", classes);
            if (predMk == null || hasInstantiatedProperSubclass(owner, instantiated, classes)) continue;
            Boolean known = allCallsFromSuperGuarded(
                    owner, mk, predMk, classes, reachable, instantiated, cfgs, dispatch);
            if (known != null) {
                boolean taken = (brOp == 153) ? !known : known;
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(2,
                        new UnreachableCfg.GuardReason("super-guarded-override", predMk + "=" + known, taken));
            }
        }
    }

    private static boolean hasInstantiatedProperSubclass(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes)) return true;
        }
        return false;
    }

    private static Boolean allCallsFromSuperGuarded(String owner, String targetMk, String predMk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        Boolean result = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 2; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                String superCls = ck.substring(0, ck.indexOf('#'));
                if (!UnreachableHierarchy.isSubtype(owner, superCls, classes) || owner.equals(superCls)) {
                    if (!receiverMayBe(insns, i, owner, ck, classes, reachable, cfgs)) continue;
                    return null;
                }
                sites++;
                Integer metaSlot = findMetaArgOfThisCall(insns, i);
                if (metaSlot == null) return null;
                Boolean guarded = checkSubclassOverrideGuard(
                        owner, superCls, cm.sig(), metaSlot, predMk, classes);
                if (guarded == null || (result != null && !result.equals(guarded))) return null;
                result = guarded;
            }
        }
        return sites > 0 ? result : null;
    }

    private static Integer findMetaArgOfThisCall(List<UnreachableClassFile.Insn> insns, int callIdx) {
        for (int j = callIdx - 1; j >= Math.max(0, callIdx - 6); j--) {
            if (insns.get(j).op() == 42 && j + 1 < callIdx) {
                return UnreachableHierarchy.intLoadSlot(insns.get(j + 1));
            }
        }
        return null;
    }

    private static boolean receiverMayBe(List<UnreachableClassFile.Insn> insns, int callIdx,
            String owner, String ck, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (callIdx < 3) return true;
        UnreachableClassFile.Insn r = insns.get(callIdx - 3);
        if (r.op() == 178) {
            String t = staticFieldAllocType(r.owner(), r.name(), r.desc(), classes);
            return t == null || owner.equals(t);
        }
        if (callIdx >= 4 && r.op() == 180 && insns.get(callIdx - 4).op() == 42) {
            String host = ck.substring(0, ck.indexOf('#'));
            String fk = UnreachableHierarchy.resolveField(r.owner(), r.name(), r.desc(), classes);
            if (fk != null && fieldOnlyFromDisjointStatic(host, fk, owner, classes, reachable, cfgs)) {
                return false;
            }
        }
        return true;
    }

    private static String staticFieldAllocType(String clsName, String fName, String fDesc,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Cls c = classes.get(clsName);
        UnreachableClassFile.Mth clinit = c == null ? null : c.bySig().get("<clinit>()V");
        if (clinit == null) return null;
        List<UnreachableClassFile.Insn> ins = clinit.insns();
        String only = null;
        for (int i = 1; i < ins.size(); i++) {
            if (ins.get(i).op() != 179 || !fName.equals(ins.get(i).name())
                    || !clsName.equals(ins.get(i).owner())) continue;
            String alloc = null;
            for (int k = i - 1; k >= Math.max(0, i - 18); k--) {
                if (ins.get(k).op() == 187) { alloc = ins.get(k).owner(); break; }
            }
            if (alloc == null || (only != null && !only.equals(alloc))) return null;
            only = alloc;
        }
        return only;
    }

    private static boolean fieldOnlyFromDisjointStatic(String host, String fk, String targetOwner,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int argSlot = -1;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ins = cm.insns();
            for (int i = 1; i < ins.size(); i++) {
                if (!cfg.live().get(i) || ins.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        ins.get(i).owner(), ins.get(i).name(), ins.get(i).desc(), classes))) continue;
                if (!"<init>".equals(cm.name()) || !host.equals(ck.substring(0, ck.indexOf('#')))) return false;
                Integer s = UnreachableFreshInstanceProofs.aloadSlot(ins.get(i - 1));
                if (s == null || (argSlot >= 0 && argSlot != s)) return false;
                argSlot = s;
            }
        }
        if (argSlot < 1) return false;
        int news = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ins = cm.insns();
            for (int i = 1; i < ins.size(); i++) {
                if (!cfg.live().get(i) || ins.get(i).op() != 183 || !host.equals(ins.get(i).owner())
                        || !"<init>".equals(ins.get(i).name())) continue;
                news++;
                if (ins.get(i - 1).op() != 178) return false;
                String t = staticFieldAllocType(
                        ins.get(i - 1).owner(), ins.get(i - 1).name(), ins.get(i - 1).desc(), classes);
                if (t == null || targetOwner.equals(t)) return false;
            }
        }
        return news > 0;
    }

    private static Boolean checkSubclassOverrideGuard(String sub, String sup, String fSig,
            int metaSlot, String predMk, Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Cls c = classes.get(sub);
        UnreachableClassFile.Mth om = c == null ? null : c.bySig().get(fSig);
        if (om == null) return null;
        List<UnreachableClassFile.Insn> insns = om.insns();
        if (insns.size() < 4 || !Integer.valueOf(metaSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(0)))
                || insns.get(1).op() != 184 || !"(I)Z".equals(insns.get(1).desc())) return null;
        if (!predMk.equals(UnreachableHierarchy.resolveMethod(
                insns.get(1).owner(), insns.get(1).name() + "(I)Z", classes))) return null;
        int brOp = insns.get(2).op();
        if (brOp != 153 && brOp != 154) return null;
        int skipPc = insns.get(2).branchTargets()[0];
        boolean foundSuper = false;
        for (int i = 3; i < insns.size(); i++) {
            if (insns.get(i).op() == 183 && fSig.equals(insns.get(i).name() + insns.get(i).desc())
                    && sup.equals(insns.get(i).owner())) {
                if (insns.get(i).pc() >= skipPc) return null;
                foundSuper = true;
            }
        }
        return foundSuper ? (brOp == 153) : null;
    }

    private static void findRelightStrictChange(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & 2) == 0 || (m.access() & 8) != 0
                    || !"(III)V".equals(m.desc())) continue;
            int[] pat = matchRelightBody(m, cfg);
            if (pat == null) continue;
            String tblFk = UnreachableHierarchy.resolveField(
                    m.insns().get(pat[1]).owner(), m.insns().get(pat[1]).name(), "[I", classes);
            if (tblFk != null && allPrivateRelightCallersStrict(owner, m.sig(), tblFk, classes, reachable, cfgs)) {
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(pat[0],
                        new UnreachableCfg.GuardReason("relight-strict-change", "newY!=oldY", true));
            }
        }
    }

    private static int[] matchRelightBody(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int tblIdx = -1;
        for (int i = 10; i + 6 < Math.min(insns.size(), 60); i++) {
            if (insns.get(i).op() == 178 && "[I".equals(insns.get(i).desc())
                    && insns.get(i + 1).op() == 42 && insns.get(i + 2).op() == 180
                    && "[B".equals(insns.get(i + 2).desc())) {
                tblIdx = i;
                break;
            }
        }
        if (tblIdx < 0) return null;
        for (int i = tblIdx + 5; i + 2 < Math.min(insns.size(), 60); i++) {
            if (cfg.live().get(i) && insns.get(i).op() == 160
                    && Integer.valueOf(5).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 2)))
                    && Integer.valueOf(4).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))
                    && insns.get(i + 1).op() == 177) {
                return new int[] { i, tblIdx };
            }
        }
        return null;
    }

    private static boolean allPrivateRelightCallersStrict(String owner, String sig, String tblFk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        UnreachableClassFile.Cls cls = classes.get(owner);
        if (cls == null) return false;
        int sites = 0;
        for (UnreachableClassFile.Mth cm : cls.methods()) {
            String ck = owner + "#" + cm.sig();
            if (!reachable.contains(ck)) continue;
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 7; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 183 && ins.op() != 182) || !owner.equals(ins.owner())
                        || !sig.equals(ins.name() + ins.desc())) continue;
                sites++;
                if (!isStrictRelightSite(insns, i, tblFk, classes)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean isStrictRelightSite(List<UnreachableClassFile.Insn> insns, int callIdx,
            String tblFk, Map<String, UnreachableClassFile.Cls> classes) {
        if (callIdx >= 10 && insns.get(callIdx - 2).op() == 96 && insns.get(callIdx - 3).op() == 4
                && insns.get(callIdx - 6).op() == 42 && insns.get(callIdx - 7).op() == 161) {
            for (int k = callIdx - 8; k >= Math.max(0, callIdx - 22); k--) {
                if (insns.get(k).op() == 178 && tblFk.equals(UnreachableHierarchy.resolveField(
                        insns.get(k).owner(), insns.get(k).name(), "[I", classes))) return true;
            }
        }
        if (callIdx >= 10 && insns.get(callIdx - 4).op() == 42 && insns.get(callIdx - 5).op() == 160
                && insns.get(callIdx - 6).op() == 100 && insns.get(callIdx - 7).op() == 4) {
            int eqTargetPc = insns.get(callIdx - 9).pc();
            for (int k = callIdx - 9; k >= Math.max(0, callIdx - 28); k--) {
                if (insns.get(k).op() == 153 && insns.get(k).branchTargets()[0] == eqTargetPc) {
                    for (int t = k - 1; t >= Math.max(0, k - 12); t--) {
                        if (insns.get(t).op() == 178 && tblFk.equals(UnreachableHierarchy.resolveField(
                                insns.get(t).owner(), insns.get(t).name(), "[I", classes))) return true;
                    }
                }
            }
        }
        return false;
    }
}
