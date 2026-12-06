import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR proof narrowing single-interface classes produced only by factory methods whose
 * sole consumer passes the return value straight into a leaf holder's constructor and private field.
 */
final class UnreachableWrappedIfaceProofs {
    private UnreachableWrappedIfaceProofs() { }

    static void findNarrowSigs(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Map<String, Set<String>> narrowIface) {
        Map<String, List<CallSite>> callsBySig = indexCalls(classes, reachable);
        Map<String, Set<String>> holderCache = new HashMap<>();
        Set<String> ignoredArg0 = findUnusedFirstRefArg(classes);
        for (String clsName : instantiated) {
            if (narrowIface.containsKey(clsName) || UnreachableAnalyzer.isThirdParty(clsName)
                    || ldcClasses.contains(clsName)) continue;
            UnreachableClassFile.Cls c = classes.get(clsName);
            if (c == null || !"java/lang/Object".equals(c.superName())
                    || (c.access() & (UnreachableClassFile.ACC_INTERFACE
                            | UnreachableClassFile.ACC_ABSTRACT)) != 0
                    || hasLiveSubtype(clsName, instantiated, classes)
                    || c.interfaces().size() != 1) continue;
            String iface = c.interfaces().get(0);
            UnreachableClassFile.Cls ic = classes.get(iface);
            if (ic == null || !ic.interfaces().isEmpty()) continue;
            Set<String> allowed = analyzeWrapped(clsName, iface, classes, reachable,
                    instantiated, ldcClasses, callsBySig, holderCache, ignoredArg0);
            if (allowed != null) narrowIface.put(clsName, allowed);
        }
    }

