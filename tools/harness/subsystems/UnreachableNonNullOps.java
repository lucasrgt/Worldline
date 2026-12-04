import java.util.List;
import java.util.Map;
import java.util.Set;

/** Stack, local-slot, invocation, and fail-closed poison helpers for {@link UnreachableNonNullStepper}. */
final class UnreachableNonNullOps {
    private UnreachableNonNullOps() { }

    static int stepInvoke(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> vals,
            List<Integer> srcs, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatchCache,
            Set<String> mayReturns, Set<String> nextParams) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        boolean[] argMay = new boolean[pds.size()];
        for (int a = pds.size() - 1; a >= 0; a--) {
            boolean w = "J".equals(pds.get(a)) || "D".equals(pds.get(a));
            if (w) { if (!pop(vals, srcs, 2)) return -1; }
            else { if (vals.isEmpty()) return -1; argMay[a] = (popV(vals, srcs) == UnreachableNonNullStepper.MAY); }
        }
        if (op != 184) {
            if (vals.isEmpty()) return -1;
            int rSrc = popS(vals, srcs);
            if (rSrc >= 0) loc[rSrc] = UnreachableNonNullStepper.NN;
        }
        List<String> targets = UnreachableNonNullProofs.resolveTargets(
                ins, op, classes, instantiated, dispatchCache);
        for (int a = 0; a < pds.size(); a++) {
            if (argMay[a] && (pds.get(a).startsWith("L") || pds.get(a).startsWith("["))) {
                for (String tk : targets) nextParams.add(tk + "#" + a);
            }
        }
        String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
        if (!"V".equals(ret)) {
            int rv = UnreachableNonNullStepper.NN;
            if (ret.startsWith("L") || ret.startsWith("[")) {
                rv = evalReturnNull(ins, targets, classes, mayReturns);
            }
            push(vals, srcs, rv, -1);
            if ("J".equals(ret) || "D".equals(ret)) push(vals, srcs, UnreachableNonNullStepper.NN, -1);
        }
        return 0;
    }

    private static int evalReturnNull(UnreachableClassFile.Insn ins, List<String> targets,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> mayReturns) {
        if (UnreachableNonNullProofs.isKnownNonNullExternal(ins, classes)) return UnreachableNonNullStepper.NN;
        if (!classes.containsKey(ins.owner()) || targets.isEmpty()) return UnreachableNonNullStepper.MAY;
        for (String tk : targets) {
            if (mayReturns.contains(tk)) return UnreachableNonNullStepper.MAY;
        }
        return UnreachableNonNullStepper.NN;
    }

    static void poisonAll(String mkey, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatchCache, Set<String> nextFields,
            Set<String> nextParams, Set<String> nextReturns) {
        String ret = m.desc().substring(m.desc().indexOf(')') + 1);
        if (ret.startsWith("L") || ret.startsWith("[")) nextReturns.add(mkey);
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if ((op == 179 || op == 181) && (ins.desc().startsWith("L") || ins.desc().startsWith("["))) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) nextFields.add(fk);
            } else if (op >= 182 && op <= 185) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatchCache);
                for (int a = 0; a < pds.size(); a++) {
                    if (pds.get(a).startsWith("L") || pds.get(a).startsWith("[")) {
                        for (String tk : ts) nextParams.add(tk + "#" + a);
                    }
                }
            }
        }
    }

    static int stepLoad(UnreachableClassFile.Insn ins, int op, int[] loc,
            List<Integer> vals, List<Integer> srcs) {
        if (op == 25 || (op >= 42 && op <= 45)) {
            int s = op == 25 ? ins.intVal() : op - 42;
            if (s < 0 || s >= loc.length) return -1;
            push(vals, srcs, loc[s], s);
            return 0;
        }
        push(vals, srcs, UnreachableNonNullStepper.NN, -1);
        if (op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)) {
            push(vals, srcs, UnreachableNonNullStepper.NN, -1);
        }
        return 0;
    }

    static int stepStore(UnreachableClassFile.Insn ins, int op, int[] loc,
            List<Integer> vals, List<Integer> srcs) {
        if (op == 58 || (op >= 75 && op <= 78)) {
            int s = op == 58 ? ins.intVal() : op - 75;
            if (vals.isEmpty() || s < 0 || s >= loc.length) return -1;
            loc[s] = popV(vals, srcs);
            for (int k = 0; k < srcs.size(); k++) if (srcs.get(k) == s) srcs.set(k, -1);
            return 0;
        }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(vals, srcs, w ? 2 : 1) ? 0 : -1;
    }

    static int stepStack(int op, List<Integer> vals, List<Integer> srcs) {
        int sz = vals.size();
        if (op == 89) { if (sz < 1) return -1; push(vals, srcs, vals.get(sz - 1), srcs.get(sz - 1)); return 0; }
        if (op == 90) {
            if (sz < 2) return -1;
            vals.add(sz - 2, vals.get(sz - 1)); srcs.add(sz - 2, srcs.get(sz - 1)); return 0;
        }
        if (op == 91) {
            if (sz < 3) return -1;
            vals.add(sz - 3, vals.get(sz - 1)); srcs.add(sz - 3, srcs.get(sz - 1)); return 0;
        }
        if (op == 92) {
            if (sz < 2) return -1;
            push(vals, srcs, vals.get(sz - 2), srcs.get(sz - 2));
            push(vals, srcs, vals.get(sz - 1), srcs.get(sz - 1));
            return 0;
        }
        if (op == 93 || op == 94) {
            int need = op == 93 ? 3 : 4;
            if (sz < need) return -1;
            int v1 = vals.get(sz - 1), v2 = vals.get(sz - 2);
            int s1 = srcs.get(sz - 1), s2 = srcs.get(sz - 2);
            int pos = sz - need;
            vals.add(pos, v2); vals.add(pos + 1, v1);
            srcs.add(pos, s2); srcs.add(pos + 1, s1);
            return 0;
        }
        if (sz < 2) return -1;
        int av = vals.get(sz - 1), bv = vals.get(sz - 2), as = srcs.get(sz - 1), bs = srcs.get(sz - 2);
        vals.set(sz - 1, bv); vals.set(sz - 2, av); srcs.set(sz - 1, bs); srcs.set(sz - 2, as);
        return 0;
    }

    static void push(List<Integer> vals, List<Integer> srcs, int v, int s) { vals.add(v); srcs.add(s); }

    static int popV(List<Integer> vals, List<Integer> srcs) {
        srcs.remove(srcs.size() - 1); return vals.remove(vals.size() - 1);
    }

    static int popS(List<Integer> vals, List<Integer> srcs) {
        vals.remove(vals.size() - 1); return srcs.remove(srcs.size() - 1);
    }

    static boolean pop(List<Integer> vals, List<Integer> srcs, int n) {
        if (vals.size() < n) return false;
        for (int i = 0; i < n; i++) { vals.remove(vals.size() - 1); srcs.remove(srcs.size() - 1); }
        return true;
    }

    static boolean isSlotPutField(List<UnreachableClassFile.Insn> insns, int putIdx,
            int targetSlot, Set<Integer> targets) {
        String d0 = insns.get(putIdx).desc();
        int needed = ("J".equals(d0) || "D".equals(d0)) ? 2 : 1;
        for (int k = putIdx - 1; k >= 0; k--) {
            if (targets.contains(insns.get(k + 1).pc())) return false;
            UnreachableClassFile.Insn ins = insns.get(k);
            if (needed == 0) {
                Integer slot = UnreachableFreshInstanceProofs.aloadSlot(ins);
                return slot != null && slot == targetSlot;
            }
            int d = simplePushPop(ins);
            if (d == Integer.MIN_VALUE || (needed -= d) < 0) return false;
        }
        return false;
    }

    private static int simplePushPop(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 0 || op == 192 || (op >= 116 && op <= 119)
                || (op >= 133 && op <= 147) || op == 188 || op == 189 || op == 190) return 0;
        if (op == 89 || op == 187) return 1;
        if (op >= 79 && op <= 86) return (op == 80 || op == 82) ? -4 : -3;
        if ((op >= 1 && op <= 45) || op == 178) {
            boolean w = op == 9 || op == 10 || op == 14 || op == 15 || op == 20
                    || op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)
                    || (op == 178 && ("J".equals(ins.desc()) || "D".equals(ins.desc())));
            return w ? 2 : 1;
        }
        if (op == 180) return ("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 1 : 0;
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            boolean w = (op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131;
            return w ? -2 : -1;
        }
        if (op >= 182 && op <= 185) {
            int pops = op == 184 ? 0 : 1;
            for (String p : UnreachableRefFieldProofs.paramDescs(ins.desc())) {
                pops += ("J".equals(p) || "D".equals(p)) ? 2 : 1;
            }
            String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
            int push = "V".equals(ret) ? 0 : (("J".equals(ret) || "D".equals(ret)) ? 2 : 1);
            return push - pops;
        }
        return Integer.MIN_VALUE;
    }
}
