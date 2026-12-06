import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR proof that an instance method {@code C#m} has no caller that can dispatch to it:
 * every virtual call site whose receiver could be a class resolving {@code m} to {@code C#m} is a
 * zero-argument {@code this.m()} inside a method {@code B#n} that never runs on such a receiver,
 * because each of those classes resolves {@code n} to another method and nothing calls {@code B#n}
 * through {@code invokespecial}. No {@code invokespecial} reaches {@code C#m} and it overrides no
 * JDK method. Rule {@code shadowed-caller}: the caller is shadowed by an override.
 */
final class UnreachableShadowedCallerProofs {
    private UnreachableShadowedCallerProofs() { }

    private record Site(UnreachableClassFile.Cls cls, UnreachableClassFile.Mth mth, int idx) { }

    private static Map<String, UnreachableClassFile.Cls> cachedFor;
    private static Set<String> cached;

    static synchronized Set<String> findBlocked(Map<String, UnreachableClassFile.Cls> classes) {
        if (cachedFor != classes) {
            cached = compute(classes);
            cachedFor = classes;
        }
        return cached;
    }

    private static Set<String> compute(Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, List<Site>> virtualSites = new HashMap<>();
        Set<String> specialTargets = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                List<UnreachableClassFile.Insn> insns = m.insns();
                for (int i = 0; i < insns.size(); i++) {
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() == 182 || ins.op() == 185) virtualSites.computeIfAbsent(
                            ins.name() + ins.desc(), k -> new ArrayList<>()).add(new Site(c, m, i));
                    else if (ins.op() == 183) {
                        String res = UnreachableHierarchy.resolveMethod(
                                ins.owner(), ins.name() + ins.desc(), classes);
                        specialTargets.add(res != null ? res : ins.owner() + "#" + ins.name() + ins.desc());
                    }
                }
            }
        }
        Set<String> blocked = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(c.name())
                    || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                String mkey = c.name() + "#" + m.sig();
                if ((m.access() & (UnreachableClassFile.ACC_STATIC | UnreachableClassFile.ACC_ABSTRACT)) != 0
                        || m.name().startsWith("<") || specialTargets.contains(mkey)
                        || UnreachableHierarchy.isExternalOverride(c.name(), m.name(), m.desc(), classes)) continue;
                List<String> receivers = resolvingTo(mkey, m.sig(), c.name(), classes);
                if (allShadowed(receivers, virtualSites.getOrDefault(m.sig(), List.of()), specialTargets, classes)) {
                    blocked.add(mkey);
                }
            }
        }
        return blocked;
    }

    /** Every class that is {@code cls} or a subtype of it and resolves {@code sig} to {@code mkey}. */
    private static List<String> resolvingTo(String mkey, String sig, String cls,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<String> out = new ArrayList<>();
        for (String x : classes.keySet()) {
            if (UnreachableHierarchy.isSubtype(x, cls, classes)
                    && mkey.equals(UnreachableHierarchy.resolveMethod(x, sig, classes))) out.add(x);
        }
        return out;
    }

    private static boolean allShadowed(List<String> receivers, List<Site> sites,
            Set<String> specialTargets, Map<String, UnreachableClassFile.Cls> classes) {
        boolean anySite = false;
        for (Site s : sites) {
            UnreachableClassFile.Insn ins = s.mth().insns().get(s.idx());
            boolean reaches = false;
            for (String x : receivers) reaches |= UnreachableHierarchy.isSubtype(x, ins.owner(), classes);
            if (!reaches) continue;
            anySite = true;
            if (!ins.desc().startsWith("()") || s.idx() == 0
                    || s.mth().insns().get(s.idx() - 1).op() != 42 || storesSlotZero(s.mth())
                    || (s.mth().access() & (UnreachableClassFile.ACC_STATIC | 0x0002)) != 0) return false;
            String caller = s.cls().name() + "#" + s.mth().sig();
            if (specialTargets.contains(caller)) return false;
            for (String x : receivers) {
                if (UnreachableHierarchy.isSubtype(x, s.cls().name(), classes)
                        && caller.equals(UnreachableHierarchy.resolveMethod(x, s.mth().sig(), classes))) {
                    return false;
                }
            }
        }
        return anySite;
    }

    private static boolean storesSlotZero(UnreachableClassFile.Mth m) {
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() == 75 || (ins.op() == 58 && ins.intVal() == 0)) return true;
        }
        return false;
    }
}