    private static Set<String> analyzeWrapped(String clsName, String iface,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses,
            Map<String, List<CallSite>> callsBySig, Map<String, Set<String>> holderCache,
            Set<String> ignoredArg0) {
        String cDesc = "L" + clsName + ";", aDesc = "[L" + clsName + ";", iDesc = "L" + iface + ";";
        Set<String> selfCalled = new HashSet<>(), producers = new HashSet<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            if (owner.equals(clsName)) {
                if (UnreachableEscapeProofs.isObjectMethod(m.name(), m.desc())) continue;
                if (!UnreachableEscapeStepper.verifyMethod(
                        owner, m, clsName, cDesc, aDesc, iface, null, selfCalled, ignoredArg0)) {
                    return null;
                }
            } else if (mentions(m, clsName, cDesc)) {
                if (!UnreachableWrappedIfaceStepper.checkExternalProducer(m, clsName, iDesc, cDesc)) return null;
                producers.add(mkey);
            }
        }
        if (producers.isEmpty()) return null;
        Set<HolderParam> targets = new HashSet<>();
        for (String pkey : producers) {
            if (!collectConsumerHolders(pkey, iface, classes, callsBySig, targets)) return null;
        }
        if (targets.isEmpty()) return null;
        Set<String> allowed = new HashSet<>(selfCalled);
        for (HolderParam hp : targets) {
            Set<String> hCalls = holderInvoked(
                    hp, iface, classes, reachable, instantiated, ldcClasses, holderCache);
            if (hCalls == null) return null;
            allowed.addAll(hCalls);
        }
        return Set.copyOf(allowed);
    }

    private static boolean collectConsumerHolders(String pkey, String iface,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<CallSite>> callsBySig,
            Set<HolderParam> targets) {
        int h = pkey.indexOf('#');
        String pOwner = pkey.substring(0, h), pSig = pkey.substring(h + 1);
        Set<String> callerKeys = new HashSet<>();
        for (CallSite cs : callsBySig.getOrDefault(pSig, List.of())) {
            int op = cs.ins().op();
            if (op == 183) {
                if (cs.ins().owner().equals(pOwner)) return false;
                continue;
            }
            if ((op == 182 || op == 185) && UnreachableHierarchy.isSubtype(pOwner, cs.ins().owner(), classes)
                    && pkey.equals(UnreachableHierarchy.resolveMethod(pOwner, pSig, classes))) {
                callerKeys.add(cs.ck());
            }
        }
        if (callerKeys.isEmpty()) return false;
        for (String ck : callerKeys) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (cm == null || !UnreachableWrappedIfaceStepper.traceRelayToHolder(
                    cm, pOwner, pSig, iface, classes, targets)) return false;
        }
        return true;
    }

    private static Set<String> holderInvoked(HolderParam hp, String iface,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Map<String, Set<String>> cache) {
        String key = hp.holder() + "|" + iface + "|" + hp.initSig() + "|" + hp.pIdx();
        if (cache.containsKey(key)) return cache.get(key);
        cache.put(key, null);
        if (UnreachableAnalyzer.isThirdParty(hp.holder()) || ldcClasses.contains(hp.holder())
                || !instantiated.contains(hp.holder()) || hasLiveSubtype(hp.holder(), instantiated, classes)) {
            return null;
        }
        Set<String> initFlds = new HashSet<>(), invoked = new HashSet<>();
        String iDesc = "L" + iface + ";";
        for (String mk : reachable) {
            int hash = mk.indexOf('#');
            String owner = mk.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            if (!owner.equals(hp.holder())) {
                for (UnreachableClassFile.Insn ins : m.insns()) {
                    if (ins.op() == 180 || ins.op() == 181) {
                        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                        if (fk != null && fk.startsWith(hp.holder() + "#") && iDesc.equals(ins.desc())) return null;
                    }
                }
            } else if ("<init>".equals(m.name()) && !m.sig().equals(hp.initSig())) {
                for (UnreachableClassFile.Insn ins : m.insns()) {
                    if (ins.op() == 181 && iDesc.equals(ins.desc())) return null;
                }
            }
        }
        UnreachableClassFile.Mth ctor = UnreachableFreshInstanceProofs.methodOf(
                hp.holder() + "#" + hp.initSig(), classes);
        if (ctor == null || !UnreachableWrappedIfaceStepper.scanHolder(
                hp.holder(), ctor, hp.pIdx(), iDesc, classes, initFlds, invoked, true)) return null;
        if (initFlds.size() != 1) return null;
        String fld = initFlds.iterator().next();
        for (String mk : reachable) {
            if (!mk.startsWith(hp.holder() + "#") || mk.equals(hp.holder() + "#" + hp.initSig())) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m != null && !UnreachableWrappedIfaceStepper.scanHolder(
                    hp.holder(), m, -1, iDesc, classes, Set.of(fld), invoked, false)) return null;
        }
        Set<String> res = Set.copyOf(invoked);
        cache.put(key, res);
        return res;
    }

    private static boolean mentions(UnreachableClassFile.Mth m, String clsName, String cDesc) {
        if (m.desc().contains(cDesc)) return true;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (clsName.equals(ins.owner()) || (ins.desc() != null && ins.desc().contains(cDesc))) return true;
        }
        return false;
    }

    static Map<String, List<CallSite>> indexCalls(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable) {
        Map<String, List<CallSite>> map = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                UnreachableClassFile.Insn ins = m.insns().get(i);
                if (ins.op() >= 182 && ins.op() <= 185) {
                    map.computeIfAbsent(ins.name() + ins.desc(), k -> new ArrayList<>())
                            .add(new CallSite(mk, m, i, ins));
                }
            }
        }
        return map;
    }

    private static Set<String> findUnusedFirstRefArg(Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> out = new HashSet<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(c.name())
                    || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & (UnreachableClassFile.ACC_STATIC | UnreachableClassFile.ACC_NATIVE
                        | UnreachableClassFile.ACC_ABSTRACT)) != 0 || "<init>".equals(m.name())) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
                if (pds.isEmpty() || !pds.get(0).startsWith("L")) continue;
                if (ignoresSlot1AcrossSubtypes(c.name(), m.sig(), classes)) {
                    out.add(c.name() + "#" + m.sig());
                }
            }
        }
        return out;
    }

    private static boolean ignoresSlot1AcrossSubtypes(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        boolean saw = false;
        int skip = UnreachableClassFile.ACC_INTERFACE | UnreachableClassFile.ACC_ABSTRACT;
        int blockedAcc = UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE;
        for (UnreachableClassFile.Cls sub : classes.values()) {
            if (!UnreachableHierarchy.isSubtype(sub.name(), owner, classes)) continue;
            if (UnreachableAnalyzer.isThirdParty(sub.name())) return false;
            if ((sub.access() & skip) != 0) continue;
            String rk = UnreachableHierarchy.resolveMethod(sub.name(), sig, classes);
            UnreachableClassFile.Mth impl = rk == null ? null
                    : UnreachableFreshInstanceProofs.methodOf(rk, classes);
            if (impl == null || (impl.access() & blockedAcc) != 0
                    || UnreachableBounds.hasWide(impl.insns())) return false;
            saw = true;
            for (UnreachableClassFile.Insn ins : impl.insns()) {
                if (Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(ins))) return false;
            }
        }
        return saw;
    }

    static boolean hasLiveSubtype(String cls, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String ic : instantiated) {
            if (!ic.equals(cls) && UnreachableHierarchy.isSubtype(ic, cls, classes)) return true;
        }
        return false;
    }

    record CallSite(String ck, UnreachableClassFile.Mth mth, int idx, UnreachableClassFile.Insn ins) { }
    record HolderParam(String holder, String initSig, int pIdx) { }
}
