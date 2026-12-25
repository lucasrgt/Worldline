import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4++ block-invariant proofs: distinct straight-line {@code <clinit>} table-slot
 * check and duplicate dominating pure coord-check.
 */
final class UnreachablePhase4BlockProofs {
    private UnreachablePhase4BlockProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findDistinctClinitTableSlot(classes, reachable, cfgs, out);
        findDupDomCoordCheck(classes, reachable, cfgs, out);
    }

    static Map<String, Integer> findDistinctClinitTableSlot(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> typeToId = new HashMap<>();
        for (String mk : reachable) {
            if (!mk.contains("#<init>(I")) continue;
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < Math.min(35, insns.size()); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 198 || insns.get(i - 1).op() != 50
                        || !Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 2)))
                        || insns.get(i - 3).op() != 178) continue;
                String arrFk = UnreachableHierarchy.resolveField(insns.get(i - 3).owner(),
                        insns.get(i - 3).name(), insns.get(i - 3).desc(), classes);
                Map<String, Integer> found = arrFk == null ? null
                        : allSubAllocDistinctInClinit(owner, arrFk, classes, reachable, cfgs);
                if (found != null) {
                    typeToId.putAll(found);
                    if (out != null) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("distinct-clinit-slot", arrFk, true));
                    }
                }
            }
        }
        return typeToId;
    }

    private static Map<String, Integer> allSubAllocDistinctInClinit(String base, String arrFk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String clinitKey = base + "#<clinit>()V";
        UnreachableClassFile.Mth clinitM = UnreachableFreshInstanceProofs.methodOf(clinitKey, classes);
        if (clinitM == null) return null;
        Set<Integer> ids = new HashSet<>();
        Map<String, Integer> singleIdByClass = new HashMap<>();
        for (String mk : reachable) {
            String mOwner = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() == 83 && !mOwner.equals(base)
                        && isArrayFieldStore(insns, i, targets, arrFk, classes)) return null;
                if (ins.op() == 187 && UnreachableHierarchy.isSubtype(ins.owner(), base, classes)
                        && (!clinitKey.equals(mk) || inBackEdgeRange(clinitM, ins.pc()))) return null;
                if (ins.op() == 183 && "<init>".equals(ins.name())
                        && UnreachableHierarchy.isSubtype(ins.owner(), base, classes)) {
                    if (mk.contains("#<init>(") && UnreachableHierarchy.isSubtype(mOwner, base, classes)) {
                        if (!mOwner.equals(base) && !forwardsSlot1OrConst(m, insns, i, targets)) return null;
                        continue;
                    }
                    if (!clinitKey.equals(mk) || inBackEdgeRange(clinitM, ins.pc())) return null;
                    Integer cv = resolveAllocId(ins, insns, i, targets, classes);
                    if (cv == null || !ids.add(cv)) return null;
                    singleIdByClass.merge(ins.owner(), cv, (a, b) -> -1);
                }
            }
        }
        return ids.isEmpty() ? null : singleIdByClass;
    }

    private static boolean inBackEdgeRange(UnreachableClassFile.Mth m, int pc) {
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int[] bt = ins.branchTargets();
            if (bt == null) continue;
            for (int t : bt) if (t <= ins.pc() && pc >= t && pc <= ins.pc()) return true;
        }
        return false;
    }

    private static boolean isArrayFieldStore(List<UnreachableClassFile.Insn> insns, int idx,
            Set<Integer> targets, String arrFk, Map<String, UnreachableClassFile.Cls> classes) {
        for (int j = idx - 1; j >= Math.max(0, idx - 24); j--) {
            if (insns.get(j).op() == 178 && arrFk.equals(UnreachableHierarchy.resolveField(
                    insns.get(j).owner(), insns.get(j).name(), insns.get(j).desc(), classes))) {
                boolean readOnly = (j + 1 < idx && insns.get(j + 1).op() == 190)
                        || (j + 2 < idx && insns.get(j + 2).op() == 50);
                if (!readOnly) return true;
            }
        }
        return false;
    }

    private static boolean forwardsSlot1OrConst(UnreachableClassFile.Mth ctor,
            List<UnreachableClassFile.Insn> insns, int callIdx, Set<Integer> targets) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(insns.get(callIdx).desc());
        if (pds.isEmpty() || !"I".equals(pds.get(0))) return false;
        int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 0, pds.size(), targets);
        if (pos < 0) return false;
        if ("()V".equals(ctor.desc())) return UnreachableHierarchy.intConstOf(insns.get(pos)) != null;
        return Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(pos)));
    }

    static Integer resolveAllocId(UnreachableClassFile.Insn ins,
            List<UnreachableClassFile.Insn> insns, int callIdx, Set<Integer> targets,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        if (!pds.isEmpty() && "I".equals(pds.get(0))) {
            int pos = UnreachableClosedTypeOps.locateArgOrRecv(insns, callIdx, 0, pds.size(), targets);
            return pos >= 0 ? UnreachableHierarchy.intConstOf(insns.get(pos)) : null;
        }
        if ("()V".equals(ins.desc())) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(
                    ins.owner() + "#<init>()V", classes);
            if (cm == null) return null;
            Set<Integer> ct = UnreachableHierarchy.allBranchTargets(cm);
            for (int k = 0; k < cm.insns().size(); k++) {
                UnreachableClassFile.Insn ci = cm.insns().get(k);
                if (ci.op() == 183 && "<init>".equals(ci.name())) {
                    List<String> sp = UnreachableRefFieldProofs.paramDescs(ci.desc());
                    if (!sp.isEmpty() && "I".equals(sp.get(0))) {
                        int p = UnreachableClosedTypeOps.locateArgOrRecv(cm.insns(), k, 0, sp.size(), ct);
                        return p >= 0 ? UnreachableHierarchy.intConstOf(cm.insns().get(p)) : null;
                    }
                }
            }
        }
        return null;
    }

    private static void findDupDomCoordCheck(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 6; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153 || insns.get(i - 1).op() != 182
                        || !insns.get(i - 1).desc().endsWith("III)Z")) continue;
                int[] slots = coordCallSlots(insns, i - 1);
                if (slots == null) continue;
                Set<String> readFields = new HashSet<>(), writtenFields = new HashSet<>();
                if (!analyzeReadOnly(insns.get(i - 1), classes, readFields, writtenFields, 0)) continue;
                if (!disjoint(readFields, writtenFields)) continue;
                String sig = insns.get(i - 1).owner() + "#" + insns.get(i - 1).name()
                        + insns.get(i - 1).desc();
                int curPc = insns.get(i).pc();
                for (int j = i - 5; j >= 4; j--) {
                    if (insns.get(j).op() != 153 || insns.get(j).branchTargets()[0] <= curPc
                            || insns.get(j - 1).op() != 182) continue;
                    String sig2 = insns.get(j - 1).owner() + "#" + insns.get(j - 1).name()
                            + insns.get(j - 1).desc();
                    int[] s2 = coordCallSlots(insns, j - 1);
                    if (sig.equals(sig2) && sameSlots(slots, s2)
                            && noConflictBetween(insns, j + 1, i - 1, targets, slots, readFields, classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i,
                                new UnreachableCfg.GuardReason("dup-dom-coord", sig, false));
                        break;
                    }
                }
            }
        }
    }

    private static int[] coordCallSlots(List<UnreachableClassFile.Insn> insns, int callIdx) {
        boolean hasObj = insns.get(callIdx).desc().startsWith("(L");
        int need = hasObj ? 5 : 4;
        if (callIdx < need) return null;
        Integer z = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 1));
        Integer y = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2));
        Integer x = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 3));
        Integer obj = hasObj ? UnreachableFreshInstanceProofs.aloadSlot(insns.get(callIdx - 4))
                : Integer.valueOf(-1);
        Integer recv = UnreachableFreshInstanceProofs.aloadSlot(insns.get(callIdx - need));
        return (x != null && y != null && z != null && obj != null && recv != null)
                ? new int[] { recv, obj, x, y, z } : null;
    }

    private static boolean sameSlots(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length) return false;
        for (int k = 0; k < a.length; k++) if (a[k] != b[k]) return false;
        return true;
    }

    private static boolean disjoint(Set<String> a, Set<String> b) {
        for (String s : b) if (a.contains(s)) return false;
        return true;
    }

    private static boolean noConflictBetween(List<UnreachableClassFile.Insn> insns, int from,
            int to, Set<Integer> targets, int[] slots, Set<String> readFields,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (int k = from; k < to; k++) {
            if (targets.contains(insns.get(k).pc())) return false;
            UnreachableClassFile.Insn ins = insns.get(k);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            Integer ast = UnreachableFreshInstanceProofs.astoreSlot(ins);
            int inc = ins.op() == 132 ? ins.intVal() : -1;
            for (int s : slots) {
                if (s >= 0 && ((st != null && st == s) || (ast != null && ast == s) || inc == s)) {
                    return false;
                }
            }
            if (ins.op() == 181 || ins.op() == 179 || (ins.op() >= 79 && ins.op() <= 86)) return false;
            if (ins.op() >= 182 && ins.op() <= 185) {
                if ("java/util/Random".equals(ins.owner()) && "nextInt".equals(ins.name())) continue;
                Set<String> w = new HashSet<>();
                if (!analyzeReadOnly(ins, classes, new HashSet<>(), w, 0) || !disjoint(readFields, w)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean analyzeReadOnly(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> readFields,
            Set<String> writtenFields, int depth) {
        if (depth > 5) return false;
        if (call.op() == 182 && call.desc().startsWith("(II)L")) return true; // chunk lookup
        if (call.op() != 182 && call.op() != 183 && call.op() != 184) return false;
        String rk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + call.desc(), classes);
        UnreachableClassFile.Mth m = rk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (m == null) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if (op >= 79 && op <= 86) return false;
            if (op == 180 || op == 178) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) readFields.add(fk);
            } else if (op == 181 || op == 179) {
                if (op == 181 || !"Z".equals(ins.desc())) return false;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) writtenFields.add(fk);
            } else if (op >= 182 && op <= 185
                    && !analyzeReadOnly(ins, classes, readFields, writtenFields, depth + 1)) {
                return false;
            }
        }
        return true;
    }
}
