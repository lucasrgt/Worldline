import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Abstract stack/local value tracker for {@link UnreachableWrappedIfaceProofs}: verifies that a
 * wrapped interface instance never escapes through producers, relay callers, or holder methods.
 */
final class UnreachableWrappedIfaceStepper {
    static final int OTHER = 0, VAL = 1;

    private UnreachableWrappedIfaceStepper() { }

    static boolean checkExternalProducer(UnreachableClassFile.Mth m, String clsName,
            String iDesc, String cDesc) {
        String r = m.desc().substring(m.desc().indexOf(')') + 1);
        return (iDesc.equals(r) || cDesc.equals(r))
                && stepVal(null, m, clsName, -1, null, null, null, null, true);
    }

    static boolean scanHolder(String holder, UnreachableClassFile.Mth m, int pIdx, String iDesc,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> flds,
            Set<String> invoked, boolean isCtor) {
        int slot = isCtor && pIdx >= 0 ? slotOfParam(m.desc(), pIdx) : -1;
        return stepVal(holder, m, null, slot, iDesc, flds, invoked, classes, isCtor);
    }

    static boolean traceRelayToHolder(UnreachableClassFile.Mth m, String pOwner, String pSig,
            String iface, Map<String, UnreachableClassFile.Cls> classes,
            Set<UnreachableWrappedIfaceProofs.HolderParam> targets) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (n == 0 || UnreachableBounds.hasWide(insns)) return false;
        boolean[] valCall = new boolean[n];
        for (int i = 0; i < n; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if ((ins.op() == 182 || ins.op() == 185) && pSig.equals(ins.name() + ins.desc())
                    && UnreachableHierarchy.isSubtype(pOwner, ins.owner(), classes)) valCall[i] = true;
        }
        String iDesc = "L" + iface + ";";
        int[][] inLoc = new int[n][], inStk = new int[n][];
        Map<Integer, Integer> pcToIdx = pcMap(insns);
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = new int[UnreachableEscapeStepper.computeMaxLocals(m)];
        inStk[0] = new int[0]; q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            int[] loc = inLoc[i].clone();
            List<Integer> stk = toList(inStk[i]);
            if (!pushHandlers(m, ins, loc, pcToIdx, inLoc, inStk, q)) return false;
            int op = ins.op(), mode = 0;
            if (valCall[i]) {
                if (!popArgsAndRecv(ins, op, stk)) return false;
                stk.add(VAL);
            } else if (op == 183 && "<init>".equals(ins.name())) {
                int p = popInitCheck(ins, iDesc, stk);
                if (p == -2) return false;
                if (p >= 0) targets.add(new UnreachableWrappedIfaceProofs.HolderParam(
                        ins.owner(), ins.name() + ins.desc(), p));
            } else if ((mode = stepPlain(ins, op, loc, stk, null, null, null)) < 0) return false;
            if (mode != 1 && !propagate(ins, i, mode, loc, stk, pcToIdx, inLoc, inStk, q, n)) return false;
        }
        return true;
    }

    private static boolean stepVal(String holder, UnreachableClassFile.Mth m, String newCls,
            int pSlot, String iDesc, Set<String> flds, Set<String> invoked,
            Map<String, UnreachableClassFile.Cls> classes, boolean writeOk) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (n == 0 || UnreachableBounds.hasWide(insns)) return false;
        int[][] inLoc = new int[n][], inStk = new int[n][];
        Map<Integer, Integer> pcToIdx = pcMap(insns);
        int[] loc0 = new int[UnreachableEscapeStepper.computeMaxLocals(m)];
        if (pSlot >= 0 && pSlot < loc0.length) loc0[pSlot] = VAL;
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = loc0; inStk[0] = new int[0]; q.add(0);
        boolean sawRet = false;
        while (!q.isEmpty()) {
            int i = q.poll();
            UnreachableClassFile.Insn ins = insns.get(i);
            int[] loc = inLoc[i].clone();
            List<Integer> stk = toList(inStk[i]);
            if (!pushHandlers(m, ins, loc, pcToIdx, inLoc, inStk, q)) return false;
            int op = ins.op(), mode = 0;
            if (newCls != null && op == 187 && newCls.equals(ins.owner())) stk.add(VAL);
            else if (newCls != null && op == 183 && "<init>".equals(ins.name())
                    && newCls.equals(ins.owner())) { if (popInitSelf(ins, stk) < 0) return false; }
            else if (newCls != null && op == 176) {
                int v = pop1(stk); if (v < 0) return false; if (v == VAL) sawRet = true; mode = 1;
            } else if (holder != null && op == 180) {
                if (pop1(stk) != OTHER) return false;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                stk.add(fk != null && flds.contains(fk) ? VAL : OTHER);
                if ("J".equals(ins.desc()) || "D".equals(ins.desc())) stk.add(OTHER);
            } else if (holder != null && op == 181) {
                boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
                int v = w ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
                if (v < 0 || pop1(stk) != OTHER) return false;
                if (v == VAL) {
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (!writeOk || fk == null || !fk.startsWith(holder + "#")
                            || !iDesc.equals(ins.desc())) return false;
                    flds.add(fk);
                }
            } else if ((mode = stepPlain(ins, op, loc, stk, holder, iDesc, invoked)) < 0) return false;
            if (mode != 1 && !propagate(ins, i, mode, loc, stk, pcToIdx, inLoc, inStk, q, n)) return false;
        }
        return newCls == null || sawRet;
    }

    private static int stepPlain(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk,
            String holder, String iDesc, Set<String> invoked) {
        if (op == 0 || op == 132 || (op >= 116 && op <= 119) || op == 134
                || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) return 0;
        if (op == 133 || op == 135 || op == 140 || op == 141) { stk.add(OTHER); return 0; }
        if (op == 136 || op == 137 || op == 142 || op == 144) return pop(stk, 1) ? 0 : -1;
        if (op == 167 || op == 200 || op == 170 || op == 171) return (op >= 170 && !pop(stk, 1)) ? -1 : 2;
        if (op == 177) return 1;
        if (op >= 172 && op <= 175) return pop(stk, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        if (op == 176 || op == 191) return pop1(stk) == OTHER ? 1 : -1;
        if (op >= 1 && op <= 20) {
            stk.add(OTHER);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) stk.add(OTHER);
            return 0;
        }
        if (op >= 21 && op <= 45) return stepLoad(ins, op, loc, stk);
        if (op >= 54 && op <= 78) return stepStore(ins, op, loc, stk);
        if (op >= 46 && op <= 53) {
            if (!pop(stk, 2)) return -1;
            stk.add(OTHER); if (op == 47 || op == 49) stk.add(OTHER); return 0;
        }
        if (op >= 79 && op <= 86) {
            int v = (op == 80 || op == 82) ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            return (v != OTHER || !pop(stk, 2)) ? -1 : 0;
        }
        if (op == 87 || op == 88) return pop(stk, op == 88 ? 2 : 1) ? 0 : -1;
        if (op == 89) { if (stk.isEmpty()) return -1; stk.add(stk.get(stk.size() - 1)); return 0; }
        if ((op >= 96 && op <= 131) || (op >= 148 && op <= 152)) {
            int d = UnreachableEscapeStepper.arithDelta(op);
            if (!pop(stk, d >> 4)) return -1;
            for (int k = 0; k < (d & 15); k++) stk.add(OTHER);
            return 0;
        }
        if ((op >= 153 && op <= 158) || op == 198 || op == 199 || op == 194 || op == 195) {
            return pop(stk, 1) ? 0 : -1;
        }
        if (op >= 159 && op <= 166) return pop(stk, 2) ? 0 : -1;
        if (op == 187) { stk.add(OTHER); return 0; }
        if (op == 188 || op == 189) { if (!pop(stk, 1)) return -1; stk.add(OTHER); return 0; }
        if (op == 190 || op == 192 || op == 193) {
            if (pop1(stk) != OTHER) return -1; stk.add(OTHER); return 0;
        }
        if (op == 178 || op == 180) {
            if (op == 180 && pop1(stk) != OTHER) return -1;
            stk.add(OTHER); if ("J".equals(ins.desc()) || "D".equals(ins.desc())) stk.add(OTHER);
            return 0;
        }
        if (op == 179 || op == 181) {
            boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
            int v = w ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            return (v != OTHER || (op == 181 && pop1(stk) != OTHER)) ? -1 : 0;
        }
        if (op >= 182 && op <= 185) return stepInvoke(ins, op, stk, holder, iDesc, invoked);
        return -1;
    }

    private static int stepInvoke(UnreachableClassFile.Insn ins, int op, List<Integer> stk,
            String holder, String iDesc, Set<String> invoked) {
        if (!popArgs(ins.desc(), stk)) return -1;
        if (op != 184) {
            int r = pop1(stk);
            if (r < 0) return -1;
            if (r == VAL) {
                if (holder == null || op != 185 || !("L" + ins.owner() + ";").equals(iDesc)) return -1;
                invoked.add(ins.name() + ins.desc());
            }
        }
        String r = ins.desc().substring(ins.desc().indexOf(')') + 1);
        if (!"V".equals(r)) {
            stk.add(OTHER); if ("J".equals(r) || "D".equals(r)) stk.add(OTHER);
        }
        return 0;
    }

    private static int popInitSelf(UnreachableClassFile.Insn ins, List<Integer> stk) {
        return popArgs(ins.desc(), stk) && pop1(stk) == VAL ? 0 : -1;
    }

    private static int popInitCheck(UnreachableClassFile.Insn ins, String iDesc, List<Integer> stk) {
        int valIdx = -1;
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        for (int p = pds.size() - 1; p >= 0; p--) {
            String pd = pds.get(p);
            int v = ("J".equals(pd) || "D".equals(pd)) ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            if (v < 0) return -2;
            if (v == VAL) { if (!iDesc.equals(pd) || valIdx >= 0) return -2; valIdx = p; }
        }
        return pop1(stk) != OTHER ? -2 : valIdx;
    }

    private static boolean popArgsAndRecv(UnreachableClassFile.Insn ins, int op, List<Integer> stk) {
        return popArgs(ins.desc(), stk) && (op == 184 || pop1(stk) == OTHER);
    }

    private static boolean popArgs(String desc, List<Integer> stk) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(desc);
        for (int p = pds.size() - 1; p >= 0; p--) {
            String pd = pds.get(p);
            int v = ("J".equals(pd) || "D".equals(pd)) ? (pop(stk, 2) ? OTHER : -1) : pop1(stk);
            if (v != OTHER) return false;
        }
        return true;
    }

    private static int stepLoad(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        Integer as = UnreachableFreshInstanceProofs.aloadSlot(ins);
        if (as != null) { stk.add(as < loc.length ? loc[as] : OTHER); return 0; }
        stk.add(OTHER);
        if (op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)) stk.add(OTHER);
        return 0;
    }

    private static int stepStore(UnreachableClassFile.Insn ins, int op, int[] loc, List<Integer> stk) {
        Integer as = UnreachableFreshInstanceProofs.astoreSlot(ins);
        if (as != null) { int v = pop1(stk); if (v < 0) return -1; if (as < loc.length) loc[as] = v; return 0; }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(stk, w ? 2 : 1) ? 0 : -1;
    }

    private static boolean pushHandlers(UnreachableClassFile.Mth m, UnreachableClassFile.Insn ins,
            int[] loc, Map<Integer, Integer> pcToIdx, int[][] inLoc, int[][] inStk, Deque<Integer> q) {
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                Integer hi = pcToIdx.get(ex.handlerPc());
                if (hi != null && !merge(hi, loc, new int[] { OTHER }, inLoc, inStk, q)) return false;
            }
        }
        return true;
    }

    private static boolean propagate(UnreachableClassFile.Insn ins, int i, int mode, int[] loc,
            List<Integer> stk, Map<Integer, Integer> pcToIdx, int[][] inLoc, int[][] inStk,
            Deque<Integer> q, int n) {
        int[] outStk = new int[stk.size()];
        for (int k = 0; k < outStk.length; k++) outStk[k] = stk.get(k);
        if (ins.branchTargets() != null) {
            for (int tpc : ins.branchTargets()) {
                Integer ti = pcToIdx.get(tpc);
                if (ti == null || !merge(ti, loc, outStk, inLoc, inStk, q)) return false;
            }
        }
        return mode != 0 || i + 1 >= n || merge(i + 1, loc, outStk, inLoc, inStk, q);
    }

    private static boolean merge(int idx, int[] loc, int[] stk, int[][] inLoc, int[][] inStk, Deque<Integer> q) {
        if (inLoc[idx] == null) { inLoc[idx] = loc.clone(); inStk[idx] = stk.clone(); q.add(idx); return true; }
        if (inStk[idx].length != stk.length) return false;
        for (int k = 0; k < loc.length; k++) if (inLoc[idx][k] != loc[k]) return false;
        for (int k = 0; k < stk.length; k++) if (inStk[idx][k] != stk[k]) return false;
        return true;
    }

    private static Map<Integer, Integer> pcMap(List<UnreachableClassFile.Insn> insns) {
        Map<Integer, Integer> m = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) m.put(insns.get(i).pc(), i);
        return m;
    }

    private static List<Integer> toList(int[] a) {
        List<Integer> s = new ArrayList<>(a.length + 4); for (int v : a) s.add(v); return s;
    }

    private static int slotOfParam(String desc, int pIdx) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(desc); int s = 1;
        for (int i = 0; i < pIdx && i < pds.size(); i++) {
            s += ("J".equals(pds.get(i)) || "D".equals(pds.get(i))) ? 2 : 1;
        }
        return s;
    }

    private static boolean pop(List<Integer> s, int k) {
        if (s.size() < k) return false; for (int i = 0; i < k; i++) s.remove(s.size() - 1); return true;
    }

    private static int pop1(List<Integer> s) { return s.isEmpty() ? -1 : s.remove(s.size() - 1); }
}
