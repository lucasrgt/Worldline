import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound exhaustive {@code if/else if} elimination proofs over closed {@code enum} types and
 * closed-hierarchy constructor-initialized static-final reference fields.
 */
final class UnreachableEnumExhaustiveProofs {
    private UnreachableEnumExhaustiveProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs, UnreachableNonNullProofs.NonNullResult nn,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, List<String>> enums = findClosedEnums(classes, reachable);
        Map<String, List<String>> closedFields = unboundedReflection ? Map.of()
                : UnreachableCtorRefSetProofs.findClosedCtorRefFields(
                        classes, reachable, instantiated, ldcClasses, cfgs);
        if (enums.isEmpty() && closedFields.isEmpty()) return;
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            Map<Integer, UnreachableCfg.GuardReason> found = new LinkedHashMap<>();
            findMethodExhaustive(mkey, owner, m, insns, targets, pcToIdx, cfg,
                    classes, nn, enums, closedFields, found);
            if (!found.isEmpty()) out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putAll(found);
        }
    }

    private static Map<String, List<String>> findClosedEnums(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, List<String>> out = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if ((c.access() & UnreachableClassFile.ACC_ENUM) == 0 || UnreachableAnalyzer.isThirdParty(c.name())) {
                continue;
            }
            UnreachableClassFile.Mth cl = c.bySig().get("<clinit>()V");
            if (cl == null || !reachable.contains(c.name() + "#<clinit>()V")) continue;
            List<String> consts = enumInstancesInClinit(c, cl, classes);
            if (consts != null && consts.size() >= 2 && noExternalEnumAlloc(c.name(), classes)) {
                out.put(c.name(), consts);
            }
        }
        return out;
    }

    private static List<String> enumInstancesInClinit(UnreachableClassFile.Cls c,
            UnreachableClassFile.Mth cl, Map<String, UnreachableClassFile.Cls> classes) {
        String ed = "L" + c.name() + ";";
        List<UnreachableClassFile.Insn> insns = cl.insns();
        List<String> consts = new ArrayList<>();
        int allocs = 0;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 187 && UnreachableHierarchy.isSubtype(ins.owner(), c.name(), classes)) allocs++;
            if (ins.op() == 179 && c.name().equals(ins.owner()) && ed.equals(ins.desc())) {
                if (i == 0 || insns.get(i - 1).op() != 183 || !"<init>".equals(insns.get(i - 1).name())
                        || !UnreachableHierarchy.isSubtype(insns.get(i - 1).owner(), c.name(), classes)) {
                    return null;
                }
                consts.add(c.name() + "#" + ins.name() + ":" + ed);
            }
        }
        return allocs == consts.size() ? consts : null;
    }

    private static boolean noExternalEnumAlloc(String enumName, Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.Cls oc : classes.values()) {
            for (UnreachableClassFile.Mth m : oc.methods()) {
                if (oc.name().equals(enumName) && "<clinit>".equals(m.name())) continue;
                for (UnreachableClassFile.Insn ins : m.insns()) {
                    if (ins.op() == 187 && UnreachableHierarchy.isSubtype(ins.owner(), enumName, classes)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void findMethodExhaustive(String mkey, String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            UnreachableNonNullProofs.NonNullResult nn, Map<String, List<String>> enums,
            Map<String, List<String>> closedFields, Map<Integer, UnreachableCfg.GuardReason> out) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (pd.startsWith("L") && nn.nonNullParams().contains(mkey + "#" + p)) {
                String ec = pd.substring(1, pd.length() - 1);
                List<String> consts = enums.get(ec);
                if (consts != null && !UnreachableLocalNullProofs.writesAnyRefSlot(insns, slot)) {
                    scanEnumSource(m, insns, targets, pcToIdx, cfg, classes, ec, consts, slot, null, out);
                }
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0) return;
        Set<String> checked = new HashSet<>();
        for (int i = 1; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() != 180 || insns.get(i - 1).op() != 42 || !ins.desc().startsWith("L")) continue;
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            if (fk == null || !checked.add(fk) || writesFieldInMethod(insns, fk, classes)) continue;
            String ec = ins.desc().substring(1, ins.desc().length() - 1);
            List<String> consts = nn.nonNullFields().contains(fk) ? enums.get(ec) : null;
            if (consts == null) consts = closedFields.get(owner + "|" + fk);
            if (consts != null) {
                scanEnumSource(m, insns, targets, pcToIdx, cfg, classes,
                        enums.containsKey(ec) ? ec : owner + "#" + ins.name(), consts, -1, fk, out);
            }
        }
    }

    private static void scanEnumSource(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, String label, List<String> consts,
            int paramSlot, String thisField, Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size(), k = consts.size();
        BitSet[] elim = new BitSet[n];
        boolean[] seen = new boolean[n];
        Deque<Integer> q = new ArrayDeque<>();
        seen[0] = true; elim[0] = new BitSet(k); q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            BitSet cur = elim[i];
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    mergeElim(pcToIdx.get(ex.handlerPc()), cur, seen, elim, q);
                }
            }
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) {
                mergeElim(pcToIdx.get(ins.branchTargets()[0]), cur, seen, elim, q);
                continue;
            }
            if (op == 170 || op == 171) {
                int s = (op == 170 && cfg.guardReasons().containsKey(i)) ? 1 : 0;
                for (int j = s; j < ins.branchTargets().length; j++) {
                    mergeElim(pcToIdx.get(ins.branchTargets()[j]), cur, seen, elim, q);
                }
                continue;
            }
            if ((op == 165 || op == 166) && !targets.contains(ins.pc())) {
                int ci = matchEnumCmp(insns, i, targets, classes, consts, paramSlot, thisField);
                if (ci >= 0) {
                    BitSet ne = (BitSet) cur.clone();
                    ne.set(ci);
                    UnreachableCfg.GuardReason g = cfg.guardReasons().get(i);
                    boolean takenNe = (op == 166);
                    if (g == null || g.taken()) {
                        mergeElim(pcToIdx.get(ins.branchTargets()[0]), takenNe ? ne : cur, seen, elim, q);
                    }
                    if ((g == null || !g.taken()) && i + 1 < n) {
                        mergeElim(i + 1, takenNe ? cur : ne, seen, elim, q);
                    }
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                UnreachableCfg.GuardReason g = cfg.guardReasons().get(i);
                if (g == null || g.taken()) mergeElim(pcToIdx.get(ins.branchTargets()[0]), cur, seen, elim, q);
                if ((g == null || !g.taken()) && i + 1 < n) mergeElim(i + 1, cur, seen, elim, q);
                continue;
            }
            if (i + 1 < n) mergeElim(i + 1, cur, seen, elim, q);
        }
        for (int i = 2; i < n; i++) {
            int op = insns.get(i).op();
            if (!seen[i] || !cfg.live().get(i) || (op != 165 && op != 166) || targets.contains(insns.get(i).pc())) {
                continue;
            }
            int ci = matchEnumCmp(insns, i, targets, classes, consts, paramSlot, thisField);
            if (ci >= 0 && elim[i].cardinality() == k - 1 && !elim[i].get(ci)) {
                out.putIfAbsent(i, new UnreachableCfg.GuardReason("enum-exhaustive", label, op == 165));
            }
        }
    }

    private static int matchEnumCmp(List<UnreachableClassFile.Insn> insns, int i, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes, List<String> consts, int paramSlot, String thisField) {
        if (i < 2 || targets.contains(insns.get(i - 1).pc())) return -1;
        UnreachableClassFile.Insn rhs = insns.get(i - 1);
        if (rhs.op() != 178) return -1;
        String ck = UnreachableHierarchy.resolveField(rhs.owner(), rhs.name(), rhs.desc(), classes);
        int ci = ck == null ? -1 : consts.indexOf(ck);
        if (ci < 0) return -1;
        if (paramSlot >= 0) {
            Integer ld = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2));
            return (ld != null && ld == paramSlot) ? ci : -1;
        }
        if (i >= 3 && !targets.contains(insns.get(i - 2).pc())
                && insns.get(i - 3).op() == 42 && insns.get(i - 2).op() == 180) {
            String fk = UnreachableHierarchy.resolveField(
                    insns.get(i - 2).owner(), insns.get(i - 2).name(), insns.get(i - 2).desc(), classes);
            return thisField.equals(fk) ? ci : -1;
        }
        return -1;
    }

    private static boolean writesFieldInMethod(List<UnreachableClassFile.Insn> insns, String fk,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.Insn ins : insns) {
            if (ins.op() == 181 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return true;
        }
        return false;
    }

    private static void mergeElim(Integer idx, BitSet incoming, boolean[] seen, BitSet[] elim, Deque<Integer> q) {
        if (idx == null) return;
        if (!seen[idx]) { seen[idx] = true; elim[idx] = (BitSet) incoming.clone(); q.add(idx); return; }
        BitSet next = (BitSet) elim[idx].clone();
        next.and(incoming);
        if (!next.equals(elim[idx])) { elim[idx] = next; q.add(idx); }
    }
}
