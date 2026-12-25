import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound intra-procedural local-null forward dataflow proof and shared slot-overwrite / CFG
 * propagation helpers for extended bytecode reachability rules.
 */
final class UnreachableLocalNullProofs {
    private UnreachableLocalNullProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = indexPcs(insns);
            Map<Integer, UnreachableCfg.GuardReason> found = new LinkedHashMap<>();
            findLocalNullGuards(m, insns, targets, pcToIdx, cfg, found);
            if (!found.isEmpty()) out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putAll(found);
        }
    }

    static boolean overwritesSlotNonInt(UnreachableClassFile.Insn ins, int slot) {
        int op = ins.op();
        if ((op == 56 || op == 58) && ins.intVal() == slot) return true;
        if ((op == 55 || op == 57) && (ins.intVal() == slot || ins.intVal() == slot - 1)) return true;
        if ((op >= 67 && op <= 70) || (op >= 75 && op <= 78)) return (op - 63) % 4 == slot;
        if ((op >= 63 && op <= 66) || (op >= 71 && op <= 74)) {
            int s = (op - 63) % 4;
            return s == slot || s == slot - 1;
        }
        return false;
    }

    static boolean overwritesRefSlot(UnreachableClassFile.Insn ins, int slot) {
        int op = ins.op();
        Integer is = UnreachableHierarchy.intStoreSlot(ins);
        if ((is != null && is == slot) || (op == 132 && ins.intVal() == slot)) return true;
        if (op == 56 && ins.intVal() == slot) return true;
        if (op >= 67 && op <= 70 && op - 67 == slot) return true;
        if ((op == 55 || op == 57) && (ins.intVal() == slot || ins.intVal() == slot - 1)) return true;
        if ((op >= 63 && op <= 66) || (op >= 71 && op <= 74)) {
            int s = (op - 63) % 4;
            return s == slot || s == slot - 1;
        }
        return false;
    }

    static Integer astoreSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 58) return ins.intVal();
        return (op >= 75 && op <= 78) ? op - 75 : null;
    }

    static boolean writesAnyRefSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            Integer st = astoreSlot(ins);
            if ((st != null && st == slot) || overwritesRefSlot(ins, slot)) return true;
        }
        return false;
    }

    static Map<Integer, Integer> indexPcs(List<UnreachableClassFile.Insn> insns) {
        Map<Integer, Integer> m = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) m.put(insns.get(i).pc(), i);
        return m;
    }

    static void propagateSuccs(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg, int i, int outM,
            int[] mask, Deque<Integer> q) {
        UnreachableClassFile.Insn ins = insns.get(i);
        int op = ins.op(), n = insns.size();
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                pushM(pcToIdx.get(ex.handlerPc()), outM, mask, q);
            }
        }
        if ((op >= 172 && op <= 177) || op == 191 || op == 169) return;
        if (op == 167 || op == 200) { pushM(pcToIdx.get(ins.branchTargets()[0]), outM, mask, q); return; }
        if (op == 170 || op == 171) {
            int s = (op == 170 && cfg.guardReasons().containsKey(i)) ? 1 : 0;
            for (int k = s; k < ins.branchTargets().length; k++) {
                pushM(pcToIdx.get(ins.branchTargets()[k]), outM, mask, q);
            }
            return;
        }
        if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
            UnreachableCfg.GuardReason g = cfg.guardReasons().get(i);
            if (g == null || g.taken()) pushM(pcToIdx.get(ins.branchTargets()[0]), outM, mask, q);
            if ((g == null || !g.taken()) && i + 1 < n) pushM(i + 1, outM, mask, q);
            return;
        }
        if (i + 1 < n) pushM(i + 1, outM, mask, q);
    }

    private static void findLocalNullGuards(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int ps = UnreachableBounds.paramSlotCount(m);
        Set<Integer> nullSlots = new HashSet<>();
        for (int i = 1; i < insns.size(); i++) {
            if (!cfg.live().get(i) || targets.contains(insns.get(i).pc()) || !cfg.live().get(i - 1)) continue;
            Integer st = astoreSlot(insns.get(i));
            if (st != null && st >= ps && insns.get(i - 1).op() == 1) nullSlots.add(st);
        }
        for (int slot : nullSlots) {
            if (!hasRefNullCmp(insns, targets, cfg, slot)) continue;
            int n = insns.size();
            int[] mask = new int[n];
            mask[0] = 1;
            Deque<Integer> q = new ArrayDeque<>();
            q.add(0);
            while (!q.isEmpty()) {
                int i = q.poll();
                if (!cfg.live().get(i)) continue;
                int outM = nextNullMask(insns, targets, cfg, i, slot, mask[i]);
                propagateSuccs(m, insns, pcToIdx, cfg, i, outM, mask, q);
            }
            for (int i = 1; i < n; i++) {
                int op = insns.get(i).op();
                if (!cfg.live().get(i) || (op != 198 && op != 199) || targets.contains(insns.get(i).pc())) {
                    continue;
                }
                Integer ld = UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1));
                if (ld != null && ld == slot && mask[i - 1] == 2) {
                    out.putIfAbsent(i, new UnreachableCfg.GuardReason("local-null", "slot" + slot, op == 198));
                }
            }
        }
    }

    private static boolean hasRefNullCmp(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int slot) {
        for (int i = 1; i < insns.size(); i++) {
            int op = insns.get(i).op();
            if (cfg.live().get(i) && (op == 198 || op == 199) && !targets.contains(insns.get(i).pc())
                    && Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) {
                return true;
            }
        }
        return false;
    }

    private static int nextNullMask(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int i, int slot, int cur) {
        UnreachableClassFile.Insn ins = insns.get(i);
        if (overwritesRefSlot(ins, slot)) return 1;
        Integer st = astoreSlot(ins);
        if (st == null || st != slot) return cur;
        return (i > 0 && !targets.contains(ins.pc()) && cfg.live().get(i - 1) && insns.get(i - 1).op() == 1)
                ? 2 : 1;
    }

    private static void pushM(Integer idx, int m, int[] mask, Deque<Integer> q) {
        if (idx != null && (mask[idx] | m) != mask[idx]) { mask[idx] |= m; q.add(idx); }
    }
}
