import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Sound intra-procedural operand-stack tracker for {@link UnreachableVirtualGuardProofs}. Computes
 * which {@code invokevirtual}/{@code invokespecial}/{@code invokeinterface} instructions are
 * guaranteed to dispatch directly on local 0 ({@code this}).
 */
final class UnreachableVirtualGuardStepper {
    private UnreachableVirtualGuardStepper() { }

    static boolean isLoad0(UnreachableClassFile.Insn ins) {
        return ins.op() == 42 || (ins.op() == 25 && ins.intVal() == 0);
    }

    static boolean writesLocal0(UnreachableClassFile.Mth m) {
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() == 75 || (ins.op() == 58 && ins.intVal() == 0)) return true;
        }
        return false;
    }

    static boolean[] computeThisReceivers(UnreachableClassFile.Mth m) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        boolean[] res = new boolean[n];
        if (n == 0 || UnreachableBounds.hasWide(insns)) return res;
        Map<Integer, Integer> pcToIdx = new HashMap<>(n * 2);
        for (int i = 0; i < n; i++) pcToIdx.put(insns.get(i).pc(), i);
        List<List<Integer>> inStack = new ArrayList<>(Collections.nCopies(n, null));
        Deque<Integer> q = new ArrayDeque<>();
        inStack.set(0, List.of());
        q.add(0);
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            Integer hi = pcToIdx.get(ex.handlerPc());
            if (hi != null && inStack.get(hi) == null) { inStack.set(hi, List.of(0)); q.add(hi); }
        }
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            List<Integer> st = new ArrayList<>(inStack.get(i));
            int op = ins.op();
            if (op == 182 || op == 183 || op == 185) {
                int pos = st.size() - 1 - slotSpan(ins.desc());
                if (pos >= 0 && st.get(pos) == 1) res[i] = true;
            }
            if (!stepStack(ins, st)) return new boolean[n];
            if ((op >= 172 && op <= 177) || op == 191 || op == 169) continue;
            if (op == 167 || op == 200 || op == 170 || op == 171) {
                for (int t : ins.branchTargets()) mergeStack(pcToIdx.get(t), st, inStack, q);
            } else {
                if (ins.branchTargets() != null) {
                    for (int t : ins.branchTargets()) mergeStack(pcToIdx.get(t), st, inStack, q);
                }
                if (i + 1 < n) mergeStack(i + 1, st, inStack, q);
            }
        }
        return res;
    }

    private static void mergeStack(Integer idx, List<Integer> st,
            List<List<Integer>> inStack, Deque<Integer> q) {
        if (idx == null) return;
        List<Integer> cur = inStack.get(idx);
        if (cur == null) { inStack.set(idx, List.copyOf(st)); q.add(idx); return; }
        if (cur.size() != st.size()) return;
        List<Integer> merged = new ArrayList<>(cur.size());
        boolean changed = false;
        for (int k = 0; k < cur.size(); k++) {
            int v = (cur.get(k) == 1 && st.get(k) == 1) ? 1 : 0;
            if (v != cur.get(k)) changed = true;
            merged.add(v);
        }
        if (changed) { inStack.set(idx, merged); q.add(idx); }
    }

    static int slotSpan(String desc) {
        int s = 0;
        for (String p : UnreachableRefFieldProofs.paramDescs(desc)) {
            s += ("J".equals(p) || "D".equals(p)) ? 2 : 1;
        }
        return s;
    }

    private static boolean stepStack(UnreachableClassFile.Insn ins, List<Integer> st) {
        int op = ins.op();
        if (isLoad0(ins)) { st.add(1); return true; }
        if (op == 89) { if (st.isEmpty()) return false; st.add(st.get(st.size() - 1)); return true; }
        if (op == 95) {
            if (st.size() < 2) return false;
            int a = st.remove(st.size() - 1), b = st.remove(st.size() - 1);
            st.add(a); st.add(b);
            return true;
        }
        int pops = popCount(ins), pushes = pushCount(ins);
        if (pops < 0 || pushes < 0 || st.size() < pops) return false;
        for (int k = 0; k < pops; k++) st.remove(st.size() - 1);
        for (int k = 0; k < pushes; k++) st.add(0);
        return true;
    }

    static int popCount(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 182 || op == 183 || op == 185) return 1 + slotSpan(ins.desc());
        if (op == 184) return slotSpan(ins.desc());
        if (op == 179 || op == 181) {
            return (("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 2 : 1) + (op == 181 ? 1 : 0);
        }
        if (op == 197) return ins.intVal();
        return switch (op) {
            case 0, 1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20,
                    21,22,23,24,25, 26,27,28,29,30,31,32,33,34,35,36,37,38,39,40,41,
                    43,44,45, 132, 167,177,178,187,200 -> 0;
            case 54,56,58, 59,60,61,62, 67,68,69,70, 75,76,77,78, 87,
                    116,118, 133,134,135,139,140,141,145,146,147,
                    153,154,155,156,157,158, 170,171, 172,174,176, 180,
                    188,189,190,191,192,193,194,195,198,199 -> 1;
            case 46,47,48,49,50,51,52,53, 55,57, 63,64,65,66, 71,72,73,74, 88,
                    96,98,100,102,104,106,108,110,112,114, 117,119, 120,122,124,126,128,130,
                    136,137,138,142,143,144, 149,150, 159,160,161,162,163,164,165,166, 173,175 -> 2;
            case 79,81,83,84,85,86, 121,123,125 -> 3;
            case 80,82, 97,99,101,103,105,107,109,111,113,115, 127,129,131, 148,151,152 -> 4;
            default -> -1;
        };
    }

    static int pushCount(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op == 182 || op == 183 || op == 184 || op == 185) {
            char r = ins.desc().charAt(ins.desc().indexOf(')') + 1);
            return r == 'V' ? 0 : (r == 'J' || r == 'D') ? 2 : 1;
        }
        if (op == 178 || op == 180) return ("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 2 : 1;
        return switch (op) {
            case 0, 54,55,56,57,58, 59,60,61,62,63,64,65,66,67,68,69,70,71,72,73,74,75,76,77,78,
                    79,80,81,82,83,84,85,86, 87,88, 132,
                    153,154,155,156,157,158,159,160,161,162,163,164,165,166,
                    167,170,171,172,173,174,175,176,177, 179,181, 191,194,195,198,199,200 -> 0;
            case 9,10, 14,15, 20,22,24, 30,31,32,33, 38,39,40,41, 47,49,
                    97,99,101,103,105,107,109,111,113,115, 117,119, 121,123,125,127,129,131,
                    133,135,138,140,141,143 -> 2;
            default -> 1;
        };
    }
}
