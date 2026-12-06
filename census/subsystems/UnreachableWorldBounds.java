import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * World block/material lookup analysis and sound post-Loop-1 tree ceiling / self-offset height
 * proofs over closed JAR bytecode.
 */
final class UnreachableWorldBounds {
    private UnreachableWorldBounds() { }

    record BlockLookup(int maxY) { }
    record MatLookup(String airMatCls, Set<String> falseSigs) { }
    record ParamSlot(int argIdx, int slot, int tailLen) { }

    static List<ParamSlot> intParams(UnreachableClassFile.Mth m) {
        return primParams(m, false);
    }

    static List<ParamSlot> intOrBoolParams(UnreachableClassFile.Mth m) {
        return primParams(m, true);
    }

    private static List<ParamSlot> primParams(UnreachableClassFile.Mth m, boolean includeBool) {
        List<Integer> slots = new ArrayList<>();
        List<Character> kinds = new ArrayList<>();
        String d = m.desc();
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        for (int i = 1; d.charAt(i) != ')'; i++) {
            char ch = d.charAt(i);
            slots.add(slot);
            kinds.add(ch);
            if (ch == 'L') i = d.indexOf(';', i);
            else if (ch == '[') {
                while (d.charAt(i) == '[') i++;
                if (d.charAt(i) == 'L') i = d.indexOf(';', i);
            }
            slot += (ch == 'J' || ch == 'D') ? 2 : 1;
        }
        int n = slots.size();
        List<ParamSlot> out = new ArrayList<>();
        for (int p = 0; p < n; p++) {
            char k = kinds.get(p);
            if (k == 'I' || (includeBool && k == 'Z')) out.add(new ParamSlot(p, slots.get(p), n - p));
        }
        return out;
    }

