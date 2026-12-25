import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound overflow-safe integer loop-bound bytecode proofs: clamped downward loops, bounded-entry
 * upward loops, and constant-offset downward loops.
 */
final class UnreachableLoopBounds {
    private UnreachableLoopBounds() { }

    static void findAll(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        findClampedDownLoop(m, insns, targets, pcToIdx, out);
        findBoundedUpLoop(m, insns, targets, pcToIdx, out);
        findOffsetDownLoop(m, insns, targets, pcToIdx, out);
    }

    private static void findClampedDownLoop(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        Map<Integer, int[]> loClamps = new HashMap<>(), hiClamps = new HashMap<>();
        for (int i = 0; i + 5 < insns.size(); i++) {
            Integer s = UnreachableHierarchy.intLoadSlot(insns.get(i));
            Integer k1 = UnreachableHierarchy.intConstOf(insns.get(i + 1));
            int op = insns.get(i + 2).op();
            Integer k2 = UnreachableHierarchy.intConstOf(insns.get(i + 3));
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i + 4));
            if (s == null || k1 == null || k2 == null || st == null || !s.equals(st) || !k1.equals(k2)
                    || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 4)
                    || insns.get(i + 2).branchTargets()[0] != insns.get(i + 5).pc()) continue;
            if (op == 162 && k1 > Integer.MIN_VALUE && noWritesAfter(insns, s, i + 5)) {
                loClamps.put(s, new int[] { k1, i, i + 5 });
            } else if (op == 164 && k1 < Integer.MAX_VALUE && noWritesAfter(insns, s, i + 5)) {
                hiClamps.put(s, new int[] { k1, i, i + 5 });
            }
        }
        if (loClamps.isEmpty() || hiClamps.isEmpty()) return;
        for (int i = 0; i + 10 < insns.size(); i++) {
            Integer hiSlot = UnreachableHierarchy.intLoadSlot(insns.get(i));
            if (hiSlot == null || !hiClamps.containsKey(hiSlot)
                    || insns.get(i + 1).op() != 4 || insns.get(i + 2).op() != 96) continue;
            Integer ySlot = UnreachableHierarchy.intStoreSlot(insns.get(i + 3));
            if (ySlot == null || i < hiClamps.get(hiSlot)[2]) continue;
            int hdr = i + 4, cmp = hdr;
            if (cmp + 1 < insns.size() && UnreachableHierarchy.intLoadSlot(insns.get(cmp)) != null
                    && insns.get(cmp + 1).op() == 154) cmp += 2;
            if (cmp + 4 >= insns.size()) continue;
            Integer yChk = UnreachableHierarchy.intLoadSlot(insns.get(cmp));
            Integer loSlot = UnreachableHierarchy.intLoadSlot(insns.get(cmp + 1));
            if (yChk == null || !yChk.equals(ySlot) || loSlot == null || !loClamps.containsKey(loSlot)
                    || i < loClamps.get(loSlot)[2] || insns.get(cmp + 2).op() != 4
                    || insns.get(cmp + 3).op() != 100 || insns.get(cmp + 4).op() != 161) continue;
            Integer exitIdx = pcToIdx.get(insns.get(cmp + 4).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= cmp + 6) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167 || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) {
                continue;
            }
            UnreachableClassFile.Insn dec = insns.get(backIdx - 1);
            if (dec.op() != 132 || dec.intVal() != ySlot || dec.aux() != -1) continue;
            int bodyStart = cmp + 5;
            if (UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, bodyStart, backIdx - 1)
                    || UnreachableBounds.hasJumpFromBefore(m, insns, pcToIdx,
                            loClamps.get(loSlot)[1], loClamps.get(loSlot)[2], backIdx)
                    || UnreachableBounds.hasJumpFromBefore(m, insns, pcToIdx,
                            hiClamps.get(hiSlot)[1], hiClamps.get(hiSlot)[2], backIdx)
                    || !validClampedDownWrites(insns, ySlot, loSlot, bodyStart, backIdx - 1)) continue;
            recordIntervalGuards(insns, targets, ySlot, loClamps.get(loSlot)[0] - 1,
                    hiClamps.get(hiSlot)[0] + 1, bodyStart, backIdx - 1, out);
        }
    }

    private static boolean validClampedDownWrites(List<UnreachableClassFile.Insn> insns,
            int ySlot, int loSlot, int start, int end) {
        for (int j = start; j < end; j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if (ins.op() == 132 && ins.intVal() == ySlot) return false;
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st == null || st != ySlot) continue;
            if (j < start + 5
                    || !Integer.valueOf(loSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 1)))) {
                return false;
            }
            boolean guarded = false;
            for (int k = j - 5; k >= start && k >= j - 35; k--) {
                if (Integer.valueOf(ySlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(k)))
                        && Integer.valueOf(loSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(k + 1)))
                        && insns.get(k + 2).op() == 4 && insns.get(k + 3).op() == 100
                        && insns.get(k + 4).op() == 159
                        && insns.get(k + 4).branchTargets()[0] > insns.get(j).pc()) {
                    guarded = true;
                    break;
                }
            }
            if (!guarded) return false;
        }
        return true;
    }

    private static void findBoundedUpLoop(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 18 < insns.size(); i++) {
            Integer base = UnreachableHierarchy.intLoadSlot(insns.get(i));
            Integer minVal = UnreachableHierarchy.intConstOf(insns.get(i + 1));
            if (base == null || minVal == null || minVal < 0 || insns.get(i + 2).op() != 161) continue;
            Integer g1Target = pcToIdx.get(insns.get(i + 2).branchTargets()[0]);
            if (g1Target == null || g1Target <= i + 9) continue;
            int[] expr1 = matchAdd3(insns, i + 3);
            if (expr1 == null || (expr1[0] != base && expr1[1] != base)) continue;
            Integer maxVal = UnreachableHierarchy.intConstOf(insns.get(i + 8));
            int brOp = insns.get(i + 9).op();
            if (maxVal == null || maxVal >= Integer.MAX_VALUE || (brOp != 164 && brOp != 161)) continue;
            int hiVal = brOp == 164 ? maxVal : maxVal - 1;
            if (hiVal < minVal) continue;
            Integer afterIdx = pcToIdx.get(insns.get(i + 9).branchTargets()[0]);
            if (afterIdx == null || afterIdx <= g1Target || afterIdx + 8 >= insns.size()) continue;
            int retOp = insns.get(afterIdx - 1).op();
            if (retOp < 172 || retOp > 177 || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 9)) continue;
            if (!noWritesAfter(insns, base, i + 3) || !noWritesAfter(insns, expr1[0], i + 3)
                    || !noWritesAfter(insns, expr1[1], i + 3)) continue;
            if (!base.equals(UnreachableHierarchy.intLoadSlot(insns.get(afterIdx)))) continue;
            Integer ySlot = UnreachableHierarchy.intStoreSlot(insns.get(afterIdx + 1));
            int hdr = afterIdx + 2;
            if (ySlot == null || !ySlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr)))) continue;
            int[] expr2 = matchAdd3(insns, hdr + 1);
            if (expr2 == null || !sameAdd3(expr1, expr2) || insns.get(hdr + 6).op() != 163) continue;
            Integer exitIdx = pcToIdx.get(insns.get(hdr + 6).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= hdr + 8) continue;
            int bodyStart = hdr + 7;
            if (bodyStart + 1 < exitIdx && UnreachableHierarchy.intLoadSlot(insns.get(bodyStart)) != null
                    && insns.get(bodyStart + 1).op() == 153
                    && insns.get(bodyStart + 1).branchTargets()[0] == insns.get(exitIdx).pc()) {
                bodyStart += 2;
            }
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167 || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) {
                continue;
            }
            UnreachableClassFile.Insn inc = insns.get(backIdx - 1);
            if (inc.op() != 132 || inc.intVal() != ySlot || inc.aux() != 1) continue;
            if (hasOtherWrites(insns, ySlot, hdr, backIdx - 1)
                    || UnreachableBounds.hasJumpFromBefore(m, insns, pcToIdx, i, afterIdx, backIdx)
                    || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, bodyStart, backIdx - 1)) continue;
            recordIntervalGuards(insns, targets, ySlot, minVal, hiVal, bodyStart, backIdx - 1, out);
        }
    }

    private static void findOffsetDownLoop(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, Map<Integer, UnreachableCfg.GuardReason> out) {
        Map<Integer, Integer> constInts = findSingleConstInts(insns, targets, UnreachableBounds.paramSlotCount(m));
        for (int i = 0; i + 9 < insns.size(); i++) {
            Integer base = UnreachableHierarchy.intLoadSlot(insns.get(i));
            Integer c1 = constOrLocal(insns.get(i + 1), constInts);
            if (base == null || c1 == null || c1 < 0 || c1 > 1000 || insns.get(i + 2).op() != 96) continue;
            Integer ySlot = UnreachableHierarchy.intStoreSlot(insns.get(i + 3));
            if (ySlot == null || ySlot.equals(base)) continue;
            int hdr = i + 4;
            Integer c2 = constOrLocal(insns.get(hdr + 2), constInts);
            if (!ySlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr)))
                    || !base.equals(UnreachableHierarchy.intLoadSlot(insns.get(hdr + 1)))
                    || c2 == null || c2 < 0 || c2 > 1000 || insns.get(hdr + 3).op() != 100
                    || insns.get(hdr + 4).op() != 161) continue;
            Integer exitIdx = pcToIdx.get(insns.get(hdr + 4).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= hdr + 6) continue;
            int backIdx = exitIdx - 1;
            if (insns.get(backIdx).op() != 167 || insns.get(backIdx).branchTargets()[0] != insns.get(hdr).pc()) {
                continue;
            }
            UnreachableClassFile.Insn dec = insns.get(backIdx - 1);
            if (dec.op() != 132 || dec.intVal() != ySlot || dec.aux() != -1) continue;
            if (hasOtherWrites(insns, ySlot, hdr, backIdx - 1) || hasOtherWrites(insns, base, hdr, backIdx)
                    || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, hdr + 5, backIdx - 1)) continue;
            for (int j = hdr + 5; j + 6 < backIdx; j++) {
                Integer ka = constOrLocal(insns.get(j + 2), constInts);
                Integer kb = constOrLocal(insns.get(j + 4), constInts);
                int brOp = insns.get(j + 6).op();
                if (!ySlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j)))
                        || !base.equals(UnreachableHierarchy.intLoadSlot(insns.get(j + 1)))
                        || ka == null || kb == null || insns.get(j + 3).op() != 96
                        || insns.get(j + 5).op() != 96 || (brOp != 159 && brOp != 160)
                        || UnreachableBounds.anyTarget(insns, targets, j + 1, j + 6)) continue;
                int off = ka + kb;
                if (off > c1 && off <= 1000) {
                    out.putIfAbsent(j + 6, new UnreachableCfg.GuardReason("int-range",
                            "slot" + ySlot + "in[base-" + c2 + ",base+" + c1 + "]:ne:+" + off, brOp == 160));
                }
            }
        }
    }

    private static void recordIntervalGuards(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int slot, int lo, int hi, int start, int end, Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int j = start; j < end; j++) {
            int op = insns.get(j).op();
            if (op < 153 || op > 164) continue;
            Integer c = UnreachableBounds.matchSlotCmpConst(insns, j, slot, targets);
            if (c == null) continue;
            Boolean always = evalIntervalCmp(op, lo, hi, c);
            if (always != null) {
                out.putIfAbsent(j, new UnreachableCfg.GuardReason(
                        "int-range", "slot" + slot + "in[" + lo + "," + hi + "]", always));
            }
        }
    }

    private static Boolean evalIntervalCmp(int op, int lo, int hi, int c) {
        return switch (op) {
            case 153, 159 -> (lo == hi && lo == c) ? Boolean.TRUE : (c < lo || c > hi) ? Boolean.FALSE : null;
            case 154, 160 -> (c < lo || c > hi) ? Boolean.TRUE : (lo == hi && lo == c) ? Boolean.FALSE : null;
            case 155, 161 -> hi < c ? Boolean.TRUE : lo >= c ? Boolean.FALSE : null;
            case 156, 162 -> lo >= c ? Boolean.TRUE : hi < c ? Boolean.FALSE : null;
            case 157, 163 -> lo > c ? Boolean.TRUE : hi <= c ? Boolean.FALSE : null;
            case 158, 164 -> hi <= c ? Boolean.TRUE : lo > c ? Boolean.FALSE : null;
            default -> null;
        };
    }

    static int[] matchAdd3(List<UnreachableClassFile.Insn> insns, int start) {
        if (start + 4 >= insns.size() || insns.get(start + 2).op() != 96
                || insns.get(start + 4).op() != 96) return null;
        int slots = 0, consts = 0, s0 = -1, s1 = -1, c = 0;
        for (int idx : new int[] { start, start + 1, start + 3 }) {
            Integer sl = UnreachableHierarchy.intLoadSlot(insns.get(idx));
            Integer cv = UnreachableHierarchy.intConstOf(insns.get(idx));
            if (sl != null) { if (slots == 0) s0 = sl; else s1 = sl; slots++; }
            else if (cv != null) { c = cv; consts++; }
            else return null;
        }
        return (slots == 2 && consts == 1) ? new int[] { Math.min(s0, s1), Math.max(s0, s1), c } : null;
    }

    private static boolean sameAdd3(int[] a, int[] b) {
        return a[0] == b[0] && a[1] == b[1] && a[2] == b[2];
    }

    private static Map<Integer, Integer> findSingleConstInts(List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, int paramSlots) {
        Map<Integer, Integer> vals = new HashMap<>();
        Set<Integer> bad = new HashSet<>();
        for (int i = 0; i < insns.size(); i++) {
            if (insns.get(i).op() == 132) { bad.add(insns.get(i).intVal()); continue; }
            Integer st = UnreachableHierarchy.intStoreSlot(insns.get(i));
            if (st == null) continue;
            if (st < paramSlots || i == 0 || targets.contains(insns.get(i).pc())) { bad.add(st); continue; }
            Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
            if (cv == null || (vals.containsKey(st) && !vals.get(st).equals(cv))) bad.add(st);
            else vals.put(st, cv);
        }
        vals.keySet().removeAll(bad);
        return vals;
    }

    private static Integer constOrLocal(UnreachableClassFile.Insn ins, Map<Integer, Integer> constInts) {
        Integer cv = UnreachableHierarchy.intConstOf(ins);
        return cv != null ? cv : constInts.get(UnreachableHierarchy.intLoadSlot(ins));
    }

    private static boolean noWritesAfter(List<UnreachableClassFile.Insn> insns, int slot, int from) {
        return !hasOtherWrites(insns, slot, from, insns.size());
    }

    private static boolean hasOtherWrites(List<UnreachableClassFile.Insn> insns, int slot, int from, int to) {
        for (int i = from; i < to; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 132 && ins.intVal() == slot) return true;
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null && st == slot) return true;
        }
        return false;
    }
}
