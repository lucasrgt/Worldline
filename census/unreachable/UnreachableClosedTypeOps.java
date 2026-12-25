import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Constrained RTA, receiver-set, and call-argument helpers for {@link UnreachableClosedTypeProofs}. */
final class UnreachableClosedTypeOps {
    private UnreachableClosedTypeOps() { }

    static int locateArgOrRecv(List<UnreachableClassFile.Insn> insns, int callIdx, int pIdx,
            int arity, Set<Integer> targets) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(insns.get(callIdx).desc());
        if (pds.size() != arity) return -1;
        int skipSlots = 0;
        for (int a = arity - 1; a > pIdx; a--) {
            skipSlots += ("J".equals(pds.get(a)) || "D".equals(pds.get(a))) ? 2 : 1;
        }
        int pos = callIdx - 1;
        while (skipSlots > 0) {
            if (pos < 0 || targets.contains(insns.get(pos + 1).pc())) { pos = -1; break; }
            int d = UnreachableNonNullOps.simplePushPop(insns.get(pos));
            if (d == Integer.MIN_VALUE) { pos = -1; break; }
            skipSlots -= d;
            pos--;
        }
        if (skipSlots != 0 || pos < 0 || targets.contains(insns.get(pos + 1).pc())) {
            if (pIdx == 0 && insns.get(callIdx).op() == 183
                    && "<init>".equals(insns.get(callIdx).name())) {
                return locateInitArg0(insns, callIdx, targets);
            }
            return -1;
        }
        return pos;
    }

    /** Forward fallback for {@code this/super(arg0, ...)} when later args contain branches. */
    private static int locateInitArg0(List<UnreachableClassFile.Insn> insns, int callIdx,
            Set<Integer> targets) {
        if (callIdx < 2 || insns.get(0).op() != 42 || targets.contains(insns.get(1).pc())) return -1;
        int op1 = insns.get(1).op();
        if (UnreachableHierarchy.intConstOf(insns.get(1)) == null
                && UnreachableHierarchy.intLoadSlot(insns.get(1)) == null && op1 != 42) return -1;
        for (int j = 2; j < callIdx; j++) {
            int op = insns.get(j).op();
            if (op == 187 || (op == 183 && "<init>".equals(insns.get(j).name()))) return -1;
            if (op == 87 || op == 88 || op == 95 || op == 177 || op == 191) return -1;
        }
        return 1;
    }

    static Set<String> runConstrainedRta(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, Set<String>>> constraints) {
        Set<String> keep = new HashSet<>();
        Deque<String> q = new ArrayDeque<>();
        for (String mk : reachable) {
            int h = mk.indexOf('#');
            String o = mk.substring(0, h), s = mk.substring(h + 1);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            if ("<clinit>()V".equals(s) || "<init>".equals(m.name())
                    || UnreachableHierarchy.isExternalOverride(o, m.name(), m.desc(), classes)
                    || UnreachableHierarchy.isSubtype(o, "java/applet/Applet", classes)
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

    static Map<String, Set<String>> computeReceiverTypes(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable, Set<String> instantiated) {
        Map<String, Set<String>> out = new HashMap<>();
        Map<String, Set<String>> superCallers = new HashMap<>();
        for (String ck : reachable) {
            String co = ck.substring(0, ck.indexOf('#'));
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            if (cm == null) continue;
            for (UnreachableClassFile.Insn ins : cm.insns()) {
                if (ins.op() == 183 && !"<init>".equals(ins.name())) {
                    String res = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
                    if (res != null) superCallers.computeIfAbsent(res, k -> new HashSet<>()).add(co);
                }
            }
        }
        for (String mk : reachable) {
            int h = mk.indexOf('#');
            String o = mk.substring(0, h), sig = mk.substring(h + 1);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            Set<String> r = new HashSet<>();
            Set<String> sc = superCallers.getOrDefault(mk, Set.of());
            for (String ic : instantiated) {
                if (!UnreachableHierarchy.isSubtype(ic, o, classes)) continue;
                if ("<init>".equals(m.name())
                        || mk.equals(UnreachableHierarchy.resolveMethod(ic, sig, classes))
                        || matchesSuperCaller(ic, sc, classes)) r.add(ic);
            }
            out.put(mk, r);
        }
        return out;
    }

    private static boolean matchesSuperCaller(String ic, Set<String> sc,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (String s : sc) if (UnreachableHierarchy.isSubtype(ic, s, classes)) return true;
        return false;
    }

    static void seedEntries(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> ldc, Set<String> wideRets, Set<String> wideParams) {
        for (String mk : reachable) {
            String o = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE)) != 0
                    || UnreachableAnalyzer.isThirdParty(o)) wideRets.add(mk);
            if (UnreachableAnalyzer.isThirdParty(o)
                    || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldc.contains(o))
                    || UnreachableHierarchy.isSubtype(o, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(o, m.name(), m.desc(), classes)) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
                for (int p = 0; p < pds.size(); p++) {
                    if (pds.get(p).startsWith("L")) wideParams.add(mk + "#" + p);
                }
            }
        }
    }

    static boolean checkedNonNullBefore(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int idx, int slot) {
        for (int k = idx - 1; k >= Math.max(1, idx - 8); k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            if (insns.get(k).op() == 198 && insns.get(k).branchTargets()[0] > insns.get(idx).pc()
                    && Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(k - 1)))) {
                return true;
            }
        }
        return false;
    }

    static boolean fieldCheckedNonNullBefore(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int idx, String fk, Map<String, UnreachableClassFile.Cls> classes) {
        for (int k = idx - 1; k >= Math.max(2, idx - 8); k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            if (insns.get(k).op() == 198 && insns.get(k).branchTargets()[0] > insns.get(idx).pc()
                    && insns.get(k - 1).op() == 180 && insns.get(k - 2).op() == 42
                    && fk.equals(UnreachableHierarchy.resolveField(insns.get(k - 1).owner(),
                            insns.get(k - 1).name(), insns.get(k - 1).desc(), classes))) return true;
        }
        return false;
    }

    static boolean callCheckedNonNullBefore(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int idx, UnreachableClassFile.Insn call) {
        for (int k = idx - 1; k >= Math.max(2, idx - 8); k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            if (insns.get(k).op() == 198 && insns.get(k).branchTargets()[0] > insns.get(idx).pc()
                    && insns.get(k - 1).op() == 182 && insns.get(k - 2).op() == 42
                    && call.owner().equals(insns.get(k - 1).owner())
                    && call.name().equals(insns.get(k - 1).name())
                    && call.desc().equals(insns.get(k - 1).desc())) return true;
        }
        return false;
    }

    static Map<Integer, String> immutableRefParamKeys(String mk, UnreachableClassFile.Mth m) {
        Map<Integer, String> out = new HashMap<>();
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (pd.startsWith("L") && !UnreachableLocalNullProofs.writesAnyRefSlot(m.insns(), slot)) {
                out.put(slot, mk + "#" + p);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return out;
    }

    static boolean localFromGuardedGetter(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int idx, int slot, Map<String, UnreachableClassFile.Cls> classes) {
        if (idx < 3 || !Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(idx - 1)))
                || targets.contains(insns.get(idx).pc()) || targets.contains(insns.get(idx - 1).pc())) return false;
        UnreachableClassFile.Insn getCall = insns.get(idx - 2);
        if (getCall.op() != 182 || insns.get(idx - 3).op() != 42
                || !UnreachableRefFieldProofs.paramDescs(getCall.desc()).isEmpty()) return false;
        String fk = singleFieldGetterOf(getCall.owner(), getCall.name() + getCall.desc(), classes);
        if (fk == null) return false;
        for (int k = idx - 4; k >= Math.max(2, idx - 14); k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            if (insns.get(k).op() == 153 && insns.get(k).branchTargets()[0] > insns.get(idx).pc()
                    && insns.get(k - 1).op() == 182 && insns.get(k - 2).op() == 42
                    && fk.equals(fieldNonNullPredOf(insns.get(k - 1).owner(),
                            insns.get(k - 1).name() + insns.get(k - 1).desc(), classes))) return true;
        }
        return false;
    }

    private static String singleFieldGetterOf(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String res = UnreachableHierarchy.resolveMethod(owner, sig, classes);
        UnreachableClassFile.Mth m = res == null ? null : UnreachableFreshInstanceProofs.methodOf(res, classes);
        if (m == null || m.insns().size() != 3 || m.insns().get(0).op() != 42
                || m.insns().get(1).op() != 180 || m.insns().get(2).op() != 176) return null;
        return UnreachableHierarchy.resolveField(
                m.insns().get(1).owner(), m.insns().get(1).name(), m.insns().get(1).desc(), classes);
    }

    private static String fieldNonNullPredOf(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String res = UnreachableHierarchy.resolveMethod(owner, sig, classes);
        UnreachableClassFile.Mth m = res == null ? null : UnreachableFreshInstanceProofs.methodOf(res, classes);
        if (m == null || m.insns().size() != 7 || m.insns().get(0).op() != 42
                || m.insns().get(1).op() != 180 || m.insns().get(2).op() != 198
                || m.insns().get(3).op() != 4 || m.insns().get(4).op() != 167
                || m.insns().get(5).op() != 3 || m.insns().get(6).op() != 172) return null;
        return UnreachableHierarchy.resolveField(
                m.insns().get(1).owner(), m.insns().get(1).name(), m.insns().get(1).desc(), classes);
    }

    static String paramDescOf(UnreachableClassFile.Mth m, String pk) {
        int a = Integer.parseInt(pk.substring(pk.lastIndexOf('#') + 1));
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        if (a < 0 || a >= pds.size() || !pds.get(a).startsWith("L")) return null;
        String pd = pds.get(a);
        return pd.substring(1, pd.length() - 1);
    }

    static Set<String> liveSubtypes(String sup, Set<String> inst,
            Map<String, UnreachableClassFile.Cls> classes) {
        if ("java/lang/Object".equals(sup) || !classes.containsKey(sup)) return null;
        Set<String> out = new HashSet<>();
        for (String ic : inst) if (UnreachableHierarchy.isSubtype(ic, sup, classes)) out.add(ic);
        return out;
    }
}
