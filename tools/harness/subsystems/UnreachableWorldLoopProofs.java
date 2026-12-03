import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound bytecode loop proofs for dungeon floor non-negativity and constant-range upward loop
 * affine locals, plus orchestrator for {@link UnreachableWorldBounds}.
 */
final class UnreachableWorldLoopProofs {
    private UnreachableWorldLoopProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, int[]> intFieldRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, UnreachableWorldBounds.BlockLookup> blocks =
                UnreachableWorldBounds.findWorldBlockLookups(classes);
        Map<String, UnreachableWorldBounds.MatLookup> mats = blocks.isEmpty()
                ? Map.of() : findWorldMatLookups(classes, blocks);
        Map<String, Integer> staticIds = blocks.isEmpty()
                ? Map.of() : UnreachableStaticIds.resolveStaticFieldIds(classes);
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
            for (int i = 0; i < insns.size(); i++) pcToIdx.put(insns.get(i).pc(), i);
            Map<Integer, UnreachableCfg.GuardReason> found = new LinkedHashMap<>();
            if (!blocks.isEmpty()) {
                UnreachableWorldBounds.findTreeAndSelfGuards(
                        m, insns, targets, pcToIdx, classes, blocks, intFieldRanges, staticIds, found);
            }
            if (!mats.isEmpty()) findDungeonFloorGuards(m, insns, targets, pcToIdx, mats, found);
            findConstLoopAffineGuards(m, insns, targets, pcToIdx, found);
            if (!found.isEmpty()) out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putAll(found);
        }
    }

    private static Map<String, UnreachableWorldBounds.MatLookup> findWorldMatLookups(
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableWorldBounds.BlockLookup> blocks) {
        Map<String, String> staticTypes = UnreachableStaticIds.resolveStaticFieldTypes(classes);
        Map<String, UnreachableWorldBounds.MatLookup> out = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !m.desc().startsWith("(III)L")) {
                    continue;
                }
                if (UnreachableWorldBounds.hasSubclassOverride(c.name(), m.sig(), classes)) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                if (insns.size() < 10 || insns.get(0).op() != 42 || insns.get(1).op() != 27
                        || insns.get(2).op() != 28 || insns.get(3).op() != 29 || insns.get(4).op() != 182) {
                    continue;
                }
                String bKey = insns.get(4).owner() + "#" + insns.get(4).name() + insns.get(4).desc();
                if (!blocks.containsKey(bKey)
                        || !UnreachableHierarchy.isSubtype(c.name(), insns.get(4).owner(), classes)) continue;
                Integer st = UnreachableHierarchy.intStoreSlot(insns.get(5));
                if (st == null || !st.equals(UnreachableHierarchy.intLoadSlot(insns.get(6)))
                        || insns.get(7).op() != 154 || insns.get(8).op() != 178
                        || insns.get(9).op() != 176) continue;
                UnreachableClassFile.Insn gs = insns.get(8);
                String matCls = staticTypes.get(gs.owner() + "#" + gs.name() + ":" + gs.desc());
                if (matCls == null) continue;
                Set<String> falseSigs = collectConstFalseBoolSigs(matCls, classes);
                if (!falseSigs.isEmpty()) {
                    out.put(c.name() + "#" + m.sig(), new UnreachableWorldBounds.MatLookup(matCls, falseSigs));
                }
            }
        }
        return out;
    }

    private static Set<String> collectConstFalseBoolSigs(String clsName,
            Map<String, UnreachableClassFile.Cls> classes) {
        Set<String> sigs = new java.util.HashSet<>();
        UnreachableClassFile.Cls c = classes.get(clsName);
        if (c == null) return sigs;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if ("()Z".equals(m.desc()) && (m.access() & UnreachableClassFile.ACC_STATIC) == 0
                    && m.insns().size() == 2 && m.insns().get(0).op() == 3 && m.insns().get(1).op() == 172) {
                sigs.add(m.sig());
            }
        }
        return sigs;
    }

    private static void findDungeonFloorGuards(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<String, UnreachableWorldBounds.MatLookup> mats,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 45 < insns.size(); i++) {
            Integer yBase = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (yBase == null || insns.get(i + 1).op() != 4 || insns.get(i + 2).op() != 100) continue;
            Integer y1 = UnreachableHierarchy.intStoreSlot(insns.get(i + 3));
            if (y1 == null || y1.equals(yBase) || !y1.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 4)))
                    || !yBase.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 5)))
                    || insns.get(i + 7).op() != 96 || insns.get(i + 8).op() != 4
                    || insns.get(i + 9).op() != 96 || insns.get(i + 10).op() != 163) continue;
            Integer l1Exit = pcToIdx.get(insns.get(i + 10).branchTargets()[0]);
            if (l1Exit == null || l1Exit <= i + 25) continue;
            if (!hasDungeonFloorCheck(insns, i + 11, l1Exit, yBase, y1, mats)) continue;
            Set<Integer> cntCandidates = new LinkedHashSet<>();
            for (int k = i + 11; k < l1Exit; k++) {
                if (insns.get(k).op() == 132 && !y1.equals(insns.get(k).intVal()) && insns.get(k).aux() == 1) {
                    cntCandidates.add(insns.get(k).intVal());
                }
            }
            if (hasZeroInitCountGuard(insns, i, l1Exit, cntCandidates)) {
                markDownLoopNonNeg(m, insns, targets, pcToIdx, l1Exit, yBase, out);
            }
        }
    }

    private static boolean hasDungeonFloorCheck(List<UnreachableClassFile.Insn> insns,
            int start, int end, int yBase, int y1, Map<String, UnreachableWorldBounds.MatLookup> mats) {
        for (int k = start; k + 11 < end; k++) {
            UnreachableClassFile.Insn call = insns.get(k);
            if (call.op() != 182 || k < 2) continue;
            UnreachableWorldBounds.MatLookup ml = mats.get(call.owner() + "#" + call.name() + call.desc());
            if (ml == null || nonNull(UnreachableHierarchy.intLoadSlot(insns.get(k - 2))) != y1) continue;
            Integer mSlot = UnreachableFreshInstanceProofs.astoreSlot(insns.get(k + 1));
            if (mSlot != null && nonNull(UnreachableHierarchy.intLoadSlot(insns.get(k + 2))) == y1
                    && nonNull(UnreachableHierarchy.intLoadSlot(insns.get(k + 3))) == yBase
                    && insns.get(k + 4).op() == 4 && insns.get(k + 5).op() == 100
                    && insns.get(k + 6).op() == 160
                    && mSlot.equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(k + 7)))
                    && insns.get(k + 8).op() == 182
                    && ml.falseSigs().contains(insns.get(k + 8).name() + insns.get(k + 8).desc())
                    && insns.get(k + 9).op() == 154 && insns.get(k + 10).op() == 3
                    && insns.get(k + 11).op() == 172) return true;
        }
        return false;
    }

    private static boolean hasZeroInitCountGuard(List<UnreachableClassFile.Insn> insns,
            int loopStart, int l1Exit, Set<Integer> candidates) {
        for (int c : candidates) {
            boolean zeroInit = false;
            for (int j = Math.max(1, loopStart - 25); j < loopStart; j++) {
                if (Integer.valueOf(c).equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))
                        && insns.get(j - 1).op() == 3) zeroInit = true;
            }
            if (!zeroInit) continue;
            for (int j = l1Exit; j + 2 < Math.min(insns.size(), l1Exit + 20); j++) {
                if (c == nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                        && Integer.valueOf(1).equals(UnreachableHierarchy.intConstOf(insns.get(j + 1)))
                        && insns.get(j + 2).op() == 161) return true;
            }
        }
        return false;
    }

    private static void markDownLoopNonNeg(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, int from, int yBase,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = from; i + 12 < insns.size(); i++) {
            if (!Integer.valueOf(yBase).equals(UnreachableHierarchy.intLoadSlot(insns.get(i)))
                    || insns.get(i + 2).op() != 96) continue;
            Integer y2 = UnreachableHierarchy.intStoreSlot(insns.get(i + 3));
            if (y2 == null || y2.equals(yBase)) continue;
            int hdr = i + 4;
            if (!y2.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr)))
                    || !Integer.valueOf(yBase).equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr + 1)))
                    || insns.get(hdr + 2).op() != 4 || insns.get(hdr + 3).op() != 100
                    || insns.get(hdr + 4).op() != 161) continue;
            Integer exitIdx = pcToIdx.get(insns.get(hdr + 4).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= hdr + 6) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167
                    || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) continue;
            UnreachableClassFile.Insn dec = insns.get(backIdx - 1);
            if (dec.op() != 132 || dec.intVal() != y2 || dec.aux() != -1) continue;
            if (hasWrites(insns, y2, hdr, backIdx - 1) || hasWrites(insns, yBase, hdr, backIdx)
                    || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, hdr + 5, backIdx - 1)) continue;
            for (int j = hdr + 5; j + 1 < backIdx; j++) {
                if (y2.equals(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                        && insns.get(j + 1).op() == 155 && !targets.contains(insns.get(j + 1).pc())) {
                    out.put(j + 1, new UnreachableCfg.GuardReason("int-range", "slot" + y2 + ">=0", false));
                }
            }
        }
    }

    private static void findConstLoopAffineGuards(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 10 < insns.size(); i++) {
            Integer c0 = UnreachableHierarchy.intConstOf(insns.get(i));
            Integer v = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
            int hdr = i + 2;
            Integer c1 = UnreachableHierarchy.intConstOf(insns.get(hdr + 1));
            if (c0 == null || v == null || c1 == null || c0 > c1
                    || !v.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr)))
                    || insns.get(hdr + 2).op() != 163) continue;
            Integer exitIdx = pcToIdx.get(insns.get(hdr + 2).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= hdr + 6) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167
                    || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) continue;
            UnreachableClassFile.Insn inc = insns.get(backIdx - 1);
            if (inc.op() != 132 || inc.intVal() != v || inc.aux() != 1) continue;
            if (hasWrites(insns, v, hdr, backIdx - 1)
                    || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, hdr + 3, backIdx - 1)) continue;
            int bodyStart = hdr + 3;
            for (int j = bodyStart; j + 3 < backIdx - 1; j++) {
                Integer off = UnreachableHierarchy.intConstOf(insns.get(j + 1));
                Integer s = UnreachableHierarchy.intStoreSlot(insns.get(j + 3));
                if (off == null || s == null || s.equals(v)
                        || !v.equals(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                        || insns.get(j + 2).op() != 96 || UnreachableBounds.anyTarget(insns, targets, j, j + 3)
                        || hasOtherWritesInLoop(insns, s, j + 3, bodyStart, backIdx - 1)) continue;
                int lo = c0 + off, hi = c1 + off;
                for (int k = j + 4; k < backIdx - 1; k++) {
                    int op = insns.get(k).op();
                    Integer cmpConst = UnreachableBounds.matchSlotCmpConst(insns, k, s, targets);
                    if (cmpConst != null && op == 163 && hi <= cmpConst) {
                        out.put(k, new UnreachableCfg.GuardReason(
                                "int-range", "slot" + s + "in[" + lo + "," + hi + "]", false));
                    }
                }
            }
        }
    }

    private static boolean hasOtherWritesInLoop(List<UnreachableClassFile.Insn> insns,
            int slot, int okIdx, int s, int e) {
        for (int i = s; i < e; i++) {
            if (i == okIdx) continue;
            if (insns.get(i).op() == 132 && insns.get(i).intVal() == slot) return true;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st != null && st == slot) return true;
        }
        return false;
    }

    static boolean hasWrites(List<UnreachableClassFile.Insn> insns, int slot, int from, int to) {
        for (int i = from; i < to; i++) {
            if (insns.get(i).op() == 132 && insns.get(i).intVal() == slot) return true;
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st != null && st == slot) return true;
        }
        return false;
    }

    static int nonNull(Integer v) {
        return v == null ? -1 : v;
    }
}
