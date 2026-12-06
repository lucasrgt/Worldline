import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound initialization verifier for {@link UnreachableNonNullProofs}: identifies reference fields
 * that may be observed in their default {@code null} state before being written, verifying
 * unconditional {@code <clinit>}/{@code <init>} initialization, straight-line caller post-init
 * before escape, and closed factory post-initialization.
 */
final class UnreachableNonNullInit {
    private UnreachableNonNullInit() { }

    static Set<String> findUninitRefFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<String> uninit = new HashSet<>();
        Map<String, Boolean> superSafe = new HashMap<>();
        Map<String, List<String>> subtypes = UnreachableNonNullSuper.indexSubtypes(classes);
        Map<String, Set<String>> superReadCache = new HashMap<>();
        Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls =
                UnreachableFieldRangeProofs.indexInitCalls(classes, reachable, cfgs);
        for (UnreachableClassFile.Cls c : classes.values()) {
            boolean thirdParty = UnreachableAnalyzer.isThirdParty(c.name());
            for (UnreachableClassFile.Fld f : c.fields()) {
                if (!f.desc().startsWith("L") && !f.desc().startsWith("[")) continue;
                String fk = c.name() + "#" + f.name() + ":" + f.desc();
                if (thirdParty || !isFieldInitializedInClass(c, f, fk, classes, reachable,
                        instantiated, ldcClasses, cfgs, superSafe, subtypes, superReadCache, initCalls)) {
                    uninit.add(fk);
                }
            }
        }
        return uninit;
    }

    private static boolean isFieldInitializedInClass(UnreachableClassFile.Cls c,
            UnreachableClassFile.Fld f, String fk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Boolean> superSafe,
            Map<String, List<String>> subtypes, Map<String, Set<String>> superReadCache,
            Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls) {
        if ((f.access() & UnreachableClassFile.ACC_STATIC) != 0) {
            UnreachableClassFile.Mth cl = c.bySig().get("<clinit>()V");
            return cl != null && reachable.contains(c.name() + "#<clinit>()V")
                    && setsUnconditionally(c.name(), cl, fk, true, classes, new HashSet<>());
        }
        boolean reflected = ldcClasses.contains(c.name());
        boolean supSafe = isSuperChainSafe(c.superName(), classes, superSafe)
                || UnreachableNonNullSuper.isSuperChainSafeForField(
                        c.name(), c.superName(), fk, classes, subtypes, superReadCache);
        if (!supSafe) return false;
        int seen = 0;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (!"<init>".equals(m.name())) continue;
            if (!reflected && !reachable.contains(c.name() + "#" + m.sig())) continue;
            seen++;
            if (setsUnconditionally(c.name(), m, fk, false, classes, new HashSet<>())) continue;
            UnreachableCfg.CfgResult mCfg = cfgs.get(c.name() + "#" + m.sig());
            if (mCfg != null && UnreachableNonNullOps.setsOnNormalPaths(c.name(), m, fk, classes, mCfg)) continue;
            if (!reflected && (verifiedCallerPostInit(c, m, fk, classes, initCalls)
                    || verifiedFactoryPostInit(c, m, fk, classes, reachable, instantiated, cfgs, initCalls))) {
                continue;
            }
            return false;
        }
        return seen > 0;
    }

    static boolean isSuperChainSafe(String sup,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Boolean> cache) {
        if (sup == null || "java/lang/Object".equals(sup)) return true;
        Boolean cached = cache.get(sup);
        if (cached != null) return cached;
        UnreachableClassFile.Cls sc = classes.get(sup);
        if (sc == null) { cache.put(sup, false); return false; }
        boolean ok = isSuperChainSafe(sc.superName(), classes, cache);
        if (ok) {
            for (UnreachableClassFile.Mth m : sc.methods()) {
                if ("<init>".equals(m.name()) && !ctorNeverLeaksThis(sup, m, classes)) { ok = false; break; }
            }
        }
        cache.put(sup, ok);
        return ok;
    }

    private static boolean ctorNeverLeaksThis(String owner, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 182 || op == 185) return false;
            if (op == 83 && !(i > 0 && ((insns.get(i - 1).op() == 183
                    && "<init>".equals(insns.get(i - 1).name())
                    && !UnreachableHierarchy.isSubtype(owner, insns.get(i - 1).owner(), classes))
                    || insns.get(i - 1).strConst() != null))) return false;
            if (((op == 183 && !"<init>".equals(ins.name())) || op == 184)
                    && descMayAccept(ins.desc(), owner, classes)) return false;
            if (op == 183 && "<init>".equals(ins.name()) && !ins.owner().equals(owner)
                    && !ins.owner().equals(classes.get(owner).superName())
                    && descMayAccept(ins.desc(), owner, classes)) return false;
            if (op == 179 && typeMayAccept(ins.desc(), owner, classes)) return false;
        }
        return true;
    }

    static boolean setsUnconditionally(String owner, UnreachableClassFile.Mth m, String fk,
            boolean isStatic, Map<String, UnreachableClassFile.Cls> classes, Set<String> visiting) {
        if (!visiting.add(owner + "#" + m.sig())) return false;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        boolean seenSuper = isStatic || !"<init>".equals(m.name());
        int putOp = isStatic ? 179 : 181, getOp = isStatic ? 178 : 180;
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (targets.contains(ins.pc())) return false;
            int op = ins.op();
            if (!isStatic && "<init>".equals(m.name()) && op == 183 && "<init>".equals(ins.name())) {
                if (!seenSuper && owner.equals(ins.owner())) {
                    UnreachableClassFile.Mth deleg = classes.get(owner).bySig().get(ins.name() + ins.desc());
                    if (deleg == null) return false;
                    if (setsUnconditionally(owner, deleg, fk, false, classes, visiting)) return true;
                    if (ctorNeverLeaksThis(owner, deleg, classes) && !readsField(deleg, fk, classes)) {
                        seenSuper = true; continue;
                    }
                    return false;
                }
                if (!seenSuper) { seenSuper = true; continue; }
            }
            if (op == putOp && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) {
                return isStatic || UnreachableNonNullOps.isSlotPutField(insns, i, 0, Set.of());
            }
            if (op == getOp && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if (((op >= 153 && op <= 166) || op == 198 || op == 199) && seenSuper
                    && UnreachableNonNullGuards.setsInDiamond(insns, i, fk, isStatic, owner, classes, targets)) {
                return true;
            }
            if ((op >= 153 && op <= 177) || op == 198 || op == 199 || op == 200 || op == 191) return false;
            if (seenSuper && mayObserveOwner(ins, owner, isStatic, classes)) return false;
        }
        return false;
    }

    private static boolean readsField(UnreachableClassFile.Mth m, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if ((ins.op() == 178 || ins.op() == 180) && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return true;
        }
        return false;
    }

    static boolean isThisPutField(List<UnreachableClassFile.Insn> insns, int putIdx, Set<Integer> targets) {
        return UnreachableNonNullOps.isSlotPutField(insns, putIdx, 0, targets);
    }

    static boolean mayObserveOwner(UnreachableClassFile.Insn ins, String owner,
            boolean isStatic, Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        if (op == 182 || op == 185) {
            return UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                    || descMayAccept(ins.desc(), owner, classes);
        }
        if (op == 183 || op == 184) {
            return (op == 183 && UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                    && !"<init>".equals(ins.name())) || descMayAccept(ins.desc(), owner, classes);
        }
        if (op == 179 && !isStatic) return typeMayAccept(ins.desc(), owner, classes);
        return op == 83;
    }

    static boolean descMayAccept(String desc, String owner, Map<String, UnreachableClassFile.Cls> cls) {
        for (String pd : UnreachableRefFieldProofs.paramDescs(desc)) if (typeMayAccept(pd, owner, cls)) return true;
        return false;
    }

    static boolean typeMayAccept(String desc, String owner, Map<String, UnreachableClassFile.Cls> cls) {
        if (!desc.startsWith("L")) return false;
        String t = desc.substring(1, desc.length() - 1);
        return "java/lang/Object".equals(t) || UnreachableHierarchy.isSubtype(owner, t, cls);
    }

    private static boolean verifiedCallerPostInit(UnreachableClassFile.Cls cls,
            UnreachableClassFile.Mth ctor, String fk, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls) {
        List<UnreachableFieldRangeProofs.InitSite> sites =
                initCalls.getOrDefault(cls.name() + "#<init>" + ctor.desc(), List.of());
        if (sites.isEmpty()) return false;
        for (UnreachableFieldRangeProofs.InitSite s : sites) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(s.ck(), classes);
            if (cm == null) return false;
            String co = s.ck().substring(0, s.ck().indexOf('#'));
            if ("<init>".equals(cm.name()) && UnreachableHierarchy.isSubtype(co, cls.name(), classes)) {
                if (!setsUnconditionally(co, cm, fk, false, classes, new HashSet<>())) return false;
                continue;
            }
            if (!callerStraightLineSetsField(cm, s.ci(), cls.name(), fk, classes)) return false;
        }
        return true;
    }

    private static boolean callerStraightLineSetsField(UnreachableClassFile.Mth cm, int ci,
            String owner, String fk, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        if (ci + 2 >= insns.size()) return false;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
        Integer slot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(ci + 1));
        if (slot == null || targets.contains(insns.get(ci + 1).pc())) return false;
        for (int j = ci + 2; j < Math.min(insns.size(), ci + 64); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (targets.contains(ins.pc())) return false;
            int op = ins.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) return false;
            if (op == 181 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) {
                return UnreachableNonNullOps.isSlotPutField(insns, j, slot, targets);
            }
            if (op == 180 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if (mayObserveOwner(ins, owner, false, classes)) return false;
            if (op == 181 && !UnreachableNonNullOps.isSlotPutField(insns, j, slot, targets)
                    && typeMayAccept(ins.desc(), owner, classes)) return false;
        }
        return false;
    }

    private static boolean verifiedFactoryPostInit(UnreachableClassFile.Cls cls,
            UnreachableClassFile.Mth ctor, String fk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls) {
        String cName = cls.name();
        for (String ic : instantiated) {
            if (!ic.equals(cName) && UnreachableHierarchy.isSubtype(ic, cName, classes)) return false;
        }
        List<UnreachableFieldRangeProofs.InitSite> sites =
                initCalls.getOrDefault(cName + "#<init>" + ctor.desc(), List.of());
        if (sites.isEmpty()) return false;
        String factoryKey = null;
        for (UnreachableFieldRangeProofs.InitSite s : sites) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(s.ck(), classes);
            if (cm == null || (cm.access() & UnreachableClassFile.ACC_STATIC) == 0
                    || s.ci() + 1 >= cm.insns().size() || cm.insns().get(s.ci() + 1).op() != 176) {
                return false;
            }
            if (factoryKey != null && !factoryKey.equals(s.ck())) return false;
            factoryKey = s.ck();
        }
        return factoryKey != null && allFactoryCallersPostInit(factoryKey, cls, fk, classes, reachable, cfgs);
    }

    private static boolean allFactoryCallersPostInit(String factoryKey,
            UnreachableClassFile.Cls cls, String fk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        int h = factoryKey.indexOf('#');
        String fOwner = factoryKey.substring(0, h), fSig = factoryKey.substring(h + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = null;
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 184 || !fOwner.equals(ins.owner())
                        || !fSig.equals(ins.name() + ins.desc())) continue;
                sites++;
                if (targets == null) targets = UnreachableHierarchy.allBranchTargets(cm);
                if (!callerPostInitsSlot(insns, i, targets, cls, fk, classes)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean callerPostInitsSlot(List<UnreachableClassFile.Insn> insns, int callIdx,
            Set<Integer> targets, UnreachableClassFile.Cls cls, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (callIdx + 1 >= insns.size()) return false;
        Integer slot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(callIdx + 1));
        if (slot == null || targets.contains(insns.get(callIdx + 1).pc())) return false;
        for (int j = callIdx + 2; j < Math.min(insns.size(), callIdx + 12); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (targets.contains(ins.pc())) return false;
            int op = ins.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) return false;
            if (op == 182 && j > callIdx + 2
                    && slot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 2)))
                    && UnreachableHierarchy.isSubtype(cls.name(), ins.owner(), classes)) {
                String res = UnreachableHierarchy.resolveMethod(cls.name(), ins.name() + ins.desc(), classes);
                UnreachableClassFile.Mth initM = res != null
                        ? UnreachableFreshInstanceProofs.methodOf(res, classes) : null;
                return initM != null && setsUnconditionally(cls.name(), initM, fk, false,
                        classes, new HashSet<>());
            }
            if (op == 180 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if ((op == 179 || op == 181 || op == 83 || op == 184) && j > 0
                    && slot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 1)))) return false;
        }
        return false;
    }
}
