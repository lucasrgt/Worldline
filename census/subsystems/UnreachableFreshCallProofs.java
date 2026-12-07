import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound fresh-before-escape zero-field proof: if every live call to a non-static method {@code M}
 * invokes it on a single-def local variable initialized by {@code new C(...)} whose boolean/int
 * field {@code f} is zero at construction and never written non-zero before {@code M} (or by any
 * transitive call between {@code new C} and {@code M}, nor does the local escape before {@code M}),
 * then {@code this.f == 0} holds at guards inside {@code M}.
 */
final class UnreachableFreshCallProofs {
    private UnreachableFreshCallProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, List<String>> dispatch = new HashMap<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || "<init>".equals(m.name()) || "<clinit>".equals(m.name())
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 2; i < insns.size(); i++) {
                UnreachableClassFile.Insn br = insns.get(i);
                int op = br.op();
                if (!cfg.live().get(i) || (op != 153 && op != 154)
                        || UnreachableBounds.anyTarget(insns, targets, i - 1, i)) continue;
                if (insns.get(i - 2).op() != 42 || insns.get(i - 1).op() != 180) continue;
                String desc = insns.get(i - 1).desc();
                if (!"Z".equals(desc) && !"I".equals(desc)) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 1).owner(), insns.get(i - 1).name(), desc, classes);
                if (fk == null || !fk.startsWith(owner + "#")) continue;
                if (allCallersFresh(owner, m, fk, classes, reachable, instantiated, cfgs, dispatch)
                        && !mayWriteNonZeroTrans(owner, mkey, fk, classes, instantiated, cfgs, dispatch)) {
                    out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).putIfAbsent(i,
                            new UnreachableCfg.GuardReason("fresh-zero", fk, op == 153));
                }
            }
        }
    }

    private static boolean mayWriteNonZeroTrans(String owner, String selfKey, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        Set<String> roots = new HashSet<>();
        roots.add(selfKey);
        UnreachableClassFile.Cls oc = classes.get(owner);
        if (oc == null) return true;
        for (UnreachableClassFile.Mth cm : oc.methods()) {
            if ("<init>".equals(cm.name())) roots.add(owner + "#" + cm.sig());
        }
        return writesFieldTrans(roots, fk, classes, instantiated, cfgs, dispatch);
    }

    private static boolean allCallersFresh(String owner, UnreachableClassFile.Mth target, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        int calls = 0;
        String tSig = target.sig();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !tSig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), owner, classes)) continue;
                calls++;
                if (!isFreshBeforeCall(cm, insns, i, owner, fk, classes, instantiated, cfgs, dispatch)) {
                    return false;
                }
            }
        }
        return calls > 0;
    }

    private static boolean isFreshBeforeCall(UnreachableClassFile.Mth cm,
            List<UnreachableClassFile.Insn> insns, int callIdx, String owner, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        int argc = UnreachableHierarchy.countArgs(insns.get(callIdx).desc());
        if (callIdx < argc + 1) return false;
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(callIdx - argc - 1));
        if (slot == null) return false;
        int def = -1;
        for (int j = 0; j < insns.size(); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (slot.equals(UnreachableFreshInstanceProofs.astoreSlot(ins))) {
                if (def >= 0) return false;
                def = j;
            } else if (UnreachableHierarchy.intStoreSlot(ins) != null
                    && UnreachableHierarchy.intStoreSlot(ins).equals(slot)) return false;
        }
        if (def < 2 || def >= callIdx) return false;
        UnreachableClassFile.Insn init = insns.get(def - 1);
        if (init.op() != 183 || !"<init>".equals(init.name()) || !owner.equals(init.owner())) return false;
        int defPc = insns.get(def).pc(), callPc = insns.get(callIdx).pc(), scanEnd = callIdx;
        for (int j = callIdx + 1; j < insns.size(); j++) {
            int[] ts = insns.get(j).branchTargets();
            if (ts != null) {
                for (int tpc : ts) {
                    if (tpc <= defPc) return false;
                    if (tpc <= callPc) scanEnd = Math.max(scanEnd, j);
                }
            }
        }
        for (int j = def + 1; j <= scanEnd; j++) {
            if (j == callIdx) continue;
            UnreachableClassFile.Insn ins = insns.get(j);
            int op = ins.op();
            if (op == 181 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if (op == 176 || op == 83 || op == 179 || op == 181) {
                if (j > 0 && slot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 1)))) {
                    return false;
                }
            }
            if (op >= 182 && op <= 185) {
                if (!slotReferencedNear(insns, j, slot)) continue;
                if (ins.owner().startsWith("java/")) return false;
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                if (ts.isEmpty() || writesFieldTrans(ts, fk, classes, instantiated, cfgs, dispatch)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean slotReferencedNear(List<UnreachableClassFile.Insn> insns, int idx, int slot) {
        int lo = Math.max(0, idx - 8);
        for (int k = lo; k < idx; k++) {
            if (Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(k)))) {
                return true;
            }
        }
        return false;
    }

    static boolean writesFieldTrans(Iterable<String> roots, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<String>> dispatch) {
        Set<String> vis = new HashSet<>();
        Deque<String> q = new ArrayDeque<>();
        for (String r : roots) if (vis.add(r)) q.add(r);
        while (!q.isEmpty()) {
            String mk = q.poll();
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) return true;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op == 181 && fk.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes))) {
                    Integer cv = i > 0 ? UnreachableHierarchy.intConstOf(insns.get(i - 1)) : null;
                    if (cv == null || cv != 0) return true;
                } else if (op >= 182 && op <= 185 && !ins.owner().startsWith("java/")) {
                    if (vis.size() > 512) return true;
                    List<String> ts = UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch);
                    if (ts.isEmpty()) return true;
                    for (String t : ts) if (vis.add(t)) q.add(t);
                }
            }
        }
        return false;
    }
}