    static Map<String, BlockLookup> findWorldBlockLookups(Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, BlockLookup> out = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !"(III)I".equals(m.desc())) continue;
                if (hasSubclassOverride(c.name(), m.sig(), classes)) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                if (insns.size() >= 23 && isBoundedWorldGetId(insns)) {
                    out.put(c.name() + "#" + m.sig(),
                            new BlockLookup(UnreachableHierarchy.intConstOf(insns.get(19))));
                }
            }
        }
        return out;
    }

    private static boolean isBoundedWorldGetId(List<UnreachableClassFile.Insn> insns) {
        Integer xLo = UnreachableHierarchy.intConstOf(insns.get(1));
        Integer zLo = UnreachableHierarchy.intConstOf(insns.get(4));
        Integer xHi = UnreachableHierarchy.intConstOf(insns.get(7));
        Integer zHi = UnreachableHierarchy.intConstOf(insns.get(10));
        Integer maxY = UnreachableHierarchy.intConstOf(insns.get(19));
        if (xLo == null || zLo == null || xHi == null || zHi == null || maxY == null) return false;
        if (xLo > -1_000_000 || zLo > -1_000_000 || xHi < 1_000_000 || zHi < 1_000_000
                || maxY < 128 || maxY > 1024) return false;
        int retZeroPc = insns.get(12).pc(), nextPc = insns.get(14).pc(), yEndPc = insns.get(22).pc();
        return insns.get(0).op() == 27 && insns.get(2).op() == 161
                && insns.get(2).branchTargets()[0] == retZeroPc
                && insns.get(3).op() == 29 && insns.get(5).op() == 161
                && insns.get(5).branchTargets()[0] == retZeroPc
                && insns.get(6).op() == 27 && insns.get(8).op() == 162
                && insns.get(8).branchTargets()[0] == retZeroPc
                && insns.get(9).op() == 29 && (insns.get(11).op() == 164 || insns.get(11).op() == 161)
                && insns.get(11).branchTargets()[0] == nextPc
                && insns.get(12).op() == 3 && insns.get(13).op() == 172
                && insns.get(14).op() == 28 && insns.get(15).op() == 156
                && insns.get(15).branchTargets()[0] == insns.get(18).pc()
                && insns.get(16).op() == 3 && insns.get(17).op() == 172
                && insns.get(18).op() == 28 && insns.get(20).op() == 161
                && insns.get(20).branchTargets()[0] > yEndPc
                && insns.get(21).op() == 3 && insns.get(22).op() == 172;
    }

    static boolean hasSubclassOverride(String base, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.Cls c : classes.values()) {
            if (!c.name().equals(base) && UnreachableHierarchy.isSubtype(c.name(), base, classes)
                    && c.bySig().containsKey(sig)) return true;
        }
        return false;
    }

    static void findTreeAndSelfGuards(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, BlockLookup> blocks, Map<String, int[]> intFieldRanges,
            Map<String, Integer> staticIds, Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 18 < insns.size(); i++) {
            Integer base = UnreachableHierarchy.intLoadSlot(insns.get(i));
            Integer minVal = UnreachableHierarchy.intConstOf(insns.get(i + 1));
            if (base == null || minVal == null || minVal < 1 || insns.get(i + 2).op() != 161) continue;
            Integer g1Target = pcToIdx.get(insns.get(i + 2).branchTargets()[0]);
            if (g1Target == null || g1Target <= i + 9) continue;
            int[] expr1 = UnreachableLoopBounds.matchAdd3(insns, i + 3);
            if (expr1 == null || expr1[2] != 1 || (expr1[0] != base && expr1[1] != base)) continue;
            int hSlot = expr1[0] == base ? expr1[1] : expr1[0];
            Integer maxVal = UnreachableHierarchy.intConstOf(insns.get(i + 8));
            int entryBr = insns.get(i + 9).op();
            if (maxVal == null || maxVal < 128 || maxVal > 1024 || (entryBr != 164 && entryBr != 161)) {
                continue;
            }
            Integer afterIdx = pcToIdx.get(insns.get(i + 9).branchTargets()[0]);
            if (afterIdx == null || afterIdx <= g1Target || afterIdx + 8 >= insns.size()) continue;
            if (insns.get(afterIdx - 1).op() != 172
                    || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 9)) continue;
            if (!boundedHeightSlot(insns, hSlot, i, intFieldRanges, classes)
                    || UnreachableWorldLoopProofs.hasWrites(insns, hSlot, i + 3, insns.size())) continue;
            Integer flagSlot = findInitOneBefore(insns, i);
            if (flagSlot == null || !base.equals(UnreachableHierarchy.intLoadSlot(insns.get(afterIdx)))) {
                continue;
            }
            Integer ySlot = UnreachableHierarchy.intStoreSlot(insns.get(afterIdx + 1));
            int hdr = afterIdx + 2;
            if (ySlot == null || ySlot.equals(base) || ySlot.equals(flagSlot)
                    || !ySlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr)))) continue;
            int[] expr2 = UnreachableLoopBounds.matchAdd3(insns, hdr + 1);
            if (expr2 == null || expr2[0] != expr1[0] || expr2[1] != expr1[1] || expr2[2] != 1
                    || insns.get(hdr + 6).op() != 163) continue;
            Integer exitIdx = pcToIdx.get(insns.get(hdr + 6).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= hdr + 10 || exitIdx + 3 >= insns.size()) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167
                    || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) continue;
            UnreachableClassFile.Insn inc = insns.get(backIdx - 1);
            if (inc.op() != 132 || inc.intVal() != ySlot || inc.aux() != 1) continue;
            if (!validCeilingLoopBody(m, insns, pcToIdx, hdr + 7, backIdx - 1, ySlot, flagSlot, maxVal)) {
                continue;
            }
            if (!flagSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(exitIdx)))
                    || insns.get(exitIdx + 1).op() != 154 || insns.get(exitIdx + 2).op() != 3
                    || insns.get(exitIdx + 3).op() != 172) continue;
            markPostLoopChecks(insns, targets, pcToIdx, exitIdx + 4,
                    base, hSlot, maxVal, classes, blocks, staticIds, out);
        }
    }

    private static boolean validCeilingLoopBody(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Map<Integer, Integer> pcToIdx, int start, int end, int ySlot, int flagSlot, int maxVal) {
        if (UnreachableWorldLoopProofs.hasWrites(insns, ySlot, start, end)
                || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, start, end)) return false;
        boolean foundClear = false;
        int loops = 0;
        for (int j = start; j < end; j++) {
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(j));
            if (st != null && st == flagSlot && (j == 0 || insns.get(j - 1).op() != 3)) return false;
            if (insns.get(j).op() == 132 && insns.get(j).intVal() == flagSlot) return false;
            if (j + 2 < end
                    && UnreachableWorldLoopProofs.nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j))) == ySlot
                    && Integer.valueOf(maxVal).equals(UnreachableHierarchy.intConstOf(insns.get(j + 1)))
                    && insns.get(j + 2).op() == 162) {
                Integer clr = pcToIdx.get(insns.get(j + 2).branchTargets()[0]);
                if (clr != null && clr > j + 2 && clr + 1 < end && insns.get(clr).op() == 3
                        && Integer.valueOf(flagSlot).equals(
                                UnreachableHierarchy.intStoreSlot(insns.get(clr + 1)))) {
                    foundClear = true;
                }
            }
            if (insns.get(j).op() == 163 && j > start && insns.get(j - 1).op() == 96) loops++;
        }
        return foundClear && loops == 2 && nonNegativeBoxRadii(insns, start, end);
    }

    private static boolean nonNegativeBoxRadii(List<UnreachableClassFile.Insn> insns, int start, int end) {
        for (int j = start; j + 1 < end; j++) {
            Integer rSlot = UnreachableHierarchy.intLoadSlot(insns.get(j));
            if (rSlot == null || insns.get(j + 1).op() != 100) continue;
            for (int k = 0; k < end; k++) {
                Integer st = UnreachableHierarchy.intStoreSlot(insns.get(k));
                if (st != null && st.equals(rSlot) && k > 0 && Integer.valueOf(-1).equals(
                        UnreachableHierarchy.intConstOf(insns.get(k - 1)))) return false;
            }
        }
        return true;
    }

    private static void markPostLoopChecks(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, int postIdx, int base, int hSlot, int maxVal,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, BlockLookup> blocks,
            Map<String, Integer> staticIds, Map<Integer, UnreachableCfg.GuardReason> out) {
        int idChk = findNonZeroWorldBlockGuard(insns, targets, pcToIdx, postIdx, base, classes, blocks, staticIds);
        if (idChk < 0) return;
        for (int j = idChk; j + 6 < insns.size(); j++) {
            if (UnreachableWorldLoopProofs.hasWrites(insns, base, postIdx, j + 6)
                    || UnreachableWorldLoopProofs.hasWrites(insns, hSlot, postIdx, j + 6)) break;
            int s0 = UnreachableWorldLoopProofs.nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j)));
            int s1 = UnreachableWorldLoopProofs.nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j + 1)));
            int s2 = UnreachableWorldLoopProofs.nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j + 2)));
            if (j < postIdx + 48 && s0 == base
                    && Integer.valueOf(maxVal).equals(UnreachableHierarchy.intConstOf(insns.get(j + 1)))
                    && s2 == hSlot && insns.get(j + 3).op() == 100 && insns.get(j + 4).op() == 4
                    && insns.get(j + 5).op() == 100 && insns.get(j + 6).op() == 161
                    && !UnreachableBounds.anyTarget(insns, targets, j + 1, j + 6)
                    && insns.get(j + 7).op() == 3 && insns.get(j + 8).op() == 172) {
                out.put(j + 6, new UnreachableCfg.GuardReason(
                        "int-range", "slot" + base + "<" + (maxVal - 1) + "-h", true));
            }
            if (s0 == base && s1 == base && s2 == hSlot
                    && insns.get(j + 3).op() == 96 && insns.get(j + 4).op() == 4
                    && insns.get(j + 5).op() == 100 && insns.get(j + 6).op() == 161
                    && !UnreachableBounds.anyTarget(insns, targets, j + 1, j + 6)) {
                out.put(j + 6, new UnreachableCfg.GuardReason(
                        "int-range", "slot" + base + "<slot" + base + "+h-1", true));
            }
        }
    }

    private static int findNonZeroWorldBlockGuard(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, int postIdx, int base, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, BlockLookup> blocks, Map<String, Integer> staticIds) {
        int limit = Math.min(insns.size(), postIdx + 24);
        int callIdx = -1, idSlot = -1;
        for (int j = postIdx; j < limit; j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.op() == 182 && blocks.containsKey(ins.owner() + "#" + ins.name() + ins.desc())
                    && j >= postIdx + 5
                    && UnreachableWorldLoopProofs.nonNull(UnreachableHierarchy.intLoadSlot(insns.get(j - 4))) == base
                    && insns.get(j - 3).op() == 4 && insns.get(j - 2).op() == 100
                    && !UnreachableBounds.anyTarget(insns, targets, postIdx + 1, j + 1)) {
                Integer st = j + 1 < insns.size() ? UnreachableHierarchy.intStoreSlot(insns.get(j + 1)) : null;
                if (st != null) { callIdx = j; idSlot = st; break; }
            }
        }
        if (callIdx < 0) return -1;
        Integer passTarget = null;
        for (int k = callIdx + 2; k + 5 < Math.min(insns.size(), callIdx + 28); k += 4) {
            if (!Integer.valueOf(idSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(k)))) return -1;
            Integer sid = UnreachableStaticIds.resolveStaticIdLoad(insns, k + 1, classes, staticIds);
            if (sid == null || sid <= 0) return -1;
            int op = insns.get(k + 3).op();
            Integer tgt = pcToIdx.get(insns.get(k + 3).branchTargets()[0]);
            if (tgt == null || tgt <= k + 3) return -1;
            if (op == 159) {
                if (passTarget != null && !passTarget.equals(tgt)) return -1;
                passTarget = tgt;
                if (k + 6 == passTarget && insns.get(k + 4).op() == 3 && insns.get(k + 5).op() == 172) {
                    return passTarget;
                }
            } else if (op == 160) {
                if (insns.get(tgt).op() == 3 && insns.get(tgt + 1).op() == 172
                        && (passTarget == null || passTarget == k + 4)) {
                    return k + 4;
                }
                return -1;
            } else {
                return -1;
            }
        }
        return -1;
    }

    private static boolean boundedHeightSlot(List<UnreachableClassFile.Insn> insns, int hSlot, int before,
            Map<String, int[]> ranges, Map<String, UnreachableClassFile.Cls> classes) {
        int writes = 0;
        for (int i = 0; i < before; i++) {
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st == null || st != hSlot) continue;
            writes++;
            if (i < 4) return false;
            Integer c = UnreachableHierarchy.intConstOf(insns.get(i - 2));
            if (c != null && c >= 4 && c <= 100) continue;
            if (insns.get(i - 2).op() == 180 && "I".equals(insns.get(i - 2).desc())) {
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i - 2).owner(), insns.get(i - 2).name(), "I", classes);
                int[] r = fk != null ? ranges.get(fk) : null;
                if (r != null && r[2] >= 2 && r[3] <= 1000) continue;
            }
            return false;
        }
        return writes == 1;
    }

    private static Integer findInitOneBefore(List<UnreachableClassFile.Insn> insns, int idx) {
        for (int j = idx - 1; j >= Math.max(1, idx - 8); j--) {
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(j));
            if (st != null && insns.get(j - 1).op() == 4) return st;
        }
        return null;
    }
}
