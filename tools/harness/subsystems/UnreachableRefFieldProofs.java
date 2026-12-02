import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR constant static reference field set proof: for distinct {@code <clinit>}
 * {@code NEW} static fields (enums and fluent-new constants such as {@code Material.*}), tracks
 * which fields can ever be passed to a leaf class's constructor or stored in its reference fields,
 * and proves {@code ==}/{@code !=} checks against absent distinct constants unreachable.
 */
final class UnreachableRefFieldProofs {
    private UnreachableRefFieldProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Set<String> distinct = findDistinctNewStatics(classes, reachable, cfgs);
        if (distinct.isEmpty()) return;
        for (String clsName : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(clsName) || ldcClasses.contains(clsName)
                    || hasLiveSubtype(clsName, instantiated, classes)) continue;
            UnreachableClassFile.Cls cls = classes.get(clsName);
            if (cls == null) continue;
            Map<String, Set<String>> ctorParams = collectCtorParams(
                    cls, classes, reachable, cfgs, distinct);
            if (ctorParams.isEmpty()) continue;
            Map<String, Set<String>> fields = collectFields(
                    cls, classes, reachable, cfgs, ctorParams);
            markGuards(cls, classes, reachable, distinct, ctorParams, fields, out);
        }
    }

    private static Set<String> findDistinctNewStatics(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> writes = new HashMap<>();
        Map<String, Boolean> freshOk = new HashMap<>();
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 179 || !ins.desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                writes.merge(fk, 1, Integer::sum);
                boolean ok = owner.equals(fk.substring(0, fk.indexOf('#')))
                        && "<clinit>".equals(m.name()) && isFreshNewChain(insns, i, classes);
                freshOk.merge(fk, ok, Boolean::logicalAnd);
            }
        }
        Set<String> distinct = new HashSet<>();
        writes.forEach((fk, c) -> { if (c == 1 && Boolean.TRUE.equals(freshOk.get(fk))) distinct.add(fk); });
        return distinct;
    }

    private static boolean isFreshNewChain(List<UnreachableClassFile.Insn> insns, int putIdx,
            Map<String, UnreachableClassFile.Cls> classes) {
        int cur = putIdx - 1;
        while (cur >= 0) {
            UnreachableClassFile.Insn ins = insns.get(cur);
            if ((ins.op() == 182 || (ins.op() == 183 && !"<init>".equals(ins.name())))
                    && ins.desc().startsWith("()L")
                    && returnsThisOnly(ins.owner(), ins.name() + ins.desc(), classes)) {
                cur--; continue;
            }
            if (ins.op() == 183 && "<init>".equals(ins.name())) {
                for (int k = cur - 1; k >= Math.max(0, cur - 10); k--) {
                    UnreachableClassFile.Insn ki = insns.get(k);
                    if (ki.op() == 179 || ki.op() == 167 || (ki.op() >= 153 && ki.op() <= 166)) return false;
                    if (ki.op() == 187 && ins.owner().equals(ki.owner())
                            && k + 1 < cur && insns.get(k + 1).op() == 89) return true;
                }
            }
            return false;
        }
        return false;
    }

    private static boolean returnsThisOnly(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String res = UnreachableHierarchy.resolveMethod(owner, sig, classes);
        UnreachableClassFile.Mth m = res != null
                ? UnreachableFreshInstanceProofs.methodOf(res, classes) : null;
        if (m == null || m.insns().size() < 2) return false;
        int rets = 0;
        for (int i = 0; i < m.insns().size(); i++) {
            if (m.insns().get(i).op() == 176) {
                if (i == 0 || m.insns().get(i - 1).op() != 42) return false;
                rets++;
            }
        }
        return rets > 0;
    }

    private static Map<String, Set<String>> collectCtorParams(UnreachableClassFile.Cls cls,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> distinct) {
        Map<String, Set<String>> out = new HashMap<>();
        for (UnreachableClassFile.Mth m : cls.methods()) {
            if (!"<init>".equals(m.name()) || !reachable.contains(cls.name() + "#" + m.sig())) continue;
            List<String> pds = paramDescs(m.desc());
            int slot = 1;
            for (int p = 0; p < pds.size(); p++) {
                String pd = pds.get(p);
                if (pd.startsWith("L")) {
                    Set<String> vals = collectCtorArgStatics(
                            cls.name(), m.desc(), p, pds.size(), classes, reachable, cfgs, distinct);
                    if (vals != null && !vals.isEmpty()) out.put(m.sig() + "@" + slot, vals);
                }
                slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
            }
        }
        return out;
    }

    private static Set<String> collectCtorArgStatics(String owner, String desc, int pIdx, int arity,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> distinct) {
        Set<String> vals = new HashSet<>();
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
                if (ins.op() != 183 || !"<init>".equals(ins.name())
                        || !owner.equals(ins.owner()) || !desc.equals(ins.desc())) continue;
                sites++;
                int pos = locateArg(insns, i, pIdx, arity, targets);
                if (pos < 0 || insns.get(pos).op() != 178) return null;
                UnreachableClassFile.Insn gs = insns.get(pos);
                String fk = UnreachableHierarchy.resolveField(gs.owner(), gs.name(), gs.desc(), classes);
                if (fk == null || !distinct.contains(fk)) return null;
                vals.add(fk);
            }
        }
        return sites > 0 ? vals : null;
    }

    private static int locateArg(List<UnreachableClassFile.Insn> insns, int callIdx, int pIdx,
            int arity, Set<Integer> targets) {
        int pos = callIdx - 1;
        for (int a = arity - 1; a > pIdx; a--) {
            if (pos < 0 || targets.contains(insns.get(pos).pc())) return -1;
            int op = insns.get(pos).op();
            if (UnreachableHierarchy.intConstOf(insns.get(pos)) != null || op == 178
                    || (op >= 21 && op <= 45)) pos--;
            else if (op == 180 && pos >= 1 && insns.get(pos - 1).op() == 178) pos -= 2;
            else return -1;
        }
        return pos >= 0 && !targets.contains(insns.get(pos).pc()) ? pos : -1;
    }

    private static Map<String, Set<String>> collectFields(UnreachableClassFile.Cls cls,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Set<String>> ctorParams) {
        Map<String, Set<String>> out = new HashMap<>();
        int ctors = 0;
        for (UnreachableClassFile.Mth m : cls.methods()) {
            if (!"<init>".equals(m.name()) || !reachable.contains(cls.name() + "#" + m.sig())) continue;
            ctors++;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 181 && ins.desc().startsWith("L") && insns.get(i - 2).op() == 42) {
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    Integer s = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                    Set<String> ps = s != null ? ctorParams.get(m.sig() + "@" + s) : null;
                    if (fk != null && ps != null && !hasOtherWrite(fk, cls.name() + "#" + m.sig(),
                            classes, reachable, cfgs)) {
                        out.computeIfAbsent(fk, x -> new HashSet<>()).addAll(ps);
                    }
                } else if (ins.op() == 183 && "<init>".equals(ins.name())
                        && ins.owner().equals(cls.superName())) {
                    traceSuperFields(ins, insns, i, m.sig(), targets, classes, reachable,
                            cfgs, ctorParams, out);
                }
            }
        }
        return ctors == 1 ? out : Map.of();
    }

    private static void traceSuperFields(UnreachableClassFile.Insn call,
            List<UnreachableClassFile.Insn> insns, int callIdx, String childSig,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Set<String>> ctorParams, Map<String, Set<String>> out) {
        String smKey = call.owner() + "#<init>" + call.desc();
        UnreachableClassFile.Mth sm = UnreachableFreshInstanceProofs.methodOf(smKey, classes);
        if (sm == null) return;
        List<String> pds = paramDescs(call.desc());
        int slot = 1;
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (pd.startsWith("L")) {
                int pos = locateArg(insns, callIdx, p, pds.size(), targets);
                Integer cs = pos >= 0 ? UnreachableFreshInstanceProofs.aloadSlot(insns.get(pos)) : null;
                Set<String> ps = cs != null ? ctorParams.get(childSig + "@" + cs) : null;
                if (ps != null) {
                    for (int k = 2; k < sm.insns().size(); k++) {
                        UnreachableClassFile.Insn si = sm.insns().get(k);
                        if (si.op() == 181 && sm.insns().get(k - 2).op() == 42
                                && Integer.valueOf(slot).equals(
                                        UnreachableFreshInstanceProofs.aloadSlot(sm.insns().get(k - 1)))) {
                            String fk = UnreachableHierarchy.resolveField(
                                    si.owner(), si.name(), si.desc(), classes);
                            if (fk != null && singleWrite(sm, fk, classes)
                                    && !hasOtherWrite(fk, smKey, classes, reachable, cfgs)) {
                                out.computeIfAbsent(fk, x -> new HashSet<>()).addAll(ps);
                            }
                        }
                    }
                }
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
    }

    private static boolean singleWrite(UnreachableClassFile.Mth m, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        int c = 0;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() == 181 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) c++;
        }
        return c == 1;
    }

    private static boolean hasOtherWrite(String fk, String allowedInit,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String sub = allowedInit.substring(0, allowedInit.indexOf('#'));
        for (String ck : reachable) {
            if (ck.equals(allowedInit)) continue;
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            if ("<init>".equals(cm.name())
                    && !UnreachableHierarchy.isSubtype(sub, ck.substring(0, ck.indexOf('#')), classes)) continue;
            for (int i = 0; i < cm.insns().size(); i++) {
                UnreachableClassFile.Insn ins = cm.insns().get(i);
                if (cfg.live().get(i) && ins.op() == 181 && fk.equals(
                        UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void markGuards(UnreachableClassFile.Cls cls,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> distinct, Map<String, Set<String>> ctorParams,
            Map<String, Set<String>> fields,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (UnreachableClassFile.Mth m : cls.methods()) {
            String mkey = cls.name() + "#" + m.sig();
            if (!reachable.contains(mkey)) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                int op = insns.get(i).op();
                if ((op != 165 && op != 166) || UnreachableBounds.anyTarget(insns, targets, i - 1, i)) continue;
                UnreachableClassFile.Insn rhs = insns.get(i - 1);
                if (rhs.op() != 178) continue;
                String other = UnreachableHierarchy.resolveField(rhs.owner(), rhs.name(), rhs.desc(), classes);
                if (other == null || !distinct.contains(other)) continue;
                Set<String> allowed = null;
                String label = null;
                if ("<init>".equals(m.name())) {
                    Integer s = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2));
                    if (s != null) { allowed = ctorParams.get(m.sig() + "@" + s); label = mkey + ":p" + s; }
                }
                if (allowed == null && i >= 3 && !targets.contains(insns.get(i - 2).pc())
                        && insns.get(i - 3).op() == 42 && insns.get(i - 2).op() == 180) {
                    UnreachableClassFile.Insn gf = insns.get(i - 2);
                    String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
                    if (fk != null) { allowed = fields.get(fk); label = cls.name() + "." + fk; }
                }
                if (allowed != null && !allowed.contains(other)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i,
                            new UnreachableCfg.GuardReason("const-ref-field", label + ":never=" + other, op == 166));
                }
            }
        }
    }

    private static boolean hasLiveSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        return instantiated.stream().anyMatch(
                ic -> !ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes));
    }

    static List<String> paramDescs(String desc) {
        List<String> out = new ArrayList<>();
        for (int i = 1; desc.charAt(i) != ')'; i++) {
            int s = i;
            while (desc.charAt(i) == '[') i++;
            if (desc.charAt(i) == 'L') i = desc.indexOf(';', i);
            out.add(desc.substring(s, i + 1));
        }
        return out;
    }
}
