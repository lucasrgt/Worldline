import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR effectively-final constant-length static array proof: identifies static array
 * fields unconditionally initialized once in {@code <clinit>} with a constant positive length and
 * eliminates dead null and {@code arraylength} guards on direct or local-copied reads.
 */
final class UnreachableStaticArrayProofs {
    private UnreachableStaticArrayProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> staticArrays = findConstStaticArrays(classes, reachable, cfgs);
        if (staticArrays.isEmpty()) return;
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            Map<Integer, UnreachableCfg.GuardReason> found = new LinkedHashMap<>();
            findStaticArrayGuards(m, insns, targets, pcToIdx, cfg, classes, staticArrays, found);
            if (!found.isEmpty()) out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putAll(found);
        }
    }

    private static Map<String, Integer> findConstStaticArrays(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Integer> writes = new HashMap<>(), lengths = new HashMap<>();
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 179 || !ins.desc().startsWith("[")) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null) continue;
                writes.merge(fk, 1, Integer::sum);
                if (owner.equals(fk.substring(0, fk.indexOf('#'))) && "<clinit>".equals(m.name())
                        && straightLineBeforeClinitPut(owner, m, i, fk, classes)) {
                    Integer len = matchInitArrayLen(insns, i);
                    if (len != null && len > 0) lengths.put(fk, len);
                }
            }
        }
        Map<String, Integer> out = new HashMap<>();
        lengths.forEach((fk, len) -> { if (writes.getOrDefault(fk, 0) == 1) out.put(fk, len); });
        return out;
    }

    private static boolean straightLineBeforeClinitPut(String owner, UnreachableClassFile.Mth m, int putIdx,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < putIdx; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (targets.contains(ins.pc()) || (op >= 153 && op <= 177) || op == 191
                    || op == 198 || op == 199 || op == 200) return false;
            if (op == 178 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if ((op >= 182 && op <= 185) && (owner.equals(ins.owner()) || !ins.owner().startsWith("java/"))) {
                return false;
            }
        }
        return true;
    }

    private static Integer matchInitArrayLen(List<UnreachableClassFile.Insn> insns, int putIdx) {
        for (int k = putIdx - 1; k >= Math.max(1, putIdx - 40); k--) {
            int op = insns.get(k).op();
            if (op == 179 || op == 167 || (op >= 153 && op <= 166) || op == 198 || op == 199) return null;
            if (op == 188 || op == 189) return UnreachableHierarchy.intConstOf(insns.get(k - 1));
        }
        return null;
    }

    private static void findStaticArrayGuards(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticArrays,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        Map<Integer, String> cand = new LinkedHashMap<>();
        for (int i = 1; i < n; i++) {
            if (!cfg.live().get(i) || targets.contains(insns.get(i).pc())) continue;
            int op = insns.get(i).op();
            if (op == 198 || op == 199) {
                String fk = directStaticArrayAt(insns.get(i - 1), classes, staticArrays);
                if (fk != null) out.putIfAbsent(i, new UnreachableCfg.GuardReason("nonnull-field", fk, op == 199));
            } else if (op >= 153 && op <= 158 && i >= 2 && !targets.contains(insns.get(i - 1).pc())
                    && insns.get(i - 1).op() == 190) {
                String fk = directStaticArrayAt(insns.get(i - 2), classes, staticArrays);
                if (fk != null) {
                    int len = staticArrays.get(fk);
                    out.putIfAbsent(i, new UnreachableCfg.GuardReason("int-range",
                            "const-array-len:" + fk + "=" + len, UnreachableFieldRangeProofs.evalCmp(op, len, 0)));
                }
            }
            Integer st = UnreachableLocalNullProofs.astoreSlot(insns.get(i));
            String fk = st != null ? directStaticArrayAt(insns.get(i - 1), classes, staticArrays) : null;
            if (fk != null) cand.putIfAbsent(st, fk);
        }
        for (Map.Entry<Integer, String> e : cand.entrySet()) {
            int slot = e.getKey(), len = staticArrays.get(e.getValue());
            String fk = e.getValue();
            int[] mask = new int[n];
            mask[0] = 1;
            Deque<Integer> q = new ArrayDeque<>();
            q.add(0);
            while (!q.isEmpty()) {
                int i = q.poll();
                if (!cfg.live().get(i)) continue;
                int outM = nextArrMask(insns, targets, cfg, i, slot, fk, classes, staticArrays, mask[i]);
                UnreachableLocalNullProofs.propagateSuccs(m, insns, pcToIdx, cfg, i, outM, mask, q);
            }
            for (int i = 1; i < n; i++) {
                if (!cfg.live().get(i) || targets.contains(insns.get(i).pc())) continue;
                int op = insns.get(i).op();
                if ((op == 198 || op == 199)
                        && Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))
                        && mask[i - 1] == 2) {
                    out.putIfAbsent(i, new UnreachableCfg.GuardReason("nonnull-field", fk, op == 199));
                } else if (op >= 153 && op <= 158 && i >= 2 && !targets.contains(insns.get(i - 1).pc())
                        && insns.get(i - 1).op() == 190
                        && Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2)))
                        && mask[i - 2] == 2) {
                    out.putIfAbsent(i, new UnreachableCfg.GuardReason("int-range",
                            "const-array-len:" + fk + "=" + len, UnreachableFieldRangeProofs.evalCmp(op, len, 0)));
                }
            }
        }
    }

    private static int nextArrMask(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int i, int slot, String fk, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Integer> staticArrays, int cur) {
        UnreachableClassFile.Insn ins = insns.get(i);
        if (UnreachableLocalNullProofs.overwritesRefSlot(ins, slot)) return 1;
        Integer st = UnreachableLocalNullProofs.astoreSlot(ins);
        if (st == null || st != slot) return cur;
        return (i > 0 && !targets.contains(ins.pc()) && cfg.live().get(i - 1)
                && fk.equals(directStaticArrayAt(insns.get(i - 1), classes, staticArrays))) ? 2 : 1;
    }

    private static String directStaticArrayAt(UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Integer> staticArrays) {
        if (ins.op() != 178) return null;
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        return fk != null && staticArrays.containsKey(fk) ? fk : null;
    }
}
