import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Helper predicates for {@link UnreachableCatchProofs}: exception-type classification, JDK
 * checked-exception reflection lookup, safe array/receiver/reflect checks, and closed static-array
 * and {@code Class}-field summaries.
 */
final class UnreachableCatchHelpers {
    private static final int ACC_PUBLIC = 0x0001;
    private static final Map<String, Boolean> CHECKED_CACHE = new HashMap<>();

    private UnreachableCatchHelpers() { }

    static boolean isSafeCallAny(List<UnreachableClassFile.Insn> insns, int i, int op,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Set<String> nonNullFields, Map<String, Set<String>> classFields,
            Set<String> noThrowAny, Map<String, List<String>> dispatchCache) {
        UnreachableClassFile.Insn ins = insns.get(i);
        if (op == 182 && "java/lang/Class".equals(ins.owner()) && "newInstance".equals(ins.name())
                && "()Ljava/lang/Object;".equals(ins.desc())) {
            return isSafeClassNewInstance(insns, i, targets, classes, classFields, noThrowAny);
        }
        if (op == 183 && "java/lang/Object".equals(ins.owner()) && "<init>".equals(ins.name())) {
            return i > 0 && !targets.contains(ins.pc()) && insns.get(i - 1).op() == 42;
        }
        if (op != 184 && !hasSafeReceiver(insns, i, targets, classes, nonNullFields)) return false;
        if (!classes.containsKey(ins.owner())) return false;
        List<String> callees = UnreachableNonNullProofs.resolveTargets(
                ins, op, classes, instantiated, dispatchCache);
        if (callees.isEmpty()) return false;
        for (String tk : callees) if (!noThrowAny.contains(tk)) return false;
        return true;
    }

    private static boolean hasSafeReceiver(List<UnreachableClassFile.Insn> insns, int callIdx,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> nonNullFields) {
        int arity = UnreachableHierarchy.countArgs(insns.get(callIdx).desc());
        int pos = callIdx - 1;
        for (int a = 0; a < arity; a++) {
            if (pos < 0 || targets.contains(insns.get(pos).pc())) return false;
            int pop = insns.get(pos).op();
            if (pop == 180 && pos >= 1 && !targets.contains(insns.get(pos - 1).pc())
                    && insns.get(pos - 1).op() == 42) pos -= 2;
            else if (pop >= 1 && pop <= 45) pos--;
            else return false;
        }
        if (pos < 0) return false;
        UnreachableClassFile.Insn rec = insns.get(pos);
        if (rec.op() == 42) return true;
        if (rec.op() == 180 && pos >= 1 && !targets.contains(rec.pc()) && insns.get(pos - 1).op() == 42) {
            String fk = UnreachableHierarchy.resolveField(rec.owner(), rec.name(), rec.desc(), classes);
            return fk != null && (nonNullFields.contains(fk)
                    || guardedNonNullBefore(insns, pos - 1, fk, classes));
        }
        return false;
    }

