import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Fail-closed CFG worklist stepper for {@link UnreachableStringPrefixProofs}. Delegates field,
 * call, and stack transfers to {@link UnreachableStringPrefixOps}.
 */
final class UnreachableStringPrefixStep {
    private UnreachableStringPrefixStep() { }

    static boolean step(String mkey, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatch,
            UnreachableCfg.CfgResult cfg, UnreachableStringPrefixProofs.State st,
            Map<Integer, UnreachableStringPrefixProofs.Val> startsWithRecv) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (cfg == null || n == 0 || UnreachableBounds.hasWide(insns)) {
            UnreachableStringPrefixProofs.poisonMethod(mkey, m, classes, instantiated, dispatch, st);
            return false;
        }
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        var initLoc = initLocals(mkey, m, st);
        var inLoc = new UnreachableStringPrefixProofs.Val[n][];
        var inStk = new UnreachableStringPrefixProofs.Val[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc; inStk[0] = new UnreachableStringPrefixProofs.Val[0]; q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            var preLoc = inLoc[i];
            var loc = preLoc.clone();
            List<UnreachableStringPrefixProofs.Val> stk = new ArrayList<>(inStk[i].length + 4);
            Collections.addAll(stk, inStk[i]);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && cfg.live().get(hi) && !merge(hi, preLoc,
                            new UnreachableStringPrefixProofs.Val[] { UnreachableStringPrefixProofs.TOP },
                            inLoc, inStk, q, st)) {
                        UnreachableStringPrefixProofs.poisonMethod(
                                mkey, m, classes, instantiated, dispatch, st);
                        return false;
                    }
                }
            }
            int mode = stepInsn(mkey, m, ins, i, loc, stk, classes, instantiated, dispatch,
                    st, startsWithRecv);
            if (mode < 0) {
                UnreachableStringPrefixProofs.poisonMethod(mkey, m, classes, instantiated, dispatch, st);
                return false;
            }
            if (mode == 1) continue;
            var outS = stk.toArray(new UnreachableStringPrefixProofs.Val[0]);
            if (ins.branchTargets() != null) {
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti == null || (cfg.live().get(ti) && !merge(ti, loc, outS, inLoc, inStk, q, st))) {
                        UnreachableStringPrefixProofs.poisonMethod(
                                mkey, m, classes, instantiated, dispatch, st);
                        return false;
                    }
                }
            }
            if (mode == 0 && i + 1 < n && cfg.live().get(i + 1)
                    && !merge(i + 1, loc, outS, inLoc, inStk, q, st)) {
                UnreachableStringPrefixProofs.poisonMethod(mkey, m, classes, instantiated, dispatch, st);
                return false;
            }
        }
        return true;
    }

    private static UnreachableStringPrefixProofs.Val[] initLocals(String mkey,
            UnreachableClassFile.Mth m, UnreachableStringPrefixProofs.State st) {
        var loc = new UnreachableStringPrefixProofs.Val[UnreachableEscapeStepper.computeMaxLocals(m)];
        for (int k = 0; k < loc.length; k++) loc[k] = UnreachableStringPrefixProofs.TOP;
        int slot = (m.access() & UnreachableClassFile.ACC_STATIC) == 0 ? 1 : 0;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (slot < loc.length && "Ljava/lang/String;".equals(pd)) {
                loc[slot] = st.params.getOrDefault(mkey + "#" + p, UnreachableStringPrefixProofs.BOT);
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return loc;
    }

    private static int stepInsn(String mkey, UnreachableClassFile.Mth m,
            UnreachableClassFile.Insn ins, int idx, UnreachableStringPrefixProofs.Val[] loc,
            List<UnreachableStringPrefixProofs.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatch,
            UnreachableStringPrefixProofs.State st,
            Map<Integer, UnreachableStringPrefixProofs.Val> startsWithRecv) {
        int op = ins.op();
        var top = UnreachableStringPrefixProofs.TOP;
        if (op == 0 || op == 132 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) return 0;
        if (op == 133 || op == 135 || op == 140 || op == 141) { stk.add(top); return 0; }
        if (op == 136 || op == 137 || op == 142 || op == 144) {
            return UnreachableStringPrefixOps.pop(stk, 1) ? 0 : -1;
        }
        if (op == 167 || op == 200 || op == 170 || op == 171) {
            return (op >= 170 && !UnreachableStringPrefixOps.pop(stk, 1)) ? -1 : 2;
        }
        if (op == 177) return 1;
        if (op == 176) {
            if (stk.isEmpty()) return -1;
            var v = stk.remove(stk.size() - 1);
            st.escapeIfContainer(v);
            if (m.desc().endsWith(")Ljava/lang/String;")) st.joinRet(mkey, v);
            return 1;
        }
        if ((op >= 172 && op <= 175) || op == 191) {
            return UnreachableStringPrefixOps.pop(stk, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        }
        if (op == 1) { stk.add(UnreachableStringPrefixProofs.BOT); return 0; }
        if (op >= 2 && op <= 20) {
            stk.add(ins.strConst() != null ? UnreachableStringPrefixProofs.literal(ins.strConst()) : top);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) stk.add(top);
            return 0;
        }
        if (op >= 21 && op <= 45) return UnreachableStringPrefixOps.stepLoad(ins, op, loc, stk);
        if (op >= 54 && op <= 78) return UnreachableStringPrefixOps.stepStore(ins, op, loc, stk);
        if (op >= 46 && op <= 53) {
            if (!UnreachableStringPrefixOps.pop(stk, 2)) return -1;
            stk.add(top);
            if (op == 47 || op == 49) stk.add(top);
            return 0;
        }
        if (op >= 79 && op <= 86) {
            int slots = (op == 80 || op == 82) ? 2 : 1;
            if (stk.size() < slots + 2) return -1;
            if (op == 83) st.escapeIfContainer(stk.get(stk.size() - 1));
            return UnreachableStringPrefixOps.pop(stk, slots + 2) ? 0 : -1;
        }
        if (op == 87 || op == 88) return UnreachableStringPrefixOps.pop(stk, op == 88 ? 2 : 1) ? 0 : -1;
        if (op == 89 || op == 90 || op == 91 || op == 92 || op == 95) {
            return UnreachableStringPrefixOps.stepStack(op, stk);
        }
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            boolean d2 = (op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131;
            return UnreachableStringPrefixOps.pop(stk, d2 ? 2 : 1) ? 0 : -1;
        }
        if (op == 148 || op == 151 || op == 152) {
            if (!UnreachableStringPrefixOps.pop(stk, 4)) return -1; stk.add(top); return 0;
        }
        if (op == 149 || op == 150) {
            if (!UnreachableStringPrefixOps.pop(stk, 2)) return -1; stk.add(top); return 0;
        }
        if ((op >= 153 && op <= 158) || op == 198 || op == 199) {
            return UnreachableStringPrefixOps.pop(stk, 1) ? 0 : -1;
        }
        if (op >= 159 && op <= 166) return UnreachableStringPrefixOps.pop(stk, 2) ? 0 : -1;
        if (op == 178 || op == 180) return UnreachableStringPrefixOps.stepGetField(ins, op, stk, classes, st);
        if (op == 179 || op == 181) return UnreachableStringPrefixOps.stepPutField(ins, op, stk, classes, st);
        if (op >= 182 && op <= 185) {
            return UnreachableStringPrefixOps.stepInvoke(
                    ins, op, idx, stk, classes, instantiated, dispatch, st, startsWithRecv);
        }
        if (op == 187) {
            if ("java/lang/StringBuilder".equals(ins.owner())) stk.add(UnreachableStringPrefixProofs.SB_UNINIT);
            else if (UnreachableStringPrefixProofs.isEmptyMapClass(ins.owner())) {
                stk.add(UnreachableStringPrefixProofs.NEW_MAP_UNINIT);
            } else stk.add(top);
            return 0;
        }
        if (op == 188 || op == 189 || op == 190 || op == 193) {
            if (!UnreachableStringPrefixOps.pop(stk, 1)) return -1; stk.add(top); return 0;
        }
        if (op == 192) return stk.isEmpty() ? -1 : 0;
        if (op == 194 || op == 195) return UnreachableStringPrefixOps.pop(stk, 1) ? 0 : -1;
        if (op == 197) {
            if (!UnreachableStringPrefixOps.pop(stk, ins.intVal())) return -1; stk.add(top); return 0;
        }
        return -1;
    }

    private static boolean merge(int idx, UnreachableStringPrefixProofs.Val[] loc,
            UnreachableStringPrefixProofs.Val[] stk, UnreachableStringPrefixProofs.Val[][] inLoc,
            UnreachableStringPrefixProofs.Val[][] inStk, Deque<Integer> q,
            UnreachableStringPrefixProofs.State st) {
        if (inLoc[idx] == null) {
            inLoc[idx] = loc.clone(); inStk[idx] = stk.clone(); q.add(idx); return true;
        }
        if (inStk[idx].length != stk.length) return false;
        boolean ch = false;
        for (int k = 0; k < loc.length; k++) {
            var m = mergeVal(inLoc[idx][k], loc[k], st);
            if (!m.equals(inLoc[idx][k])) { inLoc[idx][k] = m; ch = true; }
        }
        for (int k = 0; k < stk.length; k++) {
            var m = mergeVal(inStk[idx][k], stk[k], st);
            if (!m.equals(inStk[idx][k])) { inStk[idx][k] = m; ch = true; }
        }
        if (ch) q.add(idx);
        return true;
    }

    private static UnreachableStringPrefixProofs.Val mergeVal(UnreachableStringPrefixProofs.Val a,
            UnreachableStringPrefixProofs.Val b, UnreachableStringPrefixProofs.State st) {
        if (a.equals(b)) return a;
        st.escapeIfContainer(a);
        st.escapeIfContainer(b);
        return UnreachableStringPrefixProofs.join(a, b);
    }
}
