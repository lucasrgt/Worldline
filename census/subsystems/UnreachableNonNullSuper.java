import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound cached transitive super-constructor verifier for {@link UnreachableNonNullInit}: computes
 * once per class the set of fields transitively read by its superclass constructors (including all
 * virtual overrides on subclasses), failing closed ({@code null}) whenever {@code this} may leak.
 */
final class UnreachableNonNullSuper {
    private static final Set<String> UNSAFE = Set.of("<UNSAFE>");

    private UnreachableNonNullSuper() { }

    static Map<String, List<String>> indexSubtypes(Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, List<String>> out = new HashMap<>();
        for (String name : classes.keySet()) {
            Set<String> seen = new HashSet<>();
            for (String cur = name; cur != null && seen.add(cur); ) {
                out.computeIfAbsent(cur, k -> new ArrayList<>()).add(name);
                UnreachableClassFile.Cls c = classes.get(cur);
                cur = c != null ? c.superName() : null;
            }
        }
        return out;
    }

    static boolean isSuperChainSafeForField(String subClass, String sup, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<String>> subtypes,
            Map<String, Set<String>> cache) {
        Set<String> read = cache.get(subClass);
        if (read == null) {
            read = collectSuperReadFields(subClass, sup, classes, subtypes);
            cache.put(subClass, read);
        }
        return read != UNSAFE && !read.contains(fk);
    }

    private static Set<String> collectSuperReadFields(String subClass, String sup,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<String>> subtypes) {
        Set<String> visited = new HashSet<>(), read = new HashSet<>();
        for (String cur = sup; cur != null && !"java/lang/Object".equals(cur); ) {
            UnreachableClassFile.Cls sc = classes.get(cur);
            if (sc == null) return UNSAFE;
            for (UnreachableClassFile.Mth m : sc.methods()) {
                if (!"<init>".equals(m.name())) continue;
                if (!scanMethod(cur, m, subClass, classes, subtypes, visited, read)) return UNSAFE;
            }
            cur = sc.superName();
        }
        return read;
    }

    private static boolean scanMethod(String owner, UnreachableClassFile.Mth m, String subClass,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<String>> subtypes,
            Set<String> visited, Set<String> read) {
        if (!visited.add(owner + "#" + m.sig())) return true;
        UnreachableClassFile.Cls oc = classes.get(owner);
        String oSup = oc != null ? oc.superName() : null;
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = null;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 178 || op == 180) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) read.add(fk);
            } else if (op == 83 && !(i > 0 && ((insns.get(i - 1).op() == 183
                    && "<init>".equals(insns.get(i - 1).name())
                    && !UnreachableHierarchy.isSubtype(subClass, insns.get(i - 1).owner(), classes))
                    || insns.get(i - 1).strConst() != null))) {
                return false;
            } else if ((op == 179 || op == 181) && UnreachableNonNullInit.typeMayAccept(
                    ins.desc(), subClass, classes)) {
                return false;
            } else if (op == 184) {
                if (targets == null) targets = UnreachableHierarchy.allBranchTargets(m);
                if (callMayPassThis(insns, i, targets, subClass, classes)) return false;
            } else if (op == 183) {
                if ("<init>".equals(ins.name())) {
                    if (ins.owner().equals(owner)) {
                        UnreachableClassFile.Mth dm = oc != null ? oc.bySig().get(ins.name() + ins.desc()) : null;
                        if (dm == null || !scanMethod(owner, dm, subClass, classes, subtypes, visited, read)) {
                            return false;
                        }
                    } else if (!ins.owner().equals(oSup)) {
                        if (targets == null) targets = UnreachableHierarchy.allBranchTargets(m);
                        if (callMayPassThis(insns, i, targets, subClass, classes)) return false;
                    }
                } else {
                    if (targets == null) targets = UnreachableHierarchy.allBranchTargets(m);
                    if (callMayPassThis(insns, i, targets, subClass, classes)) return false;
                    if (UnreachableHierarchy.isSubtype(subClass, ins.owner(), classes)
                            && !scanResolved(ins.owner(), ins.name() + ins.desc(), subClass,
                                    classes, subtypes, visited, read)) return false;
                }
            } else if (op == 182 || op == 185) {
                if (targets == null) targets = UnreachableHierarchy.allBranchTargets(m);
                if (callMayPassThis(insns, i, targets, subClass, classes)) return false;
                if (UnreachableHierarchy.isSubtype(subClass, ins.owner(), classes)) {
                    for (String cand : subtypes.getOrDefault(subClass, List.of())) {
                        if (!scanResolved(cand, ins.name() + ins.desc(), subClass,
                                classes, subtypes, visited, read)) return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean scanResolved(String cls, String sig, String subClass,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<String>> subtypes,
            Set<String> visited, Set<String> read) {
        String res = UnreachableHierarchy.resolveMethod(cls, sig, classes);
        UnreachableClassFile.Mth tm = res != null ? UnreachableFreshInstanceProofs.methodOf(res, classes) : null;
        if (tm == null) return false;
        return scanMethod(res.substring(0, res.indexOf('#')), tm, subClass, classes, subtypes, visited, read);
    }

    private static boolean callMayPassThis(List<UnreachableClassFile.Insn> insns, int callIdx,
            Set<Integer> targets, String subClass, Map<String, UnreachableClassFile.Cls> classes) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(insns.get(callIdx).desc());
        for (int p = 0; p < pds.size(); p++) {
            if (!UnreachableNonNullInit.typeMayAccept(pds.get(p), subClass, classes)) continue;
            int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, p, pds.size(), targets);
            if (pos < 0 || !exprCannotBeSubtype(insns.get(pos), subClass, classes)) return true;
        }
        return false;
    }

    private static boolean exprCannotBeSubtype(UnreachableClassFile.Insn ins, String subClass,
            Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        if (op == 1 || ins.strConst() != null || ins.classConst() != null) return true;
        if (op == 184) {
            int rp = ins.desc().indexOf(')');
            String ret = rp >= 0 ? ins.desc().substring(rp + 1) : "";
            if (ret.startsWith("L")) {
                String rc = ret.substring(1, ret.length() - 1);
                return !"java/lang/Object".equals(rc)
                        && !UnreachableHierarchy.isSubtype(subClass, rc, classes);
            }
        }
        if (op == 183 && "<init>".equals(ins.name())) {
            return !UnreachableHierarchy.isSubtype(subClass, ins.owner(), classes);
        }
        return false;
    }
}
