import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound structural bytecode proofs: loop-counter early-return upper bounds, dominated redundant
 * opposite comparisons, and IEEE-754 self-subtraction bounds.
 */
final class UnreachableSimProofs {
    private UnreachableSimProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, List<String>> dispatch = new java.util.HashMap<>();
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || UnreachableBounds.hasWide(m.insns())) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
            Map<Integer, UnreachableCfg.GuardReason> found = new LinkedHashMap<>();
            findLoopEarlyExit(m, insns, targets, pcToIdx, cfg, found);
            findDominatedOppositeCmp(insns, targets, pcToIdx, cfg, found);
            findSelfSubZero(insns, targets, cfg, found);
            findPosDecrementNonNeg(insns, targets, cfg, classes, instantiated, cfgs, dispatch, found);
            if (!found.isEmpty()) out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putAll(found);
        }
    }

    private static void findLoopEarlyExit(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        for (int i = 0; i + 5 < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 3) continue;
            Integer slot = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
            if (slot == null || !slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 2)))) continue;
            Integer lim = UnreachableHierarchy.intConstOf(insns.get(i + 3));
            if (lim == null || lim < 2 || insns.get(i + 4).op() != 162) continue;
            Integer exitIdx = pcToIdx.get(insns.get(i + 4).branchTargets()[0]);
            if (exitIdx == null || exitIdx <= i + 6) continue;
            int incIdx = findSingleLoopInc(insns, slot, i + 2, exitIdx);
            if (incIdx < 0 || UnreachableBounds.hasExternalEntry(m, insns, pcToIdx, i + 2, exitIdx - 1)) continue;
            if (!canReachIncAtMax(insns, targets, pcToIdx, cfg, i + 5, exitIdx, incIdx, slot, lim - 1)) {
                out.putIfAbsent(i + 4, new UnreachableCfg.GuardReason("int-range", "loop-early-exit<" + lim, false));
            }
        }
    }

    private static int findSingleLoopInc(List<UnreachableClassFile.Insn> insns, int slot, int lo, int hi) {
        int inc = -1;
        for (int i = lo; i < hi; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (UnreachableLocalNullProofs.overwritesSlotNonInt(ins, slot)) return -1;
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null && st == slot) return -1;
            if (ins.op() == 132 && ins.intVal() == slot) {
                if (ins.aux() != 1 || i < lo + 3 || inc >= 0) return -1;
                inc = i;
            }
        }
        return inc;
    }

    private static boolean canReachIncAtMax(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg, int start, int exitIdx,
            int incIdx, int slot, int maxVal) {
        BitSet vis = new BitSet(insns.size());
        Deque<Integer> q = new ArrayDeque<>();
        vis.set(start); q.add(start);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (i == incIdx) return true;
            if (i < start || i >= exitIdx || !cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200) { addLoopVis(pcToIdx.get(ins.branchTargets()[0]), vis, q); continue; }
            if (op == 170 || op == 171) {
                for (int t : ins.branchTargets()) addLoopVis(pcToIdx.get(t), vis, q);
                continue;
            }
            if (op >= 153 && op <= 164) {
                Integer rhs = UnreachableBounds.matchSlotCmpConst(insns, i, slot, targets);
                if (rhs != null) {
                    if (UnreachableFieldRangeProofs.evalCmp(op, maxVal, rhs)) {
                        addLoopVis(pcToIdx.get(ins.branchTargets()[0]), vis, q);
                    } else addLoopVis(i + 1, vis, q);
                    continue;
                }
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                addLoopVis(pcToIdx.get(ins.branchTargets()[0]), vis, q);
                addLoopVis(i + 1, vis, q);
                continue;
            }
            addLoopVis(i + 1, vis, q);
        }
        return false;
    }

    private static void findDominatedOppositeCmp(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        int[] predCount = new int[n];
        for (int i = 0; i < n; i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            if (op == 167 || op == 200 || (op >= 153 && op <= 166) || op == 198 || op == 199) {
                Integer ti = pcToIdx.get(ins.branchTargets()[0]);
                if (ti != null) predCount[ti]++;
            } else if (op == 170 || op == 171) {
                for (int t : ins.branchTargets()) { Integer ti = pcToIdx.get(t); if (ti != null) predCount[ti]++; }
            }
            if (i + 1 < n && op != 167 && op != 200 && op != 170 && op != 171
                    && !((op >= 172 && op <= 177) || op == 191 || op == 169)) predCount[i + 1]++;
        }
        for (int i = 1; i < n; i++) {
            int op = insns.get(i).op();
            if (!cfg.live().get(i) || op < 153 || op > 158) continue;
            Integer slot = UnreachableHierarchy.intLoadSlot(insns.get(i - 1));
            if (slot == null || targets.contains(insns.get(i).pc())) continue;
            Integer ti = pcToIdx.get(insns.get(i).branchTargets()[0]);
            if (ti == null || predCount[ti] != 1 || ti + 1 >= n || !cfg.live().get(ti + 1)) continue;
            int op2 = insns.get(ti + 1).op();
            if (op2 < 153 || op2 > 158 || targets.contains(insns.get(ti + 1).pc())
                    || !slot.equals(UnreachableHierarchy.intLoadSlot(insns.get(ti)))) continue;
            Boolean fixed = impliedUnaryZero(op, op2);
            if (fixed != null) {
                out.putIfAbsent(ti + 1, new UnreachableCfg.GuardReason("int-range", "dominated-cmp", fixed));
            }
        }
    }

    private static Boolean impliedUnaryZero(int takenOp, int nextOp) {
        boolean t = false, f = false;
        for (int v : new int[] { -1, 0, 1 }) {
            if (!UnreachableFieldRangeProofs.evalCmp(takenOp, v, 0)) continue;
            if (UnreachableFieldRangeProofs.evalCmp(nextOp, v, 0)) t = true; else f = true;
        }
        return t != f ? t : null;
    }

    private static void findSelfSubZero(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        for (int i = 2; i + 10 < n; i++) {
            if (!cfg.live().get(i)) continue;
            Integer vs = floatLoadSlot(insns.get(i));
            if (vs == null || insns.get(i - 2).op() != 42 || insns.get(i - 1).op() != 42
                    || insns.get(i + 1).op() != 90 || insns.get(i + 2).op() != 181 || insns.get(i + 3).op() != 181) {
                continue;
            }
            UnreachableClassFile.Insn pf2 = insns.get(i + 3);
            if (!"F".equals(pf2.desc()) || UnreachableBounds.anyTarget(insns, targets, i - 1, i + 3)) continue;
            int k = findSelfSubRead(insns, targets, i + 4, pf2, vs);
            if (k < 0) continue;
            Integer ds = UnreachableHierarchy.doubleStoreSlot(insns.get(k + 5));
            if (ds == null || writesDoubleAfter(insns, ds, k + 6)) continue;
            for (int j = k + 6; j + 3 < n; j++) {
                if (!ds.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(j)))) continue;
                Double c = UnreachableHierarchy.doubleConstOf(insns.get(j + 1));
                int cmp = insns.get(j + 2).op(), br = insns.get(j + 3).op();
                if (c == null || !Double.isFinite(c)
                        || UnreachableBounds.anyTarget(insns, targets, j + 1, j + 3)) continue;
                if (c < 0.0D && cmp == 152 && (br == 155 || br == 156)) {
                    out.putIfAbsent(j + 3,
                            new UnreachableCfg.GuardReason("double-bound", "self-sub-zero", br == 156));
                } else if (c > 0.0D && cmp == 151 && (br == 155 || br == 156)) {
                    out.putIfAbsent(j + 3,
                            new UnreachableCfg.GuardReason("double-bound", "self-sub-zero", br == 155));
                }
            }
        }
    }

    private static int findSelfSubRead(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            int from, UnreachableClassFile.Insn pf2, int vs) {
        int lim = Math.min(insns.size() - 6, from + 18);
        for (int k = from; k <= lim; k++) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if (targets.contains(ins.pc())) return -1;
            if (ins.op() == 42 && insns.get(k + 1).op() == 180
                    && pf2.owner().equals(insns.get(k + 1).owner()) && pf2.name().equals(insns.get(k + 1).name())
                    && Integer.valueOf(vs).equals(floatLoadSlot(insns.get(k + 2)))
                    && insns.get(k + 3).op() == 102 && insns.get(k + 4).op() == 141
                    && !UnreachableBounds.anyTarget(insns, targets, k + 1, k + 5)) return k;
            int op = ins.op();
            if (op == 181 && pf2.owner().equals(ins.owner()) && pf2.name().equals(ins.name())) return -1;
            if ((op >= 153 && op <= 177) || (op >= 182 && op <= 185) || op == 191 || op == 198 || op == 199
                    || op == 200 || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, vs)) return -1;
        }
        return -1;
    }

    private static boolean writesDoubleAfter(List<UnreachableClassFile.Insn> insns, int ds, int from) {
        for (int i = from; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (Integer.valueOf(ds).equals(UnreachableHierarchy.doubleStoreSlot(ins))
                    || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, ds)
                    || UnreachableLocalNullProofs.overwritesSlotNonInt(ins, ds + 1)
                    || Integer.valueOf(ds).equals(UnreachableHierarchy.intStoreSlot(ins))
                    || Integer.valueOf(ds + 1).equals(UnreachableHierarchy.intStoreSlot(ins))) return true;
        }
        return false;
    }

    private static Integer floatLoadSlot(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 23) return ins.intVal();
        return (op >= 34 && op <= 37) ? op - 34 : null;
    }

    private static void findPosDecrementNonNeg(List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            UnreachableCfg.CfgResult cfg, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch, Map<Integer, UnreachableCfg.GuardReason> out) {
        int n = insns.size();
        for (int i = 2; i + 10 < n; i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn br = insns.get(i), gf = insns.get(i - 1);
            if (br.op() != 158 || gf.op() != 180 || !"I".equals(gf.desc())
                    || insns.get(i - 2).op() != 42 || targets.contains(br.pc())
                    || targets.contains(gf.pc())) continue;
            String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), "I", classes);
            if (fk == null) continue;
            int lim = Math.min(n - 9, i + 16);
            for (int k = i + 1; k <= lim; k++) {
                if (targets.contains(insns.get(k).pc())) break;
                if (isThisDec1(insns, targets, k, fk, classes)
                        && k + 8 < n && insns.get(k + 6).op() == 42 && insns.get(k + 7).op() == 180
                        && fk.equals(UnreachableHierarchy.resolveField(insns.get(k + 7).owner(),
                                insns.get(k + 7).name(), insns.get(k + 7).desc(), classes))
                        && (insns.get(k + 8).op() == 156 || insns.get(k + 8).op() == 155)
                        && !UnreachableBounds.anyTarget(insns, targets, k + 1, k + 8)) {
                    out.putIfAbsent(k + 8, new UnreachableCfg.GuardReason(
                            "int-range", "pos-dec>=0", insns.get(k + 8).op() == 156));
                    break;
                }
                int op = insns.get(k).op();
                if (op == 181 && fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(k).owner(), insns.get(k).name(), insns.get(k).desc(), classes))) break;
                if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) break;
                if (op >= 182 && op <= 185) {
                    List<String> ts = UnreachableNonNullProofs.resolveTargets(
                            insns.get(k), op, classes, instantiated, dispatch);
                    if (ts.isEmpty() || UnreachableFreshCallProofs.writesFieldTrans(
                            ts, fk, classes, instantiated, cfgs, dispatch)) break;
                }
            }
        }
    }

    private static boolean isThisDec1(List<UnreachableClassFile.Insn> insns, Set<Integer> targets, int k,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        return k + 5 < insns.size() && insns.get(k).op() == 42 && insns.get(k + 1).op() == 89
                && insns.get(k + 2).op() == 180 && insns.get(k + 3).op() == 4
                && insns.get(k + 4).op() == 100 && insns.get(k + 5).op() == 181
                && !UnreachableBounds.anyTarget(insns, targets, k + 1, k + 5)
                && fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(k + 2).owner(), insns.get(k + 2).name(), insns.get(k + 2).desc(), classes))
                && fk.equals(UnreachableHierarchy.resolveField(
                        insns.get(k + 5).owner(), insns.get(k + 5).name(), insns.get(k + 5).desc(), classes));
    }

    private static void addLoopVis(Integer idx, BitSet vis, Deque<Integer> q) {
        if (idx != null && !vis.get(idx)) { vis.set(idx); q.add(idx); }
    }
}
