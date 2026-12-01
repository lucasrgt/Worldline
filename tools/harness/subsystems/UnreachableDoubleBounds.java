import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound exact IEEE-754 algebraic double-bound proofs ({@code C - E*E <= C}, non-negative affine
 * lower bounds) and constant double call-site argument proofs across live official JAR callers.
 */
final class UnreachableDoubleBounds {
    private UnreachableDoubleBounds() { }

    static void findLocalBounds(UnreachableClassFile.Mth m, List<UnreachableClassFile.Insn> insns,
            Set<Integer> targets, Map<Integer, Integer> pcToIdx,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        // 1. Exact IEEE-754 square upper bound: v = C - (E * E) <= C (or NaN) => v > C impossible
        for (int i = 0; i + 9 < insns.size(); i++) {
            Double c = UnreachableHierarchy.doubleConstOf(insns.get(i));
            if (c == null || !Double.isFinite(c) || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 9)) {
                continue;
            }
            if (samePureDouble3(insns, i + 1, i + 4) && insns.get(i + 7).op() == 107
                    && insns.get(i + 8).op() == 103) {
                Integer slot = UnreachableHierarchy.doubleStoreSlot(insns.get(i + 9));
                if (slot != null) scanDoubleUpperUse(m, insns, targets, pcToIdx, i + 10, slot, c, out);
            }
        }
        // 2. Exact IEEE-754 nonneg-affine lower bound:
        //    if (v < 0.0) v = -v * k; v = v * a - b; if (v < 0.0) { v = v / pow2; if (v < lo) ... }
        for (int i = 0; i + 25 < insns.size(); i++) {
            Integer s = UnreachableHierarchy.doubleLoadSlot(insns.get(i));
            if (s == null || insns.get(i + 1).op() != 14 || insns.get(i + 2).op() != 152
                    || insns.get(i + 3).op() != 156 || UnreachableBounds.anyTarget(insns, targets, i + 1, i + 8)) {
                continue;
            }
            Integer merge = pcToIdx.get(insns.get(i + 3).branchTargets()[0]);
            if (merge == null || merge != i + 9) continue;
            Double k = UnreachableHierarchy.doubleConstOf(insns.get(i + 6));
            if (!s.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(i + 4)))
                    || insns.get(i + 5).op() != 119 || k == null || !Double.isFinite(k) || k < 0.0
                    || insns.get(i + 7).op() != 107
                    || !s.equals(UnreachableHierarchy.doubleStoreSlot(insns.get(i + 8)))) continue;
            int p = merge;
            if (p + 17 >= insns.size() || UnreachableBounds.anyTarget(insns, targets, p + 1, p + 17)) continue;
            Double a = UnreachableHierarchy.doubleConstOf(insns.get(p + 1));
            Double b = UnreachableHierarchy.doubleConstOf(insns.get(p + 3));
            if (!s.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(p))) || a == null
                    || !Double.isFinite(a) || a <= 0.0 || insns.get(p + 2).op() != 107
                    || b == null || !Double.isFinite(b) || insns.get(p + 4).op() != 103
                    || !s.equals(UnreachableHierarchy.doubleStoreSlot(insns.get(p + 5)))) continue;
            double lo = -b;
            p += 6;
            if (!s.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(p)))
                    || insns.get(p + 1).op() != 14 || insns.get(p + 2).op() != 152
                    || insns.get(p + 3).op() != 156) continue;
            p += 4;
            Double div = UnreachableHierarchy.doubleConstOf(insns.get(p + 1));
            if (!s.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(p)))
                    || div == null || !isExactPow2(div) || insns.get(p + 2).op() != 111
                    || !s.equals(UnreachableHierarchy.doubleStoreSlot(insns.get(p + 3)))) continue;
            lo = lo / div;
            p += 4;
            Double bound = UnreachableHierarchy.doubleConstOf(insns.get(p + 1));
            if (s.equals(UnreachableHierarchy.doubleLoadSlot(insns.get(p)))
                    && bound != null && insns.get(p + 2).op() == 152 && insns.get(p + 3).op() == 156
                    && lo >= bound) {
                out.putIfAbsent(p + 3, new UnreachableCfg.GuardReason(
                        "double-bound", "nonneg-affine>=" + lo, true));
            }
        }
    }

    static Map<String, Map<Integer, UnreachableCfg.GuardReason>> findConstDoubleArgGuards(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> result = new HashMap<>();
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            if (m == null || "<init>".equals(m.name()) || "<clinit>".equals(m.name())
                    || (m.access() & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE)) != 0
                    || !m.desc().startsWith("(D") || UnreachableBounds.hasWide(m.insns())) continue;
            if (UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) continue;
            int firstSlot = (m.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
            if (writesDoubleSlot(m.insns(), firstSlot)) continue;
            Double argVal = uniqueLiveDoubleArg0(owner, m, classes, reachable, cfgs);
            if (argVal == null) continue;
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 3; i < insns.size(); i++) {
                int jOp = insns.get(i).op(), cmpOp = insns.get(i - 1).op();
                if (jOp < 153 || jOp > 158 || (cmpOp != 151 && cmpOp != 152)) continue;
                if (UnreachableBounds.anyTarget(insns, targets, i - 2, i)) continue;
                Integer ls = UnreachableHierarchy.doubleLoadSlot(insns.get(i - 3));
                Double rhs = UnreachableHierarchy.doubleConstOf(insns.get(i - 2));
                if (ls == null || ls != firstSlot || rhs == null) continue;
                int cmp = Double.isNaN(argVal) || Double.isNaN(rhs)
                        ? (cmpOp == 151 ? -1 : 1) : Double.compare(argVal, rhs);
                boolean taken = evalUnary(jOp, cmp);
                result.computeIfAbsent(mkey, x -> new LinkedHashMap<>())
                        .put(i, new UnreachableCfg.GuardReason("call-arg",
                                mkey + ":arg0=" + argVal, taken));
            }
        }
        return result;
    }

    private static Double uniqueLiveDoubleArg0(String targetOwner, UnreachableClassFile.Mth target,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int argCount = UnreachableHierarchy.countArgs(target.desc());
        boolean isStatic = (target.access() & UnreachableClassFile.ACC_STATIC) != 0;
        Double seen = null;
        int sites = 0;
        for (String callerKey : reachable) {
            int hash = callerKey.indexOf('#');
            UnreachableClassFile.Cls cc = classes.get(callerKey.substring(0, hash));
            if (cc == null) continue;
            UnreachableClassFile.Mth cm = cc.bySig().get(callerKey.substring(hash + 1));
            UnreachableCfg.CfgResult cfg = cfgs.get(callerKey);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (!couldInvoke(ins, targetOwner, target.name(), target.desc(), isStatic, classes)) continue;
                sites++;
                if (i < argCount || UnreachableBounds.anyTarget(insns, targets, i - argCount + 1, i)) return null;
                int arg0Idx = i - argCount;
                for (int k = arg0Idx + 1; k < i; k++) {
                    if (UnreachableHierarchy.doubleConstOf(insns.get(k)) == null
                            && UnreachableHierarchy.intConstOf(insns.get(k)) == null) return null;
                }
                Double v = UnreachableHierarchy.doubleConstOf(insns.get(arg0Idx));
                if (v == null) return null;
                if (seen == null) seen = v;
                else if (Double.compare(seen, v) != 0) return null;
            }
        }
        return sites > 0 ? seen : null;
    }

    private static boolean couldInvoke(UnreachableClassFile.Insn ins, String targetOwner,
            String name, String desc, boolean isStatic, Map<String, UnreachableClassFile.Cls> classes) {
        int op = ins.op();
        if (!name.equals(ins.name()) || !desc.equals(ins.desc())) return false;
        if (isStatic) return op == 184 && targetOwner.equals(ins.owner());
        if (op == 183) return targetOwner.equals(ins.owner());
        if (op == 182 || op == 185) {
            return UnreachableHierarchy.isSubtype(targetOwner, ins.owner(), classes)
                    || UnreachableHierarchy.isSubtype(ins.owner(), targetOwner, classes);
        }
        return false;
    }

    private static void scanDoubleUpperUse(UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, Set<Integer> targets,
            Map<Integer, Integer> pcToIdx, int start, int slot, double cap,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        int limit = Math.min(insns.size() - 3, start + 30);
        int allowedTargetPc = -1;
        for (int j = start; j < limit; j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ex.handlerPc() == ins.pc()) return;
            }
            if (targets.contains(ins.pc()) && ins.pc() != allowedTargetPc) return;
            if (ins.pc() == allowedTargetPc) allowedTargetPc = -1;
            int op = ins.op();
            if ((op >= 172 && op <= 177) || op == 191 || op == 167 || op == 200 || op == 170 || op == 171) {
                return;
            }
            Integer ds = UnreachableHierarchy.doubleStoreSlot(ins);
            if (ds != null && ds == slot) {
                Double lv = j > start ? UnreachableHierarchy.doubleConstOf(insns.get(j - 1)) : null;
                if (lv == null || lv > cap) return;
                continue;
            }
            if ((op >= 153 && op <= 166) || op == 198 || op == 199) {
                // Allow a benign short forward skip (e.g., if (other < 0) other = 0) within this block
                Integer tgtIdx = pcToIdx.get(ins.branchTargets()[0]);
                if (tgtIdx != null && tgtIdx > j && tgtIdx <= j + 4 && allowedTargetPc == -1) {
                    if (j >= 3 && Integer.valueOf(slot).equals(UnreachableHierarchy.doubleLoadSlot(insns.get(j - 3)))
                            && insns.get(j - 1).op() == 151 && op == 158) {
                        Double cmp = UnreachableHierarchy.doubleConstOf(insns.get(j - 2));
                        if (cmp != null && cmp >= cap && !UnreachableBounds.anyTarget(insns, targets, j - 2, j)) {
                            out.putIfAbsent(j, new UnreachableCfg.GuardReason(
                                    "double-bound", "square-upper<=" + cap, true));
                            return;
                        }
                    }
                    allowedTargetPc = ins.branchTargets()[0];
                    continue;
                }
                return;
            }
        }
    }

    private static boolean writesDoubleSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            Integer ds = UnreachableHierarchy.doubleStoreSlot(ins);
            if (ds != null && ds == slot) return true;
        }
        return false;
    }

    private static boolean samePureDouble3(List<UnreachableClassFile.Insn> insns, int a, int b) {
        for (int k = 0; k < 3; k++) {
            UnreachableClassFile.Insn x = insns.get(a + k), y = insns.get(b + k);
            if (x.op() != y.op() || x.intVal() != y.intVal() || x.dblLdc() != y.dblLdc()
                    || Double.compare(x.dblVal(), y.dblVal()) != 0) return false;
            int op = x.op();
            if (op != 14 && op != 15 && op != 20 && op != 24 && (op < 38 || op > 41)
                    && op != 99 && op != 103 && op != 107 && op != 119) return false;
        }
        return true;
    }

    private static boolean isExactPow2(double d) {
        return d > 0.0 && Double.isFinite(d)
                && (Double.doubleToRawLongBits(d) & 0x000FFFFFFFFFFFFFL) == 0L;
    }

    private static boolean evalUnary(int op, int v) {
        return switch (op) {
            case 153 -> v == 0; case 154 -> v != 0; case 155 -> v < 0;
            case 156 -> v >= 0; case 157 -> v > 0; case 158 -> v <= 0;
            default -> false;
        };
    }
}