    private static boolean guardedNonNullBefore(List<UnreachableClassFile.Insn> insns, int before,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        if (before < 3) return false;
        UnreachableClassFile.Insn br = insns.get(before - 1);
        UnreachableClassFile.Insn gf = insns.get(before - 2);
        return br.op() == 198 && gf.op() == 180 && insns.get(before - 3).op() == 42
                && fk.equals(UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes))
                && br.branchTargets()[0] > insns.get(before).pc();
    }

    private static boolean isSafeClassNewInstance(List<UnreachableClassFile.Insn> insns, int i,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Set<String>> classFields, Set<String> noThrowAny) {
        if (i < 2 || targets.contains(insns.get(i).pc()) || insns.get(i - 2).op() != 42
                || insns.get(i - 1).op() != 180) return false;
        UnreachableClassFile.Insn gf = insns.get(i - 1);
        String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
        Set<String> targetsCls = fk != null ? classFields.get(fk) : null;
        if (targetsCls == null || targetsCls.isEmpty()) return false;
        for (String cn : targetsCls) {
            UnreachableClassFile.Cls tc = classes.get(cn);
            if (tc == null || (tc.access() & ACC_PUBLIC) == 0 || (tc.access()
                    & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_INTERFACE)) != 0) {
                return false;
            }
            UnreachableClassFile.Mth ctor = tc.bySig().get("<init>()V");
            if (ctor == null || (ctor.access() & ACC_PUBLIC) == 0
                    || !noThrowAny.contains(cn + "#<init>()V")) return false;
        }
        return true;
    }

    static boolean isSafeCheckcastAfterNewInstance(List<UnreachableClassFile.Insn> insns,
            int i, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Set<String>> classFields) {
        if (i < 3 || insns.get(i - 1).op() != 182 || !"java/lang/Class".equals(insns.get(i - 1).owner())
                || !"newInstance".equals(insns.get(i - 1).name())
                || insns.get(i - 2).op() != 180 || insns.get(i - 3).op() != 42) return false;
        UnreachableClassFile.Insn gf = insns.get(i - 2);
        String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
        Set<String> clsSet = fk != null ? classFields.get(fk) : null;
        if (clsSet == null || clsSet.isEmpty()) return false;
        for (String cn : clsSet) {
            if (!UnreachableHierarchy.isSubtype(cn, insns.get(i).owner(), classes)) return false;
        }
        return true;
    }

    static boolean isSafeArrayOp(List<UnreachableClassFile.Insn> insns, int i, int op,
            Set<Integer> targets, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Integer> staticArrLens, Map<Integer, int[]> loopBounds) {
        if (op == 83) return isSafeFreshStringArrayStore(insns, i, targets);
        if (op >= 46 && op <= 53) {
            Integer upper = UnreachableBitmaskProofs.bitmaskUpperAt(insns, i - 1, targets);
            if (upper == null || i < 4 || UnreachableBounds.anyTarget(insns, targets, i - 3, i)
                    || insns.get(i - 4).op() != 178) return false;
            UnreachableClassFile.Insn gs = insns.get(i - 4);
            Integer len = staticArrLens.get(UnreachableHierarchy.resolveField(
                    gs.owner(), gs.name(), gs.desc(), classes));
            return len != null && upper < len;
        }
        int off = (i >= 4 && insns.get(i - 1).op() == 145) ? 4 : 3;
        if (i < off || UnreachableBounds.anyTarget(insns, targets, i - off + 1, i)
                || insns.get(i - off).op() != 178) return false;
        UnreachableClassFile.Insn gs = insns.get(i - off);
        Integer len = staticArrLens.get(UnreachableHierarchy.resolveField(
                gs.owner(), gs.name(), gs.desc(), classes));
        Integer idxSlot = UnreachableHierarchy.intLoadSlot(insns.get(i - off + 1));
        int[] lb = idxSlot != null ? loopBounds.get(idxSlot) : null;
        return len != null && lb != null && i >= lb[0] && i < lb[1] && lb[2] < len;
    }

    private static boolean isSafeFreshStringArrayStore(List<UnreachableClassFile.Insn> insns,
            int i, Set<Integer> targets) {
        if (i < 4 || insns.get(i - 1).strConst() == null
                || UnreachableBounds.anyTarget(insns, targets, i - 3, i)) return false;
        Integer idx = UnreachableHierarchy.intConstOf(insns.get(i - 2));
        if (idx == null || idx < 0 || insns.get(i - 3).op() != 89) return false;
        for (int k = i - 4; k >= Math.max(1, i - 20); k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            if (insns.get(k).op() == 189 && "java/lang/String".equals(insns.get(k).owner())) {
                Integer len = UnreachableHierarchy.intConstOf(insns.get(k - 1));
                return len != null && idx < len;
            }
        }
        return false;
    }

    static boolean externalMayThrowChecked(String owner, String name, String desc,
            String catchType) {
        try {
            ClassLoader cld = UnreachableCatchHelpers.class.getClassLoader();
            Class<?> cl = Class.forName(owner.replace('/', '.'), false, cld);
            Class<?> ct = Class.forName(catchType.replace('/', '.'), false, cld);
            if ("<init>".equals(name)) {
                for (Constructor<?> c : cl.getDeclaredConstructors()) {
                    if (ctorDesc(c).equals(desc)) return anyCompatible(c.getExceptionTypes(), ct);
                }
                return true;
            }
            Boolean res = methodMayThrow(cl, name, desc, ct);
            return res == null || res;
        } catch (Throwable unavailable) {
            return true;
        }
    }

    private static Boolean methodMayThrow(Class<?> cl, String name, String desc, Class<?> ct) {
        for (Method m : cl.getDeclaredMethods()) {
            if (m.getName().equals(name) && UnreachableHierarchy.methodDesc(m).equals(desc)) {
                return anyCompatible(m.getExceptionTypes(), ct);
            }
        }
        Boolean found = null;
        if (cl.getSuperclass() != null) found = methodMayThrow(cl.getSuperclass(), name, desc, ct);
        if (Boolean.FALSE.equals(found)) return Boolean.FALSE;
        for (Class<?> ifc : cl.getInterfaces()) {
            Boolean sub = methodMayThrow(ifc, name, desc, ct);
            if (Boolean.FALSE.equals(sub)) return Boolean.FALSE;
            if (sub != null) found = sub;
        }
        return found;
    }

    private static boolean anyCompatible(Class<?>[] exs, Class<?> ct) {
        for (Class<?> e : exs) if (ct.isAssignableFrom(e) || e.isAssignableFrom(ct)) return true;
        return false;
    }

    static boolean isNonErrorException(String ct, Map<String, UnreachableClassFile.Cls> classes) {
        if ("java/lang/Throwable".equals(ct) || "java/lang/Error".equals(ct)) return false;
        if (classes.containsKey(ct)) return !UnreachableHierarchy.isSubtype(ct, "java/lang/Error", classes);
        try {
            Class<?> c = Class.forName(ct.replace('/', '.'), false,
                    UnreachableCatchHelpers.class.getClassLoader());
            return Exception.class.isAssignableFrom(c);
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean isCheckedException(String ct, Map<String, UnreachableClassFile.Cls> classes) {
        return CHECKED_CACHE.computeIfAbsent(ct, k -> {
            if ("java/lang/Exception".equals(k) || "java/lang/RuntimeException".equals(k)) return false;
            if (classes.containsKey(k)) {
                return !UnreachableHierarchy.isSubtype(k, "java/lang/RuntimeException", classes);
            }
            try {
                Class<?> c = Class.forName(k.replace('/', '.'), false,
                        UnreachableCatchHelpers.class.getClassLoader());
                return Exception.class.isAssignableFrom(c) && !RuntimeException.class.isAssignableFrom(c);
            } catch (Throwable t) {
                return false;
            }
        });
    }

    static Map<String, Integer> findStaticArrayLens(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> lens = new HashMap<>();
        Set<String> bad = new HashSet<>();
        for (String mk : reachable) {
            String co = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 179 || !insns.get(i).desc().startsWith("[")) {
                    continue;
                }
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null || bad.contains(fk)) continue;
                Integer len = (co.equals(fk.substring(0, fk.indexOf('#'))) && "<clinit>".equals(m.name())
                        && i >= 2 && (insns.get(i - 1).op() == 188 || insns.get(i - 1).op() == 189))
                        ? UnreachableHierarchy.intConstOf(insns.get(i - 2)) : null;
                if (len == null || len <= 0 || lens.containsKey(fk)) { bad.add(fk); lens.remove(fk); }
                else lens.put(fk, len);
            }
        }
        return lens;
    }

    static Map<String, Set<String>> findClosedClassFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Set<String>> out = new HashMap<>();
        Set<String> bad = new HashSet<>();
        Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls = null;
        for (String mk : reachable) {
            String co = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181
                        || !"Ljava/lang/Class;".equals(insns.get(i).desc())) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null || bad.contains(fk)) continue;
                if (initCalls == null) {
                    initCalls = UnreachableFieldRangeProofs.indexInitCalls(classes, reachable, cfgs);
                }
                Set<String> vals = resolveClassFieldWrite(co, m, insns, i, classes, initCalls);
                if (vals == null || vals.isEmpty()) { bad.add(fk); out.remove(fk); }
                else out.computeIfAbsent(fk, k -> new LinkedHashSet<>()).addAll(vals);
            }
        }
        return out;
    }

    private static Set<String> resolveClassFieldWrite(String co, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int i, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<UnreachableFieldRangeProofs.InitSite>> initCalls) {
        if (i < 2 || insns.get(i - 2).op() != 42) return null;
        if (insns.get(i - 1).classConst() != null) return Set.of(insns.get(i - 1).classConst());
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
        if (slot == null || !"<init>".equals(m.name())) return null;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        int pIdx = -1, s = 1;
        for (int p = 0; p < pds.size(); p++) {
            if (s == slot && "Ljava/lang/Class;".equals(pds.get(p))) { pIdx = p; break; }
            s += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        if (pIdx < 0) return null;
        List<UnreachableFieldRangeProofs.InitSite> sites = initCalls.getOrDefault(co + "#" + m.sig(), List.of());
        if (sites.isEmpty()) return null;
        Set<String> out = new LinkedHashSet<>();
        for (UnreachableFieldRangeProofs.InitSite site : sites) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(site.ck(), classes);
            List<UnreachableClassFile.Insn> cIns = cm.insns();
            int pos = site.ci() - (pds.size() - pIdx);
            if (pos < 0 || cIns.get(pos).classConst() == null) return null;
            out.add(cIns.get(pos).classConst());
        }
        return out;
    }

    private static String ctorDesc(Constructor<?> c) {
        StringBuilder sb = new StringBuilder("(");
        for (Class<?> p : c.getParameterTypes()) sb.append(UnreachableHierarchy.typeDesc(p));
        return sb.append(")V").toString();
    }
}
