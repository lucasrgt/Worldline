import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fail-closed two-state ({@code NN} vs {@code MAY}) bytecode stepper for
 * {@link UnreachableNonNullProofs}. Tracks local-slot provenance across stack operations so
 * null-checks and JVM null-dereferencing instructions soundly refine local slots on normal paths.
 */
final class UnreachableNonNullStepper {
    static final int NN = 0, MAY = 1;

    private UnreachableNonNullStepper() { }

    static boolean stepMethod(String mkey, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache,
            UnreachableCfg.CfgResult cfg, Set<String> mayFields, Set<String> mayParams,
            Set<String> mayReturns, Set<String> nextFields, Set<String> nextParams,
            Set<String> nextReturns, boolean[] hit, boolean[] sawMay) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (cfg == null || n == 0 || UnreachableBounds.hasWide(insns)) {
            UnreachableNonNullOps.poisonAll(mkey, m, classes, instantiated, dispatchCache,
                    nextFields, nextParams, nextReturns);
            return false;
        }
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        int[] initLoc = new int[UnreachableEscapeStepper.computeMaxLocals(m)];
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) == 0 ? 1 : 0;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (slot < initLoc.length && (pd.startsWith("L") || pd.startsWith("["))
                    && mayParams.contains(mkey + "#" + p)) initLoc[slot] = MAY;
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        int[][] inLoc = new int[n][], inVal = new int[n][], inSrc = new int[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc;
        inVal[0] = new int[0];
        inSrc[0] = new int[0];
        q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int[] preLoc = inLoc[i], loc = preLoc.clone();
            List<Integer> vals = new ArrayList<>(inVal[i].length + 4);
            List<Integer> srcs = new ArrayList<>(inSrc[i].length + 4);
            for (int k = 0; k < inVal[i].length; k++) { vals.add(inVal[i][k]); srcs.add(inSrc[i][k]); }
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && cfg.live().get(hi)
                            && !merge(hi, preLoc, new int[] { NN }, new int[] { -1 },
                                    inLoc, inVal, inSrc, q)) {
                        UnreachableNonNullOps.poisonAll(mkey, m, classes, instantiated,
                                dispatchCache, nextFields, nextParams, nextReturns);
                        return false;
                    }
                }
            }
            int[] brSrc = { -1 };
            int mode = stepInsn(mkey, m, insns, ins, i, loc, vals, srcs, brSrc, classes, instantiated,
                    dispatchCache, mayFields, mayReturns, nextFields, nextParams, nextReturns,
                    hit, sawMay);
            if (mode < 0) {
                UnreachableNonNullOps.poisonAll(mkey, m, classes, instantiated, dispatchCache,
                        nextFields, nextParams, nextReturns);
                return false;
            }
            if (mode == 1) continue;
            int[] outV = toArr(vals), outS = toArr(srcs);
            int op = ins.op();
            if (ins.branchTargets() != null) {
                int[] tLoc = (op == 199 && brSrc[0] >= 0) ? refine(loc, brSrc[0]) : loc;
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti == null || (cfg.live().get(ti)
                            && !merge(ti, tLoc, outV, outS, inLoc, inVal, inSrc, q))) {
                        UnreachableNonNullOps.poisonAll(mkey, m, classes, instantiated,
                                dispatchCache, nextFields, nextParams, nextReturns);
                        return false;
                    }
                }
            }
            if (mode == 0 && i + 1 < n && cfg.live().get(i + 1)) {
                int[] fLoc = (op == 198 && brSrc[0] >= 0) ? refine(loc, brSrc[0]) : loc;
                if (!merge(i + 1, fLoc, outV, outS, inLoc, inVal, inSrc, q)) {
                    UnreachableNonNullOps.poisonAll(mkey, m, classes, instantiated, dispatchCache,
                            nextFields, nextParams, nextReturns);
                    return false;
                }
            }
        }
        return true;
    }

    private static int stepInsn(String mkey, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, UnreachableClassFile.Insn ins, int idx, int[] loc,
            List<Integer> vals, List<Integer> srcs, int[] brSrc,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Set<String> mayFields, Set<String> mayReturns,
            Set<String> nextFields, Set<String> nextParams, Set<String> nextReturns,
            boolean[] hit, boolean[] sawMay) {
        int op = ins.op();
        if (op == 0 || op == 132 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) {
            return 0;
        }
        if (op == 133 || op == 135 || op == 140 || op == 141) {
            UnreachableNonNullOps.push(vals, srcs, NN, -1); return 0;
        }
        if (op == 136 || op == 137 || op == 142 || op == 144) {
            return UnreachableNonNullOps.pop(vals, srcs, 1) ? 0 : -1;
        }
        if (op == 167 || op == 200 || op == 170 || op == 171) {
            return (op >= 170 && !UnreachableNonNullOps.pop(vals, srcs, 1)) ? -1 : 2;
        }
        if (op == 177) return 1;
        if (op == 176) {
            if (vals.isEmpty()) return -1;
            if (UnreachableNonNullOps.popV(vals, srcs) == MAY) nextReturns.add(mkey);
            return 1;
        }
        if ((op >= 172 && op <= 175) || op == 191) {
            return UnreachableNonNullOps.pop(vals, srcs, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        }
        if (op == 1) { UnreachableNonNullOps.push(vals, srcs, MAY, -1); return 0; }
        if (op >= 2 && op <= 20) {
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) {
                UnreachableNonNullOps.push(vals, srcs, NN, -1);
            }
            return 0;
        }
        if (op >= 21 && op <= 45) return UnreachableNonNullOps.stepLoad(ins, op, loc, vals, srcs);
        if (op >= 54 && op <= 78) return UnreachableNonNullOps.stepStore(ins, op, loc, vals, srcs);
        if (op >= 46 && op <= 53) {
            if (vals.size() < 2) return -1;
            UnreachableNonNullOps.popV(vals, srcs);
            int aSrc = UnreachableNonNullOps.popS(vals, srcs);
            if (aSrc >= 0) loc[aSrc] = NN;
            UnreachableNonNullOps.push(vals, srcs, op == 50 ? MAY : NN, -1);
            if (op == 47 || op == 49) UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op >= 79 && op <= 86) {
            int valSlots = (op == 80 || op == 82) ? 2 : 1;
            if (!UnreachableNonNullOps.pop(vals, srcs, valSlots + 1) || vals.isEmpty()) return -1;
            int aSrc = UnreachableNonNullOps.popS(vals, srcs);
            if (aSrc >= 0) loc[aSrc] = NN;
            return 0;
        }
        if (op == 87 || op == 88) return UnreachableNonNullOps.pop(vals, srcs, op == 88 ? 2 : 1) ? 0 : -1;
        if (op >= 89 && op <= 95) {
            return UnreachableNonNullOps.stepStack(op, vals, srcs);
        }
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            boolean d2 = (op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131;
            return UnreachableNonNullOps.pop(vals, srcs, d2 ? 2 : 1) ? 0 : -1;
        }
        if (op == 148 || op == 151 || op == 152) {
            if (!UnreachableNonNullOps.pop(vals, srcs, 4)) return -1;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op == 149 || op == 150) {
            if (!UnreachableNonNullOps.pop(vals, srcs, 2)) return -1;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op == 198 || op == 199) {
            if (vals.isEmpty()) return -1;
            brSrc[0] = srcs.get(srcs.size() - 1);
            int v = UnreachableNonNullOps.popV(vals, srcs);
            if (hit != null) { hit[idx] = true; if (v == MAY) sawMay[idx] = true; }
            return 0;
        }
        if (op >= 153 && op <= 158) return UnreachableNonNullOps.pop(vals, srcs, 1) ? 0 : -1;
        if (op >= 159 && op <= 166) return UnreachableNonNullOps.pop(vals, srcs, 2) ? 0 : -1;
        if (op == 178 || op == 180) {
            if (op == 180) {
                if (vals.isEmpty()) return -1;
                int rSrc = UnreachableNonNullOps.popS(vals, srcs);
                if (rSrc >= 0) loc[rSrc] = NN;
            }
            if ("J".equals(ins.desc()) || "D".equals(ins.desc())) {
                UnreachableNonNullOps.push(vals, srcs, NN, -1);
                UnreachableNonNullOps.push(vals, srcs, NN, -1);
                return 0;
            }
            if (!ins.desc().startsWith("L") && !ins.desc().startsWith("[")) {
                UnreachableNonNullOps.push(vals, srcs, NN, -1);
                return 0;
            }
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            UnreachableNonNullOps.push(vals, srcs, fk == null || mayFields.contains(fk) ? MAY : NN, -1);
            return 0;
        }
        if (op == 179 || op == 181) {
            boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
            int vSrc = (!w && !vals.isEmpty()) ? srcs.get(srcs.size() - 1) : -1;
            int v = w ? (UnreachableNonNullOps.pop(vals, srcs, 2) ? NN : -1)
                    : (vals.isEmpty() ? -1 : UnreachableNonNullOps.popV(vals, srcs));
            if (v < 0) return -1;
            int rSrc = -1;
            if (op == 181) {
                if (vals.isEmpty()) return -1;
                rSrc = UnreachableNonNullOps.popS(vals, srcs);
                if (rSrc >= 0) loc[rSrc] = NN;
            }
            if (v == MAY && (ins.desc().startsWith("L") || ins.desc().startsWith("["))
                    && !(op == 181 && UnreachableNonNullGuards.isThrowGuardedCtorPut(
                            mkey, m, insns, idx, rSrc, vSrc, classes))) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) nextFields.add(fk);
            }
            return 0;
        }
        if (op >= 182 && op <= 185) {
            return UnreachableNonNullOps.stepInvoke(ins, op, loc, vals, srcs, classes, instantiated,
                    dispatchCache, mayReturns, nextParams);
        }
        if (op == 187) { UnreachableNonNullOps.push(vals, srcs, NN, -1); return 0; }
        if (op == 188 || op == 189) {
            if (!UnreachableNonNullOps.pop(vals, srcs, 1)) return -1;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op == 190) {
            if (vals.isEmpty()) return -1;
            int aSrc = UnreachableNonNullOps.popS(vals, srcs);
            if (aSrc >= 0) loc[aSrc] = NN;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op == 192) return vals.isEmpty() ? -1 : 0;
        if (op == 193) {
            if (!UnreachableNonNullOps.pop(vals, srcs, 1)) return -1;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        if (op == 194 || op == 195) {
            if (vals.isEmpty()) return -1;
            int rSrc = UnreachableNonNullOps.popS(vals, srcs);
            if (rSrc >= 0) loc[rSrc] = NN;
            return 0;
        }
        if (op == 197) {
            if (!UnreachableNonNullOps.pop(vals, srcs, ins.intVal())) return -1;
            UnreachableNonNullOps.push(vals, srcs, NN, -1);
            return 0;
        }
        return -1;
    }

    private static boolean merge(int idx, int[] loc, int[] val, int[] src,
            int[][] inLoc, int[][] inVal, int[][] inSrc, Deque<Integer> q) {
        if (inLoc[idx] == null) {
            inLoc[idx] = loc.clone(); inVal[idx] = val.clone(); inSrc[idx] = src.clone();
            q.add(idx); return true;
        }
        if (inVal[idx].length != val.length) return false;
        boolean ch = false;
        for (int k = 0; k < loc.length; k++) {
            if (loc[k] == MAY && inLoc[idx][k] == NN) { inLoc[idx][k] = MAY; ch = true; }
        }
        for (int k = 0; k < val.length; k++) {
            if (val[k] == MAY && inVal[idx][k] == NN) { inVal[idx][k] = MAY; ch = true; }
            if (inSrc[idx][k] != src[k] && inSrc[idx][k] != -1) { inSrc[idx][k] = -1; ch = true; }
        }
        if (ch) q.add(idx);
        return true;
    }

    private static int[] refine(int[] loc, int s) {
        if (loc[s] == NN) return loc;
        int[] c = loc.clone();
        c[s] = NN;
        return c;
    }

    private static int[] toArr(List<Integer> list) {
        int[] a = new int[list.size()];
        for (int i = 0; i < a.length; i++) a[i] = list.get(i);
        return a;
    }
}
