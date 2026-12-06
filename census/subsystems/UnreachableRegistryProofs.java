import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR closed {@code Class} registry-map virtual dispatch narrowing: proves virtual
 * hooks invoked solely via reflectively constructed registry entries, key-guarded
 * {@code this.getClass()} lookups, or narrower static subtypes unreachable on unregistered classes.
 */
final class UnreachableRegistryProofs {
    private UnreachableRegistryProofs() { }

    static RegistryResult analyze(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) {
            return RegistryResult.EMPTY;
        }
        Map<String, Set<String>> valMaps = new HashMap<>();
        Map<String, Set<String>> keyMaps = new HashMap<>();
        UnreachableRegistryMaps.findClosedClassMaps(classes, reachable, cfgs, valMaps, keyMaps);
        if (valMaps.isEmpty() && keyMaps.isEmpty()) return RegistryResult.EMPTY;
        Map<String, Set<String>> keyLookupFns =
                UnreachableRegistryMaps.findKeyLookupMethods(classes, reachable, keyMaps);
        Map<String, List<CallSite>> callsBySig = new HashMap<>();
        Set<String> candidateSigs = new HashSet<>();
        indexCalls(classes, reachable, cfgs, valMaps, keyLookupFns, callsBySig, candidateSigs);
        if (candidateSigs.isEmpty()) return RegistryResult.EMPTY;
        Map<String, Set<String>> allowedVirtual = new HashMap<>();
        List<FreshLoad> freshLoads = new ArrayList<>();
        for (UnreachableClassFile.Cls base : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(base.name())) continue;
            if (!hasMultipleConcreteSubtypes(base.name(), instantiated, classes)) continue;
            for (UnreachableClassFile.Mth m : base.methods()) {
                if (!candidateSigs.contains(m.sig())) continue;
                if ((m.access() & (UnreachableClassFile.ACC_STATIC
                        | UnreachableClassFile.ACC_ABSTRACT)) != 0) continue;
                if ("<init>".equals(m.name()) || "<clinit>".equals(m.name())) continue;
                if (UnreachableHierarchy.isExternalOverride(base.name(), m.name(), m.desc(), classes)) {
                    continue;
                }
                analyzeDispatch(base, m, classes, instantiated, callsBySig,
                        valMaps, keyLookupFns, allowedVirtual, freshLoads);
            }
        }
        return new RegistryResult(allowedVirtual, List.copyOf(freshLoads));
    }

    private static void indexCalls(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Set<String>> valMaps,
            Map<String, Set<String>> keyLookupFns, Map<String, List<CallSite>> callsBySig,
            Set<String> candidateSigs) {
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            boolean touchesReg = false;
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op == 178 && !valMaps.isEmpty()) {
                    String fk = UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null && valMaps.containsKey(fk)) touchesReg = true;
                } else if (op == 182 || op == 183) {
                    String sig = ins.name() + ins.desc();
                    callsBySig.computeIfAbsent(sig, k -> new ArrayList<>())
                            .add(new CallSite(ck, cm, i, ins));
                    if (op == 182 && !keyLookupFns.isEmpty()) {
                        String rk = UnreachableHierarchy.resolveMethod(ins.owner(), sig, classes);
                        if (rk != null && keyLookupFns.containsKey(rk)) touchesReg = true;
                    }
                }
            }
            if (touchesReg) {
                for (int i = 0; i < insns.size(); i++) {
                    if (cfg.live().get(i) && insns.get(i).op() == 182) {
                        candidateSigs.add(insns.get(i).name() + insns.get(i).desc());
                    }
                }
            }
        }
    }

    private static void analyzeDispatch(UnreachableClassFile.Cls base, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<CallSite>> callsBySig, Map<String, Set<String>> valMaps,
            Map<String, Set<String>> keyLookupFns, Map<String, Set<String>> allowedVirtual,
            List<FreshLoad> freshLoads) {
        String bName = base.name(), sig = m.sig();
        Set<String> allowed = new LinkedHashSet<>(), extraSubs = new LinkedHashSet<>();
        Set<String> freshReg = new LinkedHashSet<>();
        String freshCtor = null;
        int sites = 0;
        boolean sawRegistry = false;
        for (CallSite cs : callsBySig.getOrDefault(sig, List.of())) {
            UnreachableClassFile.Insn ins = cs.ins();
            if (!UnreachableHierarchy.isSubtype(ins.owner(), bName, classes)
                    && !UnreachableHierarchy.isSubtype(bName, ins.owner(), classes)) continue;
            sites++;
            String co = cs.ck().substring(0, cs.ck().indexOf('#'));
            if (ins.op() == 183) {
                if (co.equals(bName) || !cs.cm().sig().equals(sig)
                        || !UnreachableHierarchy.isSubtype(co, bName, classes)) return;
                continue;
            }
            if (!ins.owner().equals(bName) && UnreachableHierarchy.isSubtype(ins.owner(), bName, classes)) {
                for (String ic : instantiated) {
                    if (UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)) {
                        allowed.add(ic);
                        extraSubs.add(ic);
                    }
                }
                continue;
            }
            if (!ins.owner().equals(bName)) return;
            FreshSite fs = matchReflectiveSite(cs.cm().insns(), cs.idx(), bName, classes, valMaps);
            if (fs != null) {
                sawRegistry = true;
                allowed.addAll(fs.classes());
                freshReg.addAll(fs.classes());
                freshCtor = freshCtor == null || freshCtor.equals(fs.ctorDesc()) ? fs.ctorDesc() : "";
                continue;
            }
            Set<String> kg = matchKeyGuardedThis(co, cs.cm(), cs.cm().insns(), cs.idx(),
                    bName, keyLookupFns, classes);
            if (kg != null) { sawRegistry = true; allowed.addAll(kg); continue; }
            return;
        }
        if (sites == 0 || !sawRegistry) return;
        int totalConcrete = 0;
        for (String ic : instantiated) if (UnreachableHierarchy.isSubtype(ic, bName, classes)) totalConcrete++;
        if (allowed.size() >= totalConcrete) return;
        for (String hSig : findExclusiveHooks(base, m, classes, callsBySig)) {
            allowedVirtual.put(bName + "#" + hSig, Set.copyOf(allowed));
            if (!freshReg.isEmpty() && freshCtor != null && !freshCtor.isEmpty()) {
                freshLoads.add(new FreshLoad(bName, sig, hSig, Set.copyOf(freshReg),
                        Set.copyOf(extraSubs), freshCtor));
            }
        }
    }

    private static FreshSite matchReflectiveSite(List<UnreachableClassFile.Insn> insns, int callIdx,
            String baseCls, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Set<String>> valMaps) {
        int rIdx = callIdx - 1 - UnreachableHierarchy.countArgs(insns.get(callIdx).desc());
        if (rIdx < 0) return null;
        Integer rSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(rIdx));
        if (rSlot == null) return null;
        Set<String> reg = null;
        String ctorDesc = null;
        for (int i = 0; i < insns.size(); i++) {
            Integer st = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i));
            if (st == null || !st.equals(rSlot) || (i > 0 && insns.get(i - 1).op() == 1)) continue;
            FreshSite fs = matchNewInstanceStore(insns, i, baseCls, classes, valMaps);
            if (fs == null) return null;
            if (reg == null) { reg = fs.classes(); ctorDesc = fs.ctorDesc(); }
            else if (!reg.equals(fs.classes()) || !ctorDesc.equals(fs.ctorDesc())) return null;
        }
        return reg != null ? new FreshSite(reg, ctorDesc) : null;
    }

    private static FreshSite matchNewInstanceStore(List<UnreachableClassFile.Insn> insns, int stIdx,
            String baseCls, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Set<String>> valMaps) {
        if (stIdx < 4 || insns.get(stIdx - 1).op() != 192
                || !baseCls.equals(insns.get(stIdx - 1).owner())) return null;
        UnreachableClassFile.Insn ni = insns.get(stIdx - 2);
        if (ni.op() != 182 || !"newInstance".equals(ni.name())) return null;
        Integer clsSlot = null;
        String ctorDesc = null;
        if ("java/lang/Class".equals(ni.owner()) && "()Ljava/lang/Object;".equals(ni.desc())) {
            clsSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(stIdx - 3));
            ctorDesc = "()V";
        } else if ("java/lang/reflect/Constructor".equals(ni.owner())) {
            int gc = -1;
            for (int k = stIdx - 3; k >= Math.max(0, stIdx - 16); k--) {
                UnreachableClassFile.Insn ki = insns.get(k);
                if (ki.op() == 182 && "java/lang/Class".equals(ki.owner())
                        && "getConstructor".equals(ki.name())) { gc = k; break; }
            }
            if (gc < 6 || insns.get(gc - 1).op() != 83 || insns.get(gc - 2).classConst() == null
                    || insns.get(gc - 3).op() != 3 || insns.get(gc - 4).op() != 89
                    || insns.get(gc - 5).op() != 189 || insns.get(gc - 6).op() != 4) return null;
            clsSlot = gc >= 7 ? UnreachableFreshInstanceProofs.aloadSlot(insns.get(gc - 7)) : null;
            ctorDesc = "(L" + insns.get(gc - 2).classConst() + ";)V";
        }
        if (clsSlot == null) return null;
        Set<String> fromMap = null;
        for (int k = 0; k < stIdx; k++) {
            Integer cs = UnreachableFreshInstanceProofs.astoreSlot(insns.get(k));
            if (cs == null || !cs.equals(clsSlot)) continue;
            if (k < 4 || insns.get(k - 1).op() != 192
                    || !"java/lang/Class".equals(insns.get(k - 1).owner())
                    || !"get".equals(insns.get(k - 2).name())) return null;
            String mapFk = findGetStaticMapBefore(insns, k - 2, classes, valMaps);
            if (mapFk == null) return null;
            fromMap = valMaps.get(mapFk);
        }
        return fromMap != null ? new FreshSite(fromMap, ctorDesc) : null;
    }

    private static String findGetStaticMapBefore(List<UnreachableClassFile.Insn> insns, int getIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Set<String>> valMaps) {
        for (int k = getIdx - 1; k >= Math.max(0, getIdx - 8); k--) {
            if (insns.get(k).op() == 178) {
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(k).owner(), insns.get(k).name(), insns.get(k).desc(), classes);
                if (fk != null && valMaps.containsKey(fk)) return fk;
            }
        }
        return null;
    }

    private static Set<String> matchKeyGuardedThis(String co, UnreachableClassFile.Mth cm,
            List<UnreachableClassFile.Insn> insns, int callIdx, String baseCls,
            Map<String, Set<String>> keyLookupFns, Map<String, UnreachableClassFile.Cls> classes) {
        int rIdx = callIdx - 1 - UnreachableHierarchy.countArgs(insns.get(callIdx).desc());
        if (!co.equals(baseCls) || rIdx < 3 || insns.get(rIdx).op() != 42) return null;
        if (UnreachableWorldBounds.hasSubclassOverride(baseCls, cm.sig(), classes)) return null;
        for (int i = 0; i + 2 < callIdx; i++) {
            if (insns.get(i).op() != 42 || insns.get(i + 1).op() != 182) continue;
            UnreachableClassFile.Insn lk = insns.get(i + 1);
            String lkey = UnreachableHierarchy.resolveMethod(lk.owner(), lk.name() + lk.desc(), classes);
            Set<String> allowed = lkey != null ? keyLookupFns.get(lkey) : null;
            Integer slot = allowed != null ? UnreachableFreshInstanceProofs.astoreSlot(insns.get(i + 2)) : null;
            if (slot == null) continue;
            for (int j = i + 3; j + 1 < callIdx; j++) {
                if (!slot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j)))) continue;
                UnreachableClassFile.Insn br = insns.get(j + 1);
                if ((br.op() == 199 && br.branchTargets()[0] <= insns.get(callIdx).pc()
                        && j + 3 < callIdx && insns.get(j + 3).op() >= 172 && insns.get(j + 3).op() <= 177)
                        || (br.op() == 198 && br.branchTargets()[0] > insns.get(callIdx).pc())) {
                    return allowed;
                }
            }
        }
        return null;
    }

    private static Set<String> findExclusiveHooks(UnreachableClassFile.Cls base,
            UnreachableClassFile.Mth dispatch, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<CallSite>> callsBySig) {
        String bName = base.name(), dKey = bName + "#" + dispatch.sig();
        Set<String> hooks = new LinkedHashSet<>();
        for (UnreachableClassFile.Insn ins : dispatch.insns()) {
            if (ins.op() == 182 && ins.owner().equals(bName) && !dispatch.sig().equals(ins.name() + ins.desc())) {
                String hSig = ins.name() + ins.desc();
                if (onlyCalledByDispatchOrSuper(bName, dKey, hSig, classes, callsBySig)) hooks.add(hSig);
            }
        }
        return hooks;
    }

    private static boolean onlyCalledByDispatchOrSuper(String base, String dKey, String hSig,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<CallSite>> callsBySig) {
        for (CallSite cs : callsBySig.getOrDefault(hSig, List.of())) {
            UnreachableClassFile.Insn ins = cs.ins();
            if (!UnreachableHierarchy.isSubtype(ins.owner(), base, classes)
                    && !UnreachableHierarchy.isSubtype(base, ins.owner(), classes)) continue;
            if (cs.ck().equals(dKey) && ins.op() == 182 && ins.owner().equals(base)) continue;
            String co = cs.ck().substring(0, cs.ck().indexOf('#'));
            if (ins.op() == 183 && cs.cm().sig().equals(hSig)
                    && UnreachableHierarchy.isSubtype(co, base, classes)) continue;
            return false;
        }
        return true;
    }

    private static boolean hasMultipleConcreteSubtypes(String base, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        int c = 0;
        for (String ic : instantiated) {
            if (!ic.equals(base) && UnreachableHierarchy.isSubtype(ic, base, classes) && ++c >= 2) return true;
        }
        return false;
    }

    private record CallSite(String ck, UnreachableClassFile.Mth cm, int idx, UnreachableClassFile.Insn ins) { }
    private record FreshSite(Set<String> classes, String ctorDesc) { }

    record FreshLoad(String baseCls, String dispatchSig, String hookSig, Set<String> registered,
            Set<String> extraSubtypes, String ctorDesc) { }

    record RegistryResult(Map<String, Set<String>> allowedVirtual, List<FreshLoad> freshLoads) {
        static final RegistryResult EMPTY = new RegistryResult(Map.of(), List.of());

        boolean allowVirtual(String ic, String callOwner, String sig) {
            Set<String> allowed = allowedVirtual.get(callOwner + "#" + sig);
            return allowed == null || allowed.contains(ic);
        }
    }
}
