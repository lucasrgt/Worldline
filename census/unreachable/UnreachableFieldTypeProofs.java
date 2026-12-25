import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Sound concrete receiver-type narrowing for single-write leaf instance fields initialized from
 * fluent-constructed static fields in {@code <clinit>}: constrains {@code invokevirtual} call
 * sites whose receiver comes directly from such a field and prunes orphaned overrides.
 */
final class UnreachableFieldTypeProofs {
    private UnreachableFieldTypeProofs() { }

    static Set<String> findBlocked(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses) {
        if (UnreachableVirtualGuardProofs.usesReflectiveMethodInvoke(classes, reachable)) {
            return Set.of();
        }
        Map<String, UnreachableCfg.CfgResult> cfgs = new HashMap<>(reachable.size() * 2);
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m != null) cfgs.put(mk, UnreachableCfg.analyzeMethod(mk, m, classes, Map.of(), Set.of(), Map.of()));
        }
        Map<String, String> staticTypes = findStaticConcreteTypes(classes, reachable, cfgs);
        if (staticTypes.isEmpty()) return Set.of();
        Map<String, Set<String>> fieldTypes = findFieldConcreteTypes(
                classes, reachable, instantiated, ldcClasses, cfgs, staticTypes);
        if (fieldTypes.isEmpty()) return Set.of();
        Map<String, Map<Integer, Set<String>>> constraints = collectCallConstraints(
                classes, reachable, fieldTypes);
        if (constraints.isEmpty()) return Set.of();
        return runConstrainedRta(classes, reachable, instantiated, cfgs, constraints);
    }

    private static Map<String, Map<Integer, Set<String>>> collectCallConstraints(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, Set<String>> fieldTypes) {
        Map<String, Map<Integer, Set<String>>> out = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : fieldTypes.entrySet()) {
            String fk = e.getKey(), owner = fk.substring(0, fk.indexOf('#'));
            UnreachableClassFile.Cls oc = classes.get(owner);
            if (oc == null) continue;
            for (UnreachableClassFile.Mth m : oc.methods()) {
                String mk = owner + "#" + m.sig();
                if (!reachable.contains(mk) || "<init>".equals(m.name())) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
                for (int i = 0; i < insns.size(); i++) {
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() != 180) continue;
                    String rf = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (!fk.equals(rf)) continue;
                    Integer callIdx = findInvokeOnField(insns, i, targets);
                    if (callIdx != null) out.computeIfAbsent(mk, k -> new HashMap<>()).put(callIdx, e.getValue());
                }
            }
        }
        return out;
    }

    private static Integer findInvokeOnField(List<UnreachableClassFile.Insn> insns, int getIdx,
            Set<Integer> targets) {
        int depth = 1;
        for (int i = getIdx + 1; i < Math.min(insns.size(), getIdx + 20); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (targets.contains(ins.pc())) return null;
            int op = ins.op();
            if (op == 182 && depth == 1 + UnreachableVirtualGuardStepper.slotSpan(ins.desc())) return i;
            int pops = UnreachableVirtualGuardStepper.popCount(ins);
            int pushes = UnreachableVirtualGuardStepper.pushCount(ins);
            if (pops < 0 || pushes < 0 || depth <= pops) return null;
            depth = depth - pops + pushes;
        }
        return null;
    }

    private static Set<String> runConstrainedRta(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, Set<String>>> constraints) {
        Set<String> keep = new HashSet<>();
        Deque<String> q = new ArrayDeque<>();
        for (String mk : reachable) {
            int mh = mk.indexOf('#');
            String mo = mk.substring(0, mh), ms = mk.substring(mh + 1);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            if ("<clinit>()V".equals(ms) || "<init>".equals(m.name())
                    || UnreachableHierarchy.isExternalOverride(mo, m.name(), m.desc(), classes)
                    || UnreachableHierarchy.isSubtype(mo, "java/applet/Applet", classes)
                    || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))) {
                if (keep.add(mk)) q.add(mk);
            }
        }
        while (!q.isEmpty()) {
            String mk = q.poll();
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            Map<Integer, Set<String>> mc = constraints.getOrDefault(mk, Map.of());
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op == 184 || op == 183) {
                    String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                    if (res != null && reachable.contains(res) && keep.add(res)) q.add(res);
                } else if (op == 182 || op == 185) {
                    Set<String> allowed = mc.get(i);
                    for (String ic : instantiated) {
                        if (!UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)) continue;
                        if (allowed != null && !allowed.contains(ic)) continue;
                        String res = UnreachableHierarchy.resolveMethod(ic, ins.name() + ins.desc(), classes);
                        if (res != null && reachable.contains(res) && keep.add(res)) q.add(res);
                    }
                }
            }
        }
        Set<String> blocked = new HashSet<>();
        for (String mk : reachable) if (!keep.contains(mk)) blocked.add(mk);
        return blocked;
    }

    private static Map<String, String> findStaticConcreteTypes(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> writes = new HashMap<>();
        Map<String, String> types = new HashMap<>();
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 179 || !ins.desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                writes.merge(fk, 1, Integer::sum);
                if (owner.equals(fk.substring(0, fk.indexOf('#'))) && "<clinit>".equals(m.name())) {
                    String t = traceFluentNew(insns, i, targets, classes);
                    if (t != null) types.put(fk, t);
                }
            }
        }
        types.entrySet().removeIf(e -> writes.getOrDefault(e.getKey(), 0) != 1);
        return types;
    }

    private static String traceFluentNew(List<UnreachableClassFile.Insn> insns, int putIdx,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes) {
        int start = Math.max(0, putIdx - 40);
        for (int k = putIdx - 1; k >= start; k--) {
            int op = insns.get(k).op();
            if (op == 167 || op == 170 || op == 171 || op == 179 || (op >= 153 && op <= 166)
                    || targets.contains(insns.get(k).pc())) {
                start = k + 1;
                break;
            }
        }
        int cur = putIdx - 1;
        while (cur >= start) {
            UnreachableClassFile.Insn ins = insns.get(cur);
            if (ins.op() == 183 && "<init>".equals(ins.name())) {
                for (int k = cur - 1; k >= start; k--) {
                    UnreachableClassFile.Insn ki = insns.get(k);
                    if (ki.op() == 187 && ins.owner().equals(ki.owner())
                            && k + 1 < cur && insns.get(k + 1).op() == 89) {
                        for (int a = k + 2; a < cur; a++) {
                            int aop = insns.get(a).op();
                            if (aop != 178 && aop != 18 && aop != 19 && aop != 20
                                    && (aop < 2 || aop > 17)) return null;
                        }
                        return ki.owner();
                    }
                }
                return null;
            }
            if ((ins.op() == 182 || ins.op() == 183) && ins.desc().contains(")L")
                    && UnreachableRefFieldProofs.returnsThisOnly(ins.owner(), ins.name() + ins.desc(), classes)) {
                int argc = UnreachableHierarchy.countArgs(ins.desc());
                cur--;
                for (int a = 0; a < argc; a++) {
                    if (cur < start) return null;
                    int aop = insns.get(cur).op();
                    if (aop == 178 || aop == 18 || aop == 19 || aop == 20 || (aop >= 2 && aop <= 17)) cur--;
                    else return null;
                }
                continue;
            }
            return null;
        }
        return null;
    }

    private static Map<String, Set<String>> findFieldConcreteTypes(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, String> staticTypes) {
        Map<String, Set<String>> out = new TreeMap<>();
        for (String clsName : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(clsName) || ldcClasses.contains(clsName)
                    || UnreachableRefFieldProofs.hasLiveSubtype(clsName, instantiated, classes)) continue;
            UnreachableClassFile.Cls c = classes.get(clsName);
            if (c == null) continue;
            List<UnreachableClassFile.Mth> ctors = new ArrayList<>();
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ("<init>".equals(m.name()) && reachable.contains(clsName + "#" + m.sig())) ctors.add(m);
            }
            if (ctors.size() != 1) continue;
            UnreachableClassFile.Mth ctor = ctors.get(0);
            Map<Integer, Set<String>> slotTypes = ctorParamTypes(
                    clsName, ctor, classes, reachable, cfgs, staticTypes);
            if (slotTypes.isEmpty()) continue;
            List<UnreachableClassFile.Insn> insns = ctor.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(ctor);
            for (int i = 2; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 181 && ins.desc().startsWith("L") && insns.get(i - 2).op() == 42
                        && !UnreachableBounds.anyTarget(insns, targets, i - 1, i)) {
                    Integer s = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (s != null && slotTypes.containsKey(s) && fk != null
                            && UnreachableRefFieldProofs.singleWrite(ctor, fk, classes)
                            && !UnreachableRefFieldProofs.hasOtherWrite(fk, clsName + "#" + ctor.sig(),
                                    classes, reachable, cfgs)) {
                        out.put(fk, slotTypes.get(s));
                    }
                }
            }
        }
        return out;
    }

    private static Map<Integer, Set<String>> ctorParamTypes(String clsName, UnreachableClassFile.Mth ctor,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, String> staticTypes) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ctor.desc());
        Map<Integer, Set<String>> slotTypes = new HashMap<>();
        int slot = 1;
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (pd.startsWith("L")) {
                Set<String> ts = collectArgTypes(
                        clsName, ctor.desc(), p, pds.size(), classes, reachable, cfgs, staticTypes);
                if (ts != null) slotTypes.put(slot, ts);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return slotTypes;
    }

    private static Set<String> collectArgTypes(String owner, String desc, int pIdx, int arity,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, String> staticTypes) {
        Set<String> ts = new HashSet<>();
        int sites = 0;
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 183 || !"<init>".equals(ins.name())
                        || !owner.equals(ins.owner()) || !desc.equals(ins.desc())) continue;
                sites++;
                int pos = UnreachableRefFieldProofs.locateArg(insns, i, pIdx, arity, targets);
                if (pos < 0 || insns.get(pos).op() != 178) return null;
                UnreachableClassFile.Insn gs = insns.get(pos);
                String fk = UnreachableHierarchy.resolveField(gs.owner(), gs.name(), gs.desc(), classes);
                String t = fk == null ? null : staticTypes.get(fk);
                if (t == null) return null;
                ts.add(t);
            }
        }
        return sites > 0 ? ts : null;
    }
}
