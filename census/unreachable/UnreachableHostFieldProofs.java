import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR proof blocking a subclass override {@code Sub#m} when its base target is solely
 * invoked via a field {@code Host.f} whose constructors reachable on live hosts inheriting
 * {@code Host#hostMethod} only ever assign unrelated concrete subtypes.
 */
final class UnreachableHostFieldProofs {
    private UnreachableHostFieldProofs() { }

    static Set<String> findBlocked(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated,
            Set<String> subLdc, Set<String> hostLdc) {
        Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig =
                UnreachableWrappedIfaceProofs.indexCalls(classes, reachable);
        Map<String, List<String>> writesByField = indexFieldWrites(classes, reachable);
        Map<String, Map<Integer, String>> intFactories = findIntFactories(classes, reachable);
        Map<String, Set<String>> hostAllowedCache = new HashMap<>();
        Set<String> blocked = new HashSet<>();
        for (String sub : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(sub) || subLdc.contains(sub)) continue;
            UnreachableClassFile.Cls c = classes.get(sub);
            if (c == null || (c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ("<init>".equals(m.name()) || "<clinit>".equals(m.name())
                        || (m.access() & (UnreachableClassFile.ACC_STATIC
                                | UnreachableClassFile.ACC_ABSTRACT)) != 0) continue;
                String mkey = sub + "#" + m.sig();
                if (reachable.contains(mkey) && isBlockedByHostField(sub, m.sig(), mkey, classes, reachable,
                        instantiated, hostLdc, callsBySig, writesByField, intFactories, hostAllowedCache)) {
                    blocked.add(mkey);
                }
            }
        }
        return blocked;
    }

    private static boolean isBlockedByHostField(String sub, String sig, String mkey,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable, Set<String> instantiated,
            Set<String> hostLdc, Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig,
            Map<String, List<String>> writesByField, Map<String, Map<Integer, String>> intFactories,
            Map<String, Set<String>> cache) {
        String hostMkey = null, hostFld = null;
        for (UnreachableWrappedIfaceProofs.CallSite cs : callsBySig.getOrDefault(sig, List.of())) {
            int op = cs.ins().op();
            if (op == 183) {
                if (sub.equals(cs.ins().owner()) || (!UnreachableHierarchy.isSubtype(sub, cs.ins().owner(), classes)
                        && mkey.equals(UnreachableHierarchy.resolveMethod(sub, sig, classes)))) return false;
                continue;
            }
            if ((op != 182 && op != 185) || !UnreachableHierarchy.isSubtype(sub, cs.ins().owner(), classes)
                    || !mkey.equals(UnreachableHierarchy.resolveMethod(sub, sig, classes))) continue;
            String fk = soleHostFieldRead(cs.mth(), cs.idx(), classes);
            if (fk == null) return false;
            if (hostMkey == null) { hostMkey = cs.ck(); hostFld = fk; }
            else if (!hostMkey.equals(cs.ck()) || !hostFld.equals(fk)) return false;
        }
        if (hostMkey == null) return false;
        Set<String> allowed = allowedHostFieldTypes(hostMkey, hostFld, classes, reachable,
                instantiated, hostLdc, callsBySig, writesByField, intFactories, cache);
        if (allowed == null) return false;
        for (String a : allowed) {
            if (a.equals(sub) || UnreachableHierarchy.isSubtype(sub, a, classes)
                    || UnreachableHierarchy.isSubtype(a, sub, classes)) return false;
        }
        return true;
    }

    private static String soleHostFieldRead(UnreachableClassFile.Mth m, int callIdx,
            Map<String, UnreachableClassFile.Cls> classes) {
        if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || callIdx < 2) return null;
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (!UnreachableRefFieldProofs.paramDescs(insns.get(callIdx).desc()).isEmpty()) return null;
        if (insns.get(callIdx - 2).op() != 42 || insns.get(callIdx - 1).op() != 180) return null;
        if (UnreachableBounds.anyTarget(insns, UnreachableHierarchy.allBranchTargets(m), callIdx - 1, callIdx)) {
            return null;
        }
        UnreachableClassFile.Insn gf = insns.get(callIdx - 1);
        return UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
    }

    private static Set<String> allowedHostFieldTypes(String hostMkey, String hostFld,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable, Set<String> instantiated,
            Set<String> hostLdc, Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig,
            Map<String, List<String>> writesByField, Map<String, Map<Integer, String>> intFactories,
            Map<String, Set<String>> cache) {
        String ckey = hostMkey + "|" + hostFld;
        if (cache.containsKey(ckey)) return cache.get(ckey);
        cache.put(ckey, null);
        int hash = hostMkey.indexOf('#');
        String hostCls = hostMkey.substring(0, hash), hostSig = hostMkey.substring(hash + 1);
        if (!hostFld.startsWith(hostCls + "#") || hostLdc.contains(hostCls)) return null;
        for (String wck : writesByField.getOrDefault(hostFld, List.of())) {
            UnreachableClassFile.Mth wm = UnreachableFreshInstanceProofs.methodOf(wck, classes);
            if (!wck.startsWith(hostCls + "#") || wm == null || !"<init>".equals(wm.name())) return null;
        }
        for (UnreachableWrappedIfaceProofs.CallSite cs : callsBySig.getOrDefault(hostSig, List.of())) {
            if (cs.ins().op() == 183 && hostMkey.equals(
                    UnreachableHierarchy.resolveMethod(cs.ins().owner(), hostSig, classes))) return null;
        }
        Set<String> activeSubs = new HashSet<>();
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, hostCls, classes)) continue;
            if (hostLdc.contains(ic)) return null;
            if (hostMkey.equals(UnreachableHierarchy.resolveMethod(ic, hostSig, classes))) activeSubs.add(ic);
        }
        if (activeSubs.isEmpty()) return null;
        Set<String> activeCtors = collectActiveCtors(activeSubs, hostCls, classes, reachable);
        if (activeCtors == null) return null;
        Set<String> allowed = new HashSet<>();
        for (String ctorKey : activeCtors) {
            if (ctorKey.startsWith(hostCls + "#") && !collectCtorFieldTypes(ctorKey, hostFld,
                    activeCtors, classes, callsBySig, intFactories, allowed, new HashSet<>())) return null;
        }
        Set<String> res = Set.copyOf(allowed);
        cache.put(ckey, res);
        return res;
    }

    private static Set<String> collectActiveCtors(Set<String> activeSubs, String hostCls,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Set<String> ctors = new HashSet<>();
        Deque<String> q = new ArrayDeque<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                UnreachableClassFile.Insn ins = m.insns().get(i);
                if (ins.op() == 183 && "<init>".equals(ins.name()) && activeSubs.contains(ins.owner())
                        && isDirectNewCall(m.insns(), i, ins.owner())) {
                    String t = ins.owner() + "#" + ins.name() + ins.desc();
                    if (ctors.add(t)) q.add(t);
                }
            }
        }
        while (!q.isEmpty()) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(q.poll(), classes);
            if (m == null) return null;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 183 && "<init>".equals(ins.name()) && !"java/lang/Object".equals(ins.owner())
                        && UnreachableHierarchy.isSubtype(ins.owner(), hostCls, classes)) {
                    String next = ins.owner() + "#" + ins.name() + ins.desc();
                    if (ctors.add(next)) q.add(next);
                }
            }
        }
        return ctors;
    }

    private static boolean isDirectNewCall(List<UnreachableClassFile.Insn> insns, int idx, String cls) {
        for (int k = idx - 1; k >= 0; k--) {
            if (insns.get(k).op() == 187 && cls.equals(insns.get(k).owner())) return true;
        }
        return false;
    }

    private static boolean collectCtorFieldTypes(String ctorKey, String hostFld, Set<String> activeCtors,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig,
            Map<String, Map<Integer, String>> intFactories, Set<String> out, Set<String> visiting) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(ctorKey, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() != 181 || !hostFld.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) continue;
            int vStart = valueStartIdx(insns, i - 1);
            if (vStart < 1 || insns.get(vStart - 1).op() != 42
                    || UnreachableBounds.anyTarget(insns, targets, vStart, i)) return false;
            if (!resolveValueTypes(ctorKey, m, i - 1, activeCtors, classes, callsBySig,
                    intFactories, out, visiting)) return false;
        }
        return true;
    }

    private static int valueStartIdx(List<UnreachableClassFile.Insn> insns, int vIdx) {
        if (vIdx < 0) return -1;
        int op = insns.get(vIdx).op();
        if (op == 1 || UnreachableFreshInstanceProofs.aloadSlot(insns.get(vIdx)) != null) return vIdx;
        if (op == 184) return vIdx - 1;
        if (op == 183) return vIdx - 2;
        return -1;
    }

    private static boolean resolveValueTypes(String mkey, UnreachableClassFile.Mth m, int vIdx,
            Set<String> activeCtors, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig,
            Map<String, Map<Integer, String>> intFactories, Set<String> out, Set<String> visiting) {
        if (vIdx < 0) return false;
        UnreachableClassFile.Insn v = m.insns().get(vIdx);
        if (v.op() == 1) return true;
        if (v.op() == 183 && "<init>".equals(v.name()) && vIdx >= 2 && m.insns().get(vIdx - 2).op() == 187
                && m.insns().get(vIdx - 1).op() == 89 && m.insns().get(vIdx - 2).owner().equals(v.owner())
                && "()V".equals(v.desc())) {
            out.add(v.owner()); return true;
        }
        if (v.op() == 184 && vIdx >= 1) {
            Map<Integer, String> fm = intFactories.get(v.owner() + "#" + v.name() + v.desc());
            Integer cv = UnreachableHierarchy.intConstOf(m.insns().get(vIdx - 1));
            if (fm == null || cv == null || UnreachableHierarchy.allBranchTargets(m).contains(v.pc())) return false;
            String ret = fm.get(cv);
            if (ret != null) out.add(ret);
            return true;
        }
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(v);
        if (slot != null && "<init>".equals(m.name())) {
            int pIdx = paramIndexForSlot(m.desc(), slot);
            if (pIdx < 0 || !visiting.add(mkey + "#" + pIdx)) return false;
            String owner = mkey.substring(0, mkey.indexOf('#'));
            int arity = UnreachableHierarchy.countArgs(m.desc());
            boolean saw = false;
            for (UnreachableWrappedIfaceProofs.CallSite cs : callsBySig.getOrDefault(m.sig(), List.of())) {
                if (cs.ins().op() != 183 || !owner.equals(cs.ins().owner())) continue;
                if ("<init>".equals(cs.mth().name()) && !activeCtors.contains(cs.ck())) continue;
                saw = true;
                int argPos = locateArg(cs.mth().insns(), cs.idx(), pIdx, arity);
                if (!resolveValueTypes(cs.ck(), cs.mth(), argPos, activeCtors, classes,
                        callsBySig, intFactories, out, visiting)) return false;
            }
            return saw;
        }
        return false;
    }

    private static int locateArg(List<UnreachableClassFile.Insn> insns, int callIdx, int pIdx, int arity) {
        int pos = callIdx - 1;
        for (int a = arity - 1; a > pIdx; a--) {
            if (pos < 0) return -1;
            int op = insns.get(pos).op();
            if (op == 184) pos -= 2;
            else if (op == 1 || (op >= 2 && op <= 45)) pos--;
            else return -1;
        }
        return pos;
    }

    private static int paramIndexForSlot(String desc, int targetSlot) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(desc);
        int s = 1;
        for (int i = 0; i < pds.size(); i++) {
            String pd = pds.get(i);
            if (s == targetSlot) return pd.startsWith("L") ? i : -1;
            s += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return -1;
    }

    private static Map<String, Map<Integer, String>> findIntFactories(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Map<Integer, String>> out = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m != null && (m.access() & UnreachableClassFile.ACC_STATIC) != 0 && m.desc().startsWith("(I)L")) {
                Map<Integer, String> res = parseSimpleIntFactory(m);
                if (res != null) out.put(mk, res);
            }
        }
        return out;
    }

    private static Map<Integer, String> parseSimpleIntFactory(UnreachableClassFile.Mth m) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Map<Integer, String> map = new HashMap<>();
        int idx = 0;
        while (idx < insns.size()) {
            UnreachableClassFile.Insn i0 = insns.get(idx);
            if (i0.op() == 1 && idx + 1 == insns.size() - 1 && insns.get(idx + 1).op() == 176) break;
            if (i0.op() != 26 || idx + 4 >= insns.size()) return null;
            Integer cmp;
            int jumpIdx;
            if (insns.get(idx + 1).op() == 154) { cmp = 0; jumpIdx = idx + 1; }
            else {
                cmp = UnreachableHierarchy.intConstOf(insns.get(idx + 1));
                if (cmp == null || idx + 5 >= insns.size() || insns.get(idx + 2).op() != 160) return null;
                jumpIdx = idx + 2;
            }
            int k = jumpIdx + 1;
            if (k + 3 >= insns.size() || insns.get(k).op() != 187 || insns.get(k + 1).op() != 89
                    || insns.get(k + 2).op() != 183 || !"<init>".equals(insns.get(k + 2).name())
                    || !"()V".equals(insns.get(k + 2).desc())
                    || !insns.get(k).owner().equals(insns.get(k + 2).owner())
                    || insns.get(k + 3).op() != 176) return null;
            map.put(cmp, insns.get(k).owner());
            int[] ts = insns.get(jumpIdx).branchTargets();
            if (ts == null || ts.length == 0 || k + 4 >= insns.size() || insns.get(k + 4).pc() != ts[0]) {
                return null;
            }
            idx = k + 4;
        }
        return map.isEmpty() ? null : map;
    }

    private static Map<String, List<String>> indexFieldWrites(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable) {
        Map<String, List<String>> map = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 181 || ins.op() == 179) {
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null) map.computeIfAbsent(fk, k -> new ArrayList<>()).add(mk);
                }
            }
        }
        return map;
    }
}
