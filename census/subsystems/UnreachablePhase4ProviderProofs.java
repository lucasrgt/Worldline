import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4+++ non-null byte-array validator ({@code nonnull-array-valid}) and provider-flag
 * specialization ({@code provider-field-zero}) proofs.
 */
final class UnreachablePhase4ProviderProofs {
    private UnreachablePhase4ProviderProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findNonNullArrayValid(classes, reachable, instantiated, cfgs, dispatch, out);
        findProviderFieldZero(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private static void findNonNullArrayValid(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Set<String> alwaysTrueMks = new HashSet<>();
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner) || !mk.endsWith("()Z")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || (m.access() & 8) != 0 || m.insns().size() != 6) continue;
            List<UnreachableClassFile.Insn> ins = m.insns();
            if (ins.get(0).op() != 42 || ins.get(1).op() != 180 || !"[B".equals(ins.get(1).desc())
                    || ins.get(2).op() != 198 || ins.get(3).op() != 4 || ins.get(4).op() != 172) continue;
            String arrFk = UnreachableHierarchy.resolveField(owner, ins.get(1).name(), "[B", classes);
            if (arrFk != null && byteArrayFieldNeverNull(owner, arrFk, classes, reachable, cfgs)) {
                alwaysTrueMks.add(mk);
            }
        }
        if (alwaysTrueMks.isEmpty()) return;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if ((op != 153 && op != 154) || insns.get(i - 1).op() != 182
                        || !"()Z".equals(insns.get(i - 1).desc())) continue;
                List<String> tgts = UnreachableNonNullProofs.resolveTargets(
                        insns.get(i - 1), 182, classes, instantiated, dispatch);
                if (!tgts.isEmpty() && alwaysTrueMks.containsAll(tgts)) {
                    out.computeIfAbsent(ck, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("nonnull-array-valid", tgts.get(0) + "=1", op == 154));
                }
            }
        }
    }

    private static boolean byteArrayFieldNeverNull(String owner, String arrFk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (classes.get(owner) == null) return false;
        int ctorCount = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 181 && arrFk.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), "[B", classes))) {
                    if (!"<init>".equals(cm.name()) || !owner.equals(ck.substring(0, ck.indexOf('#')))) {
                        return false;
                    }
                }
                if (ins.op() == 183 && owner.equals(ins.owner()) && "<init>".equals(ins.name())) {
                    ctorCount++;
                    if ("(I)V".equals(ins.desc()) || "(II)V".equals(ins.desc())) continue;
                    if (!"([B)V".equals(ins.desc()) || i < 1
                            || !isNonNullByteArrayProducer(insns.get(i - 1), classes, reachable)) {
                        return false;
                    }
                }
            }
        }
        return ctorCount > 0;
    }

    private static boolean isNonNullByteArrayProducer(UnreachableClassFile.Insn prev,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        if (prev.op() == 188) return true;
        if (prev.op() != 182 && prev.op() != 184) return false;
        String rk = UnreachableHierarchy.resolveMethod(prev.owner(), prev.name() + prev.desc(), classes);
        UnreachableClassFile.Mth m = rk == null ? null : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> ins = m.insns();
        int rets = 0;
        for (int i = 1; i < ins.size(); i++) {
            if (ins.get(i).op() != 176) continue;
            rets++;
            UnreachableClassFile.Insn p = ins.get(i - 1);
            if (p.op() == 188) continue;
            if (p.op() == 180 && "[B".equals(p.desc())
                    && isLoadedTagByteArray(p.owner(), p.name(), classes, reachable)) continue;
            return false;
        }
        return rets > 0;
    }

    private static boolean isLoadedTagByteArray(String clsName, String fld,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        UnreachableClassFile.Cls cls = classes.get(clsName);
        if (cls == null) return false;
        boolean hasDataIn = false;
        for (UnreachableClassFile.Mth m : cls.methods()) {
            if ("(Ljava/io/DataInput;)V".equals(m.desc())) {
                List<UnreachableClassFile.Insn> ins = m.insns();
                for (int i = 1; i < ins.size(); i++) {
                    if (ins.get(i).op() == 181 && fld.equals(ins.get(i).name()) && ins.get(i - 1).op() == 188) {
                        hasDataIn = true;
                    }
                }
            }
        }
        if (!hasDataIn) return false;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (cm == null) continue;
            List<UnreachableClassFile.Insn> ins = cm.insns();
            for (int i = 0; i < ins.size(); i++) {
                if (ins.get(i).op() == 183 && clsName.equals(ins.get(i).owner())
                        && "<init>".equals(ins.get(i).name())) {
                    if ("()V".equals(ins.get(i).desc())) {
                        if ((cm.access() & 8) == 0 || !cm.desc().startsWith("(B)L")
                                || !allFactoryCallersInvokeDataIn(ck, classes, reachable)) return false;
                    } else if ("([B)V".equals(ins.get(i).desc())) {
                        if (i < 1 || ins.get(i - 1).op() == 1) return false;
                    } else {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean allFactoryCallersInvokeDataIn(String facMk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        String facOwner = facMk.substring(0, facMk.indexOf('#'));
        String facSig = facMk.substring(facMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (cm == null) continue;
            List<UnreachableClassFile.Insn> ins = cm.insns();
            for (int i = 0; i < ins.size(); i++) {
                if (ins.get(i).op() != 184 || !facOwner.equals(ins.get(i).owner())
                        || !facSig.equals(ins.get(i).name() + ins.get(i).desc())) continue;
                sites++;
                boolean callsRead = false;
                for (int k = i + 1; k < Math.min(ins.size(), i + 16); k++) {
                    if (ins.get(k).op() == 182 && "(Ljava/io/DataInput;)V".equals(ins.get(k).desc())) {
                        callsRead = true;
                        break;
                    }
                }
                if (!callsRead) return false;
            }
        }
        return sites > 0;
    }

    private static void findProviderFieldZero(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner) || !mk.endsWith("()V")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & 8) != 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 4; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                int op = insns.get(i).op();
                if ((op != 153 && op != 154) || insns.get(i - 1).op() != 180
                        || !"Z".equals(insns.get(i - 1).desc()) || insns.get(i - 2).op() != 180
                        || insns.get(i - 3).op() != 180 || insns.get(i - 4).op() != 42) continue;
                String provCls = insns.get(i - 1).owner();
                String flagFk = UnreachableHierarchy.resolveField(provCls, insns.get(i - 1).name(), "Z", classes);
                if (flagFk == null) continue;
                Set<String> setters = classesSettingBoolTrue(flagFk, classes, reachable, cfgs);
                if (setters.isEmpty() || setters.contains(provCls)) continue;
                if (allCallersFromNonSetterProvider(
                        mk, provCls, setters, classes, reachable, instantiated, cfgs, dispatch)) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("provider-field-zero", flagFk + "=0", op == 153));
                }
            }
        }
    }

    private static Set<String> classesSettingBoolTrue(String fk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> owners = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), "Z", classes))) continue;
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                if (cv != null && cv == 0) continue;
                owners.add(ck.substring(0, ck.indexOf('#')));
            }
        }
        return owners;
    }

    private static boolean allCallersFromNonSetterProvider(String targetMk, String provCls,
            Set<String> setters, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                String callerCls = ck.substring(0, ck.indexOf('#'));
                if (!onlyAllocatedInNonSetterProvider(callerCls, provCls, setters, classes, reachable, cfgs)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean onlyAllocatedInNonSetterProvider(String cls, String provCls,
            Set<String> setters, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int allocs = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 187 || !cls.equals(insns.get(i).owner())) continue;
                allocs++;
                String allocOwner = ck.substring(0, ck.indexOf('#'));
                if (!UnreachableHierarchy.isSubtype(allocOwner, provCls, classes)
                        || setters.contains(allocOwner)) return false;
                for (String sc : setters) {
                    UnreachableClassFile.Cls scls = classes.get(sc);
                    if (scls == null || !scls.bySig().containsKey(cm.sig())) return false;
                }
            }
        }
        return allocs > 0;
    }
}
