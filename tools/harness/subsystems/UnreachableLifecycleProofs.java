import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR load-exclusive field mutual-exclusion proof: for a concrete class {@code C}
 * whose deserialization hook {@code H} executes solely on freshly instantiated objects from
 * constructor {@code K_load}, if a boolean/int field {@code F1} is only ever written non-zero
 * inside {@code H} and a reference field {@code F2} is only ever written in constructors other
 * than {@code K_load} (never in {@code K_load}, {@code H}, or any non-constructor method), then
 * {@code this.F1 != 0} implies {@code this.F2 == null}.
 */
final class UnreachableLifecycleProofs {
    private UnreachableLifecycleProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            UnreachableRegistryProofs.RegistryResult registry, Set<String> nonNullParams,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (registry.freshLoads().isEmpty()) return;
        Map<String, List<FieldWrite>> writesByField = indexFieldWrites(classes, reachable, cfgs);
        for (UnreachableRegistryProofs.FreshLoad fl : registry.freshLoads()) {
            for (String clsName : fl.registered()) {
                if (fl.extraSubtypes().contains(clsName) || !instantiated.contains(clsName)) continue;
                if (hasOtherLiveSubtype(clsName, instantiated, classes)) continue;
                analyzeClass(clsName, fl, classes, reachable, writesByField, nonNullParams, out);
            }
        }
    }

    private static Map<String, List<FieldWrite>> indexFieldWrites(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, List<FieldWrite>> out = new HashMap<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                String fk = UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) {
                    out.computeIfAbsent(fk, k -> new ArrayList<>())
                            .add(new FieldWrite(ck, insns, cfg, i));
                }
            }
        }
        return out;
    }

    private static void analyzeClass(String clsName, UnreachableRegistryProofs.FreshLoad fl,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, List<FieldWrite>> writesByField, Set<String> nonNullParams,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        UnreachableClassFile.Cls cls = classes.get(clsName);
        if (cls == null) return;
        String loadCtor = clsName + "#<init>" + fl.ctorDesc();
        String hookKey = UnreachableHierarchy.resolveMethod(clsName, fl.hookSig(), classes);
        if (hookKey == null || !reachable.contains(loadCtor) || !reachable.contains(hookKey)) return;
        Set<String> loadOnlyBoolFields = new HashSet<>();
        Set<String> nonLoadOnlyRefFields = new HashSet<>();
        for (UnreachableClassFile.Fld f : cls.fields()) {
            if ((f.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            String fk = clsName + "#" + f.name() + ":" + f.desc();
            List<FieldWrite> ws = writesByField.getOrDefault(fk, List.of());
            if ("Z".equals(f.desc()) || "I".equals(f.desc())) {
                if (onlyNonZeroInHook(ws, hookKey)) loadOnlyBoolFields.add(fk);
            } else if (f.desc().startsWith("L") || f.desc().startsWith("[")) {
                if (onlyWrittenInOtherCtors(ws, clsName, loadCtor)) nonLoadOnlyRefFields.add(fk);
            }
        }
        if (loadOnlyBoolFields.isEmpty() || nonLoadOnlyRefFields.isEmpty()) return;
        for (UnreachableClassFile.Mth m : cls.methods()) {
            String mkey = clsName + "#" + m.sig();
            if (!reachable.contains(mkey) || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            scanMethod(mkey, m, classes, loadOnlyBoolFields, nonLoadOnlyRefFields, nonNullParams, out);
        }
    }

    private static boolean onlyNonZeroInHook(List<FieldWrite> ws, String hookKey) {
        boolean sawInHook = false;
        for (FieldWrite w : ws) {
            if (w.ck().equals(hookKey)) { sawInHook = true; continue; }
            int i = w.idx();
            Integer cv = (i > 0 && w.cfg().live().get(i - 1)
                    && !w.cfg().liveTargets().contains(w.insns().get(i).pc()))
                    ? UnreachableHierarchy.intConstOf(w.insns().get(i - 1)) : null;
            if (cv == null || cv != 0) return false;
        }
        return sawInHook;
    }

    private static boolean onlyWrittenInOtherCtors(List<FieldWrite> ws, String clsName,
            String loadCtor) {
        boolean sawOtherCtor = false;
        for (FieldWrite w : ws) {
            if (w.ck().equals(loadCtor)) {
                if (w.idx() == 0 || w.insns().get(w.idx() - 1).op() != 1) return false;
                continue;
            }
            if (w.ck().startsWith(clsName + "#<init>(")) { sawOtherCtor = true; continue; }
            return false;
        }
        return sawOtherCtor;
    }

    private static void scanMethod(String mkey, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> loadBoolFields,
            Set<String> nonLoadRefFields, Set<String> nonNullParams,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 0; i + 5 < insns.size(); i++) {
            if (insns.get(i).op() != 42 || insns.get(i + 1).op() != 180) continue;
            if (insns.get(i + 2).op() != 153 || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 2)) {
                continue;
            }
            UnreachableClassFile.Insn g1 = insns.get(i + 1);
            String f1 = UnreachableHierarchy.resolveField(g1.owner(), g1.name(), g1.desc(), classes);
            if (f1 == null || !loadBoolFields.contains(f1)) continue;
            int exitPc = insns.get(i + 2).branchTargets()[0];
            if (insns.get(i + 3).op() != 42 || insns.get(i + 4).op() != 180
                    || UnreachableBounds.anyTarget(insns, targets, i + 3, i + 5)) continue;
            UnreachableClassFile.Insn g2 = insns.get(i + 4);
            String f2 = UnreachableHierarchy.resolveField(g2.owner(), g2.name(), g2.desc(), classes);
            if (f2 == null || !nonLoadRefFields.contains(f2)) continue;
            UnreachableClassFile.Insn next = insns.get(i + 5);
            if ((next.op() == 198 || next.op() == 199) && next.pc() < exitPc) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 5,
                        new UnreachableCfg.GuardReason("load-excl-field", f1 + "=>" + f2 + "=null",
                                next.op() == 198));
            } else if (i + 6 < insns.size() && !targets.contains(insns.get(i + 6).pc())
                    && (insns.get(i + 6).op() == 165 || insns.get(i + 6).op() == 166)
                    && insns.get(i + 6).pc() < exitPc) {
                Integer slot = UnreachableFreshInstanceProofs.aloadSlot(next);
                if (slot != null && isNonNullParamSlot(mkey, m, slot, nonNullParams)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 6,
                            new UnreachableCfg.GuardReason("load-excl-field", f1 + "=>" + f2 + "=null",
                                    insns.get(i + 6).op() == 166));
                }
            }
        }
    }

    private static boolean isNonNullParamSlot(String mkey, UnreachableClassFile.Mth m, int targetSlot,
            Set<String> nonNullParams) {
        if (targetSlot == 0) return true;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        int slot = 1;
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (slot == targetSlot && (pd.startsWith("L") || pd.startsWith("["))) {
                return nonNullParams.contains(mkey + "#" + p) && !writesRefSlot(m.insns(), targetSlot);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return false;
    }

    private static boolean writesRefSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            Integer st = UnreachableFreshInstanceProofs.astoreSlot(ins);
            if (st != null && st == slot) return true;
        }
        return false;
    }

    private static boolean hasOtherLiveSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes)) return true;
        }
        return false;
    }

    private record FieldWrite(String ck, List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg, int idx) { }
}
