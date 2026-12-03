import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound bytecode abstract interpreter for {@link UnreachableEscapeProofs}: tracks exact reference
 * slots holding {@code clsName} ({@code VAL}) and {@code clsName[]} ({@code ARR}) across every
 * instruction and exception edge, failing closed on any widening, unknown opcode, or clash.
 */
final class UnreachableEscapeStepper {
    static final int OTHER = 0, VAL = 1, ARR = 2;

    private UnreachableEscapeStepper() { }

    static boolean verifyMethod(String owner, UnreachableClassFile.Mth m, String clsName,
            String cDesc, String aDesc, String iface, String holder, Set<String> invoked) {
        return verifyMethod(owner, m, clsName, cDesc, aDesc, iface, holder, invoked, null);
    }

    static boolean verifyMethod(String owner, UnreachableClassFile.Mth m, String clsName,
            String cDesc, String aDesc, String iface, String holder, Set<String> invoked,
            Set<String> ignoredArg0) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (n == 0 || UnreachableBounds.hasWide(insns)) return false;
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        int[] initLoc = new int[computeMaxLocals(m)];
        int slot = 0;
        if ((m.access() & UnreachableClassFile.ACC_STATIC) == 0) {
            initLoc[slot++] = owner.equals(clsName) ? VAL : OTHER;
        }
        for (String pd : UnreachableRefFieldProofs.paramDescs(m.desc())) {
            if (slot < initLoc.length) {
                initLoc[slot] = cDesc.equals(pd) ? VAL : aDesc.equals(pd) ? ARR : OTHER;
            }
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        String retDesc = m.desc().substring(m.desc().indexOf(')') + 1);
        int[][] inLoc = new int[n][], inStk = new int[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc;
        inStk[0] = new int[0];
        q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            int[] loc = inLoc[i].clone();
            List<Integer> stk = new ArrayList<>(inStk[i].length + 4);
            for (int v : inStk[i]) stk.add(v);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && !mergeState(hi, loc, new int[] { OTHER }, inLoc, inStk, q)) {
                        return false;
                    }
                }
            }
            int mode = step(ins, ins.op(), loc, stk, clsName, cDesc, aDesc, retDesc,
                    iface, holder, invoked, ignoredArg0);
            if (mode < 0) return false;
            if (mode == 1) continue;
            int[] outStk = new int[stk.size()];
            for (int k = 0; k < outStk.length; k++) outStk[k] = stk.get(k);
            if (ins.branchTargets() != null) {
                for (int tpc : ins.branchTargets()) {
                    Integer ti = pcToIdx.get(tpc);
                    if (ti == null || !mergeState(ti, loc, outStk, inLoc, inStk, q)) return false;
                }
            }
            if (mode == 0 && i + 1 < n && !mergeState(i + 1, loc, outStk, inLoc, inStk, q)) {
                return false;
            }
        }
        return true;
    }

    private static int step(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk,
            String clsName, String cDesc, String aDesc, String retDesc, String iface, String holder,
            Set<String> invoked, Set<String> ignoredArg0) {
        if (op == 0 || op == 132 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) {
            return 0;
        }
        if (op == 133 || op == 135 || op == 140 || op == 141) { stk.add(OTHER); return 0; }
        if (op == 136 || op == 137 || op == 142 || op == 144) return pop(stk, 1) ? 0 : -1;
        if (op == 167 || op == 200 || op == 170 || op == 171) {
            return (op >= 170 && !pop(stk, 1)) ? -1 : 2;
        }
        if (op == 177) return 1;
        if (op >= 172 && op <= 175) return pop(stk, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        if (op == 176) {
            int v = pop1(stk);
            return (v < 0 || (v == VAL && !cDesc.equals(retDesc))
                    || (v == ARR && !aDesc.equals(retDesc))) ? -1 : 1;
        }
        if (op == 191) return pop1(stk) == OTHER ? 1 : -1;
        if (op >= 1 && op <= 20) {
            stk.add(OTHER);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) stk.add(OTHER);
            return 0;
        }
        if (op >= 21 && op <= 45) return stepLoad(ins, op, loc, stk);
        if (op >= 54 && op <= 78) return stepStore(ins, op, loc, stk);
        if (op >= 46 && op <= 53) {
            if (!pop(stk, 1)) return -1;
            int arr = pop1(stk);
            if (arr < 0) return -1;
            stk.add(op == 50 && arr == ARR ? VAL : OTHER);
            if (op == 47 || op == 49) stk.add(OTHER);
            return 0;
        }
        if (op >= 79 && op <= 86) {
            boolean w = op == 80 || op == 82;
            int val = w ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            if (val < 0 || !pop(stk, 1)) return -1;
            int arr = pop1(stk);
            if (arr < 0 || (op == 83 && ((val == VAL && arr != ARR) || val == ARR))) return -1;
            return 0;
        }
        if (op == 87 || op == 88) return pop(stk, op == 88 ? 2 : 1) ? 0 : -1;
        if (op == 89) { if (stk.isEmpty()) return -1; stk.add(stk.get(stk.size() - 1)); return 0; }
        if (op == 90) {
            int a = pop1(stk), b = pop1(stk);
            if (b < 0) return -1;
            stk.add(a); stk.add(b); stk.add(a);
            return 0;
        }
        if (op == 92) {
            if (stk.size() < 2) return -1;
            int a = stk.get(stk.size() - 1), b = stk.get(stk.size() - 2);
            stk.add(b); stk.add(a);
            return 0;
        }
        if (op == 95) {
            int a = pop1(stk), b = pop1(stk);
            if (b < 0) return -1;
            stk.add(a); stk.add(b);
            return 0;
        }
        if ((op >= 96 && op <= 131) || (op >= 148 && op <= 152)) {
            int d = arithDelta(op);
            if (!pop(stk, d >> 4)) return -1;
            for (int k = 0; k < (d & 15); k++) stk.add(OTHER);
            return 0;
        }
        if ((op >= 153 && op <= 158) || op == 198 || op == 199 || op == 194 || op == 195) {
            return pop(stk, 1) ? 0 : -1;
        }
        if (op >= 159 && op <= 166) return pop(stk, 2) ? 0 : -1;
        if (op == 187) { stk.add(clsName.equals(ins.owner()) ? VAL : OTHER); return 0; }
        if (op == 188 || op == 189) {
            if (!pop(stk, 1)) return -1;
            stk.add(op == 189 && clsName.equals(ins.owner()) ? ARR : OTHER);
            return 0;
        }
        if (op == 197) {
            if ((ins.owner() != null && ins.owner().contains(cDesc))
                    || ins.intVal() < 1 || !pop(stk, ins.intVal())) return -1;
            stk.add(OTHER);
            return 0;
        }
        if (op == 190 || op == 193) { if (!pop(stk, 1)) return -1; stk.add(OTHER); return 0; }
        if (op == 192) {
            int v = pop1(stk);
            if (v < 0 || (v == VAL && !clsName.equals(ins.owner())) || v == ARR) return -1;
            stk.add(clsName.equals(ins.owner()) ? VAL : aDesc.equals(ins.owner()) ? ARR : OTHER);
            return 0;
        }
        if (op == 178 || op == 180) {
            if (op == 180 && !pop(stk, 1)) return -1;
            stk.add(cDesc.equals(ins.desc()) ? VAL : aDesc.equals(ins.desc()) ? ARR : OTHER);
            if ("J".equals(ins.desc()) || "D".equals(ins.desc())) stk.add(OTHER);
            return 0;
        }
        if (op == 179 || op == 181) {
            boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
            int v = w ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            if (v < 0 || (op == 181 && !pop(stk, 1))) return -1;
            return ((v == VAL && !cDesc.equals(ins.desc()))
                    || (v == ARR && !aDesc.equals(ins.desc()))) ? -1 : 0;
        }
        return (op >= 182 && op <= 185)
                ? stepInvoke(ins, op, stk, clsName, cDesc, aDesc, iface, holder,
                        invoked, ignoredArg0)
                : -1;
    }

    private static int stepLoad(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        Integer as = UnreachableFreshInstanceProofs.aloadSlot(ins);
        if (as != null) { stk.add(as < loc.length ? loc[as] : OTHER); return 0; }
        boolean w = op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41);
        stk.add(OTHER);
        if (w) stk.add(OTHER);
        return 0;
    }

    private static int stepStore(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        Integer as = UnreachableFreshInstanceProofs.astoreSlot(ins);
        if (as != null) {
            int v = pop1(stk);
            if (v < 0) return -1;
            if (as < loc.length) loc[as] = v;
            return 0;
        }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(stk, w ? 2 : 1) ? 0 : -1;
    }

    private static int stepInvoke(UnreachableClassFile.Insn ins, int op, List<Integer> stk,
            String clsName, String cDesc, String aDesc, String iface, String holder,
            Set<String> invoked, Set<String> ignoredArg0) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        for (int p = pds.size() - 1; p >= 0; p--) {
            String pd = pds.get(p);
            int v = ("J".equals(pd) || "D".equals(pd)) ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            if (v < 0 || (v == ARR && !aDesc.equals(pd))) return -1;
            if (v == VAL && !cDesc.equals(pd)) {
                boolean okCtor = holder != null && op == 183 && "<init>".equals(ins.name())
                        && holder.equals(ins.owner()) && ("L" + iface + ";").equals(pd);
                boolean okIgnored = p == 0 && ignoredArg0 != null && op != 184
                        && ignoredArg0.contains(ins.owner() + "#" + ins.name() + ins.desc());
                if (!okCtor && !okIgnored) return -1;
            }
        }
        if (op != 184) {
            int recv = pop1(stk);
            if (recv < 0 || recv == ARR) return -1;
            if (recv == VAL) {
                boolean objInit = op == 183 && "java/lang/Object".equals(ins.owner())
                        && "<init>".equals(ins.name());
                if (!objInit && !clsName.equals(ins.owner())) {
                    if (iface != null && iface.equals(ins.owner()) && invoked != null) {
                        invoked.add(ins.name() + ins.desc());
                    } else return -1;
                } else if (invoked != null && clsName.equals(ins.owner())) {
                    invoked.add(ins.name() + ins.desc());
                }
            }
        }
        String r = ins.desc().substring(ins.desc().indexOf(')') + 1);
        if (!"V".equals(r)) {
            stk.add(cDesc.equals(r) ? VAL : aDesc.equals(r) ? ARR : OTHER);
            if ("J".equals(r) || "D".equals(r)) stk.add(OTHER);
        }
        return 0;
    }

    static int arithDelta(int op) {
        if (op == 148 || op == 151 || op == 152) return (4 << 4) | 1;
        if (op == 149 || op == 150) return (2 << 4) | 1;
        if (op == 121 || op == 123 || op == 125) return (3 << 4) | 2;
        return ((op >= 97 && op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131)
                ? ((4 << 4) | 2) : ((2 << 4) | 1);
    }

    private static boolean mergeState(int idx, int[] loc, int[] stk, int[][] inLoc, int[][] inStk,
            Deque<Integer> q) {
        if (inLoc[idx] == null) {
            inLoc[idx] = loc.clone(); inStk[idx] = stk.clone(); q.add(idx); return true;
        }
        if (inStk[idx].length != stk.length) return false;
        boolean ch = false;
        for (int k = 0; k < loc.length; k++) {
            int m = join(inLoc[idx][k], loc[k]);
            if (m < 0) return false;
            if (m != inLoc[idx][k]) { inLoc[idx][k] = m; ch = true; }
        }
        for (int k = 0; k < stk.length; k++) {
            int m = join(inStk[idx][k], stk[k]);
            if (m < 0) return false;
            if (m != inStk[idx][k]) { inStk[idx][k] = m; ch = true; }
        }
        if (ch) q.add(idx);
        return true;
    }

    private static int join(int a, int b) {
        return a == b ? a : (a == OTHER ? b : b == OTHER ? a : -1);
    }

    private static boolean pop(List<Integer> s, int n) {
        if (s.size() < n) return false;
        for (int k = 0; k < n; k++) s.remove(s.size() - 1);
        return true;
    }

    private static int pop1(List<Integer> s) { return s.isEmpty() ? -1 : s.remove(s.size() - 1); }

    static int computeMaxLocals(UnreachableClassFile.Mth m) {
        int max = UnreachableBounds.paramSlotCount(m) + 1;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if ((op >= 21 && op <= 25) || (op >= 54 && op <= 58) || op == 132) {
                max = Math.max(max, ins.intVal() + 2);
            } else if (op >= 26 && op <= 45) max = Math.max(max, ((op - 26) & 3) + 2);
            else if (op >= 59 && op <= 78) max = Math.max(max, ((op - 59) & 3) + 2);
        }
        return max;
    }
}
