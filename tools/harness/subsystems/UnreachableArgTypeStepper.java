import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fail-closed two-state ({@code SAFE} vs {@code MAY}) bytecode stepper for
 * {@link UnreachableArgTypeProofs}. Tracks whether any reference slot or stack operand can hold a
 * non-null instance of the target class, poisoning every written field and call site on failure.
 */
final class UnreachableArgTypeStepper {
    private static final int SAFE = 0, MAY = 1;

    private UnreachableArgTypeStepper() { }

    static boolean stepMethod(String mkey, String target, Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, UnreachableCfg.CfgResult cfg,
            Set<String> mayFields, Set<String> mayParams, Set<String> nextFields,
            Set<String> nextParams, boolean[] hit, boolean[] sawMay) {
        int hash = mkey.indexOf('#');
        String owner = mkey.substring(0, hash);
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (cfg == null || n == 0 || UnreachableBounds.hasWide(insns)) {
            poisonAll(m, mayTypes, classes, instantiated, dispatchCache, nextFields, nextParams);
            return false;
        }
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        int[] initLoc = new int[UnreachableEscapeStepper.computeMaxLocals(m)];
        int slot = 0;
        if ((m.access() & UnreachableClassFile.ACC_STATIC) == 0) {
            initLoc[slot++] = UnreachableArgTypeProofs.mayBe("L" + owner + ";", mayTypes, classes)
                    ? MAY : SAFE;
        }
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            if (slot < initLoc.length && mayParams.contains(mkey + "#" + p)) initLoc[slot] = MAY;
            slot += ("J".equals(pds.get(p)) || "D".equals(pds.get(p))) ? 2 : 1;
        }
        int[][] inLoc = new int[n][], inStk = new int[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc;
        inStk[0] = new int[0];
        q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            int[] loc = inLoc[i].clone();
            List<Integer> stk = new ArrayList<>(inStk[i].length + 4);
            for (int v : inStk[i]) stk.add(v);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && cfg.live().get(hi)
                            && !merge(hi, loc, new int[] { MAY }, inLoc, inStk, q)) {
                        poisonAll(m, mayTypes, classes, instantiated, dispatchCache, nextFields, nextParams);
                        return false;
                    }
                }
            }
            int mode = stepInsn(ins, i, loc, stk, target, mayTypes, classes, instantiated,
                    dispatchCache, mayFields, nextFields, nextParams, hit, sawMay);
            if (mode < 0) {
                poisonAll(m, mayTypes, classes, instantiated, dispatchCache, nextFields, nextParams);
                return false;
            }
            if (mode == 1) continue;
            int[] outStk = new int[stk.size()];
            for (int k = 0; k < outStk.length; k++) outStk[k] = stk.get(k);
            if (ins.branchTargets() != null) {
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti == null || (cfg.live().get(ti)
                            && !merge(ti, loc, outStk, inLoc, inStk, q))) {
                        poisonAll(m, mayTypes, classes, instantiated, dispatchCache, nextFields, nextParams);
                        return false;
                    }
                }
            }
            if (mode == 0 && i + 1 < n && cfg.live().get(i + 1)
                    && !merge(i + 1, loc, outStk, inLoc, inStk, q)) {
                poisonAll(m, mayTypes, classes, instantiated, dispatchCache, nextFields, nextParams);
                return false;
            }
        }
        return true;
    }

    private static int stepInsn(UnreachableClassFile.Insn ins, int idx, int[] loc,
            List<Integer> stk, String target, Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Set<String> mayFields,
            Set<String> nextFields, Set<String> nextParams, boolean[] hit, boolean[] sawMay) {
        int op = ins.op();
        if (op == 0 || op == 132 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) {
            return 0;
        }
        if (op == 133 || op == 135 || op == 140 || op == 141) { stk.add(SAFE); return 0; }
        if (op == 136 || op == 137 || op == 142 || op == 144) return pop(stk, 1) ? 0 : -1;
        if (op == 167 || op == 200 || op == 170 || op == 171) {
            return (op >= 170 && !pop(stk, 1)) ? -1 : 2;
        }
        if (op == 177) return 1;
        if ((op >= 172 && op <= 176) || op == 191) {
            return pop(stk, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        }
        if (op >= 1 && op <= 20) {
            stk.add(SAFE);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) stk.add(SAFE);
            return 0;
        }
        if (op >= 21 && op <= 45) return stepLoad(ins, op, loc, stk);
        if (op >= 54 && op <= 78) return stepStore(ins, op, loc, stk);
        if (op >= 46 && op <= 53) {
            if (!pop(stk, 2)) return -1;
            stk.add(op == 50 ? MAY : SAFE);
            if (op == 47 || op == 49) stk.add(SAFE);
            return 0;
        }
        if (op >= 79 && op <= 86) return pop(stk, (op == 80 || op == 82) ? 4 : 3) ? 0 : -1;
        if (op == 87 || op == 88) return pop(stk, op == 88 ? 2 : 1) ? 0 : -1;
        if (op == 89 || op == 90 || op == 91 || op == 92 || op == 95) return stepStack(op, stk);
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            boolean d2 = (op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131;
            return pop(stk, d2 ? 2 : 1) ? 0 : -1;
        }
        if (op == 148 || op == 151 || op == 152) { if (!pop(stk, 4)) return -1; stk.add(SAFE); return 0; }
        if (op == 149 || op == 150) { if (!pop(stk, 2)) return -1; stk.add(SAFE); return 0; }
        if ((op >= 153 && op <= 158) || op == 198 || op == 199) return pop(stk, 1) ? 0 : -1;
        if (op >= 159 && op <= 166) return pop(stk, 2) ? 0 : -1;
        if (op == 178 || op == 180) {
            if (op == 180 && !pop(stk, 1)) return -1;
            if ("J".equals(ins.desc()) || "D".equals(ins.desc())) { stk.add(SAFE); stk.add(SAFE); return 0; }
            if (!UnreachableArgTypeProofs.mayBe(ins.desc(), mayTypes, classes)) { stk.add(SAFE); return 0; }
            String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
            stk.add(fk == null || mayFields.contains(fk) ? MAY : SAFE);
            return 0;
        }
        if (op == 179 || op == 181) {
            boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
            int v = w ? (pop(stk, 2) ? SAFE : -1) : pop1(stk);
            if (v < 0 || (op == 181 && !pop(stk, 1))) return -1;
            if (v == MAY && UnreachableArgTypeProofs.mayBe(ins.desc(), mayTypes, classes)) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) nextFields.add(fk);
            }
            return 0;
        }
        if (op >= 182 && op <= 185) {
            return stepInvoke(ins, op, stk, mayTypes, classes, instantiated, dispatchCache, nextParams);
        }
        if (op == 187) {
            stk.add(UnreachableArgTypeProofs.mayBe("L" + ins.owner() + ";", mayTypes, classes) ? MAY : SAFE);
            return 0;
        }
        if (op == 188 || op == 189 || op == 190) { if (!pop(stk, 1)) return -1; stk.add(SAFE); return 0; }
        if (op == 192) {
            int v = pop1(stk);
            if (v < 0) return -1;
            String d = ins.owner().startsWith("[") ? ins.owner() : "L" + ins.owner() + ";";
            stk.add(UnreachableArgTypeProofs.mayBe(d, mayTypes, classes) ? v : SAFE);
            return 0;
        }
        if (op == 193) {
            int v = pop1(stk);
            if (v < 0) return -1;
            if (hit != null && target.equals(ins.owner())) {
                hit[idx] = true;
                if (v == MAY) sawMay[idx] = true;
            }
            stk.add(SAFE);
            return 0;
        }
        if (op == 194 || op == 195) return pop(stk, 1) ? 0 : -1;
        if (op == 197) { if (!pop(stk, ins.intVal())) return -1; stk.add(SAFE); return 0; }
        return -1;
    }

    private static int stepInvoke(UnreachableClassFile.Insn ins, int op, List<Integer> stk,
            Set<String> mayTypes, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache,
            Set<String> nextParams) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        boolean[] argMay = new boolean[pds.size()];
        for (int a = pds.size() - 1; a >= 0; a--) {
            boolean w = "J".equals(pds.get(a)) || "D".equals(pds.get(a));
            if (w) { if (!pop(stk, 2)) return -1; }
            else { int v = pop1(stk); if (v < 0) return -1; argMay[a] = (v == MAY); }
        }
        if (op != 184 && !pop(stk, 1)) return -1;
        for (int a = 0; a < pds.size(); a++) {
            if (argMay[a] && UnreachableArgTypeProofs.mayBe(pds.get(a), mayTypes, classes)) {
                markCallArg(ins, op, a, classes, instantiated, dispatchCache, nextParams);
            }
        }
        String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
        if (!"V".equals(ret)) {
            stk.add(UnreachableArgTypeProofs.mayBe(ret, mayTypes, classes) ? MAY : SAFE);
            if ("J".equals(ret) || "D".equals(ret)) stk.add(SAFE);
        }
        return 0;
    }

    private static void markCallArg(UnreachableClassFile.Insn ins, int op, int argIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Set<String> nextParams) {
        String sig = ins.name() + ins.desc();
        if (op == 183 || op == 184) {
            String res = UnreachableHierarchy.resolveMethod(ins.owner(), sig, classes);
            if (res != null) nextParams.add(res + "#" + argIdx);
            return;
        }
        String cacheKey = ins.owner() + "#" + sig;
        List<String> targets = dispatchCache.get(cacheKey);
        if (targets == null) {
            java.util.LinkedHashSet<String> resolved = new java.util.LinkedHashSet<>();
            for (String ic : instantiated) {
                if (!UnreachableHierarchy.isSubtype(ic, ins.owner(), classes)) continue;
                String res = UnreachableHierarchy.resolveMethod(ic, sig, classes);
                if (res != null) resolved.add(res);
            }
            targets = new ArrayList<>(resolved);
            dispatchCache.put(cacheKey, targets);
        }
        for (String res : targets) nextParams.add(res + "#" + argIdx);
    }

    private static void poisonAll(UnreachableClassFile.Mth m, Set<String> mayTypes,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Set<String> nextFields,
            Set<String> nextParams) {
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if ((op == 179 || op == 181) && UnreachableArgTypeProofs.mayBe(ins.desc(), mayTypes, classes)) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) nextFields.add(fk);
            } else if (op >= 182 && op <= 185) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                for (int a = 0; a < pds.size(); a++) {
                    if (UnreachableArgTypeProofs.mayBe(pds.get(a), mayTypes, classes)) {
                        markCallArg(ins, op, a, classes, instantiated, dispatchCache, nextParams);
                    }
                }
            }
        }
    }

    private static int stepLoad(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        if (op == 25 || (op >= 42 && op <= 45)) {
            int s = op == 25 ? ins.intVal() : op - 42;
            if (s < 0 || s >= loc.length) return -1;
            stk.add(loc[s]);
            return 0;
        }
        stk.add(SAFE);
        if (op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)) stk.add(SAFE);
        return 0;
    }

    private static int stepStore(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        if (op == 58 || (op >= 75 && op <= 78)) {
            int s = op == 58 ? ins.intVal() : op - 75;
            int v = pop1(stk);
            if (v < 0 || s < 0 || s >= loc.length) return -1;
            loc[s] = v;
            return 0;
        }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(stk, w ? 2 : 1) ? 0 : -1;
    }

    private static int stepStack(int op, List<Integer> stk) {
        int sz = stk.size();
        if (op == 89) { if (sz < 1) return -1; stk.add(stk.get(sz - 1)); return 0; }
        if (op == 90) { if (sz < 2) return -1; stk.add(sz - 2, stk.get(sz - 1)); return 0; }
        if (op == 91) { if (sz < 3) return -1; stk.add(sz - 3, stk.get(sz - 1)); return 0; }
        if (op == 92) { if (sz < 2) return -1; stk.add(stk.get(sz - 2)); stk.add(stk.get(sz - 1)); return 0; }
        if (sz < 2) return -1;
        int a = stk.get(sz - 1), b = stk.get(sz - 2);
        stk.set(sz - 1, b);
        stk.set(sz - 2, a);
        return 0;
    }

    private static boolean merge(int idx, int[] loc, int[] stk,
            int[][] inLoc, int[][] inStk, Deque<Integer> q) {
        if (inLoc[idx] == null) { inLoc[idx] = loc.clone(); inStk[idx] = stk.clone(); q.add(idx); return true; }
        if (inStk[idx].length != stk.length) return false;
        boolean ch = false;
        for (int k = 0; k < loc.length; k++) {
            if (loc[k] == MAY && inLoc[idx][k] == SAFE) { inLoc[idx][k] = MAY; ch = true; }
        }
        for (int k = 0; k < stk.length; k++) {
            if (stk[k] == MAY && inStk[idx][k] == SAFE) { inStk[idx][k] = MAY; ch = true; }
        }
        if (ch) q.add(idx);
        return true;
    }

    private static int pop1(List<Integer> stk) { return stk.isEmpty() ? -1 : stk.remove(stk.size() - 1); }

    private static boolean pop(List<Integer> stk, int n) {
        if (stk.size() < n) return false;
        for (int i = 0; i < n; i++) stk.remove(stk.size() - 1);
        return true;
    }
}
