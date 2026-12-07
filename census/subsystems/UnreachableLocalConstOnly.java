import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The {@code local-const-only} rule: comparisons of a local int slot that only ever stores one constant. */
final class UnreachableLocalConstOnly {
    private UnreachableLocalConstOnly() { }

    /**
     * Local int slots (not parameters) whose every live store writes one constant literal: no
     * {@code iinc}, no store of a computed value and no store of another type to the slot or, for
     * a long or double, to the slot below it. Each live comparison of the slot is then decided by
     * the forward dataflow of {@code UnreachableLocalConstProofs.propConst} (rule {@code local-const-only}).
     */
    static void find(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets, UnreachableCfg.CfgResult cfg,
            Map<Integer, UnreachableCfg.GuardReason> found) {
        int ps = UnreachableBounds.paramSlotCount(m);
        Map<Integer, Integer> value = new HashMap<>();
        Set<Integer> spoiled = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null) {
                if (!cfg.live().get(i)) continue;
                Integer cv = (i == 0 || targets.contains(ins.pc()) || !cfg.live().get(i - 1)) ? null
                        : UnreachableHierarchy.intConstOf(insns.get(i - 1));
                if (cv == null || (value.containsKey(st) && !value.get(st).equals(cv))) spoiled.add(st);
                else value.put(st, cv);
            } else if (op == 132) {
                spoiled.add(ins.intVal());
            } else if (op >= 55 && op <= 58) {
                spoiled.add(ins.intVal());
                if (op == 55 || op == 57) spoiled.add(ins.intVal() + 1);
            } else if (op >= 63 && op <= 78) {
                int slot = (op - 63) % 4;
                spoiled.add(slot);
                if (op <= 66 || (op >= 71 && op <= 74)) spoiled.add(slot + 1);
            }
        }
        if (value.keySet().stream().allMatch(spoiled::contains)) return;
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        Map<Integer, UnreachableCfg.GuardReason> only = new LinkedHashMap<>();
        for (Map.Entry<Integer, Integer> e : value.entrySet()) {
            if (e.getKey() < ps || spoiled.contains(e.getKey())) continue;
            UnreachableLocalConstProofs.propConst(m, insns, targets, pcToIdx, cfg, e.getKey(), e.getValue(), only);
        }
        for (Map.Entry<Integer, UnreachableCfg.GuardReason> e : only.entrySet()) {
            UnreachableCfg.GuardReason g = e.getValue();
            found.putIfAbsent(e.getKey(), new UnreachableCfg.GuardReason(g.kind(),
                    g.detail().replace("local-const:", "local-const-only:"), g.taken()));
        }
    }

    /** Runs dead-guarded {@code local-const}, {@code local-const-only}, and general {@code local-const}. */
    static void findAll(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, UnreachableCfg.CfgResult cfg,
            Map<Integer, UnreachableCfg.GuardReason> found) {
        int ps = UnreachableBounds.paramSlotCount(m);
        Map<Integer, Set<Integer>> liveKs = new HashMap<>();
        Set<Integer> hasDead = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            Integer st = op == 132 ? Integer.valueOf(ins.intVal()) : UnreachableHierarchy.intStoreSlot(ins);
            if (st == null || st < ps) continue;
            if (!cfg.live().get(i)) { hasDead.add(st); continue; }
            if (op != 132 && i > 0 && !targets.contains(ins.pc()) && cfg.live().get(i - 1)) {
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                if (cv != null) liveKs.computeIfAbsent(st, x -> new HashSet<>()).add(cv);
            }
        }
        if (liveKs.isEmpty()) return;
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
        if (!cfg.guardReasons().isEmpty()) {
            for (int s : hasDead) {
                Set<Integer> ks = liveKs.get(s);
                if (ks != null && hasSlotCmp(insns, targets, cfg, s)) {
                    for (int k : ks) {
                        UnreachableLocalConstProofs.propConst(m, insns, targets, pcToIdx, cfg, s, k, found);
                    }
                }
            }
        }
        find(m, insns, targets, cfg, found);
        for (Map.Entry<Integer, Set<Integer>> e : liveKs.entrySet()) {
            if (!hasSlotCmp(insns, targets, cfg, e.getKey())) continue;
            for (int k : e.getValue()) {
                UnreachableLocalConstProofs.propConst(m, insns, targets, pcToIdx, cfg, e.getKey(), k, found);
            }
        }
    }

    private static boolean hasSlotCmp(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, int slot) {
        for (int i = 1; i < insns.size(); i++) {
            int op = insns.get(i).op();
            if (cfg.live().get(i) && op >= 153 && op <= 164
                    && UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets) != null) return true;
        }
        return false;
    }
}
