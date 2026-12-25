import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound CFG scanner for {@link UnreachableListElemProofs}: checks {@code this}-only non-escaping
 * {@code List} fields, collects constant element field values added per owner class, and checks
 * call arguments via {@link UnreachableListElemOps}.
 */
final class UnreachableListElemScan {
    static final Val OTHER = new Val(Kind.OTHER, 0, null, Map.of());
    static final Val THIS = new Val(Kind.THIS, 0, null, Map.of());
    static final Val NEW_LIST_UNINIT = new Val(Kind.NEW_LIST_UNINIT, 0, null, Map.of());
    static final Val NEW_LIST_INIT = new Val(Kind.NEW_LIST_INIT, 0, null, Map.of());

    private UnreachableListElemScan() { }

    static boolean scanMethod(String mkey, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatch,
            UnreachableCfg.CfgResult cfg, Map<String, Map<String, UnreachableListElemCtor.CtorVal>> ctorMap,
            Set<String> deadParamKeys, Set<String> candidateLists, ScanData data) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        int n = insns.size();
        if (cfg == null || n == 0 || UnreachableBounds.hasWide(insns)) {
            data.poisonAll(m, classes, instantiated, dispatch, candidateLists);
            return false;
        }
        Map<Integer, Integer> pcToIdx = indexPcs(insns);
        Val[] initLoc = new Val[UnreachableEscapeStepper.computeMaxLocals(m)];
        for (int k = 0; k < initLoc.length; k++) initLoc[k] = OTHER;
        if ((m.access() & UnreachableClassFile.ACC_STATIC) == 0 && initLoc.length > 0) initLoc[0] = THIS;
        Val[][] inLoc = new Val[n][], inStk = new Val[n][];
        Deque<Integer> q = new ArrayDeque<>();
        inLoc[0] = initLoc; inStk[0] = new Val[0]; q.add(0);
        while (!q.isEmpty()) {
            int i = q.poll();
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            Val[] preLoc = inLoc[i], loc = preLoc.clone();
            List<Val> stk = new ArrayList<>(inStk[i].length + 4);
            Collections.addAll(stk, inStk[i]);
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ins.pc() >= ex.startPc() && ins.pc() < ex.endPc()) {
                    Integer hi = pcToIdx.get(ex.handlerPc());
                    if (hi != null && cfg.live().get(hi)
                            && !merge(hi, preLoc, new Val[] { OTHER }, inLoc, inStk, q, data)) {
                        data.poisonAll(m, classes, instantiated, dispatch, candidateLists);
                        return false;
                    }
                }
            }
            int mode = stepSimple(ins, loc, stk, classes, ctorMap, deadParamKeys, candidateLists,
                    new Ctx(mkey, m, instantiated, dispatch), data);
            if (mode < 0) {
                data.poisonAll(m, classes, instantiated, dispatch, candidateLists);
                return false;
            }
            if (mode == 1) continue;
            if (!propagate(ins, i, n, mode, loc, stk, pcToIdx, cfg, inLoc, inStk, q, data)) {
                data.poisonAll(m, classes, instantiated, dispatch, candidateLists);
                return false;
            }
        }
        return true;
    }

    static int stepSimple(UnreachableClassFile.Insn ins, Val[] loc, List<Val> stk,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Map<String, UnreachableListElemCtor.CtorVal>> ctorMap,
            Set<String> deadParamKeys, Set<String> candLists, Ctx ctx, ScanData data) {
        int op = ins.op();
        if (op == 0 || op == 132 || (op >= 116 && op <= 119)
                || op == 134 || op == 138 || op == 139 || op == 143 || (op >= 145 && op <= 147)) return 0;
        if (op == 133 || op == 135 || op == 140 || op == 141) { stk.add(OTHER); return 0; }
        if (op == 136 || op == 137 || op == 142 || op == 144) return UnreachableListElemOps.pop(stk, 1) ? 0 : -1;
        if (op == 167 || op == 200 || op == 170 || op == 171) {
            return (op >= 170 && !UnreachableListElemOps.pop(stk, 1)) ? -1 : 2;
        }
        if (op == 177) return 1;
        if (op == 176) {
            if (stk.isEmpty()) return -1;
            Val v = stk.remove(stk.size() - 1);
            if (data != null && v.kind == Kind.THIS_LIST) data.badLists.add(v.str);
            return 1;
        }
        if ((op >= 172 && op <= 175) || op == 191) {
            return UnreachableListElemOps.pop(stk, (op == 173 || op == 175) ? 2 : 1) ? 1 : -1;
        }
        if (op >= 1 && op <= 20) {
            Integer ic = UnreachableHierarchy.intConstOf(ins);
            stk.add(ic != null ? new Val(Kind.INT_CONST, ic, null, Map.of()) : OTHER);
            if (op == 9 || op == 10 || op == 14 || op == 15 || op == 20) stk.add(OTHER);
            return 0;
        }
        if (op >= 21 && op <= 45) return UnreachableListElemOps.stepLoad(ins, op, loc, stk);
        if (op >= 54 && op <= 78) return UnreachableListElemOps.stepStore(ins, op, loc, stk, data);
        if (op >= 46 && op <= 53) {
            if (!UnreachableListElemOps.pop(stk, 2)) return -1; stk.add(OTHER);
            if (op == 47 || op == 49) stk.add(OTHER); return 0;
        }
        if (op >= 79 && op <= 86) {
            int s = (op == 80 || op == 82) ? 2 : 1;
            if (stk.size() < s + 2) return -1;
            if (op == 83 && data != null && stk.get(stk.size() - 1).kind == Kind.THIS_LIST) {
                data.badLists.add(stk.get(stk.size() - 1).str);
            }
            return UnreachableListElemOps.pop(stk, s + 2) ? 0 : -1;
        }
        if (op == 87 || op == 88) return UnreachableListElemOps.pop(stk, op == 88 ? 2 : 1) ? 0 : -1;
        if (op == 89 || op == 90 || op == 91 || op == 92 || op == 95) {
            return UnreachableListElemOps.stepStack(op, stk);
        }
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            boolean d2 = (op <= 115 && (op & 1) == 1) || op == 127 || op == 129 || op == 131;
            return UnreachableListElemOps.pop(stk, d2 ? 2 : 1) ? 0 : -1;
        }
        if (op == 148 || op == 151 || op == 152) {
            if (!UnreachableListElemOps.pop(stk, 4)) return -1; stk.add(OTHER); return 0;
        }
        if (op == 149 || op == 150) {
            if (!UnreachableListElemOps.pop(stk, 2)) return -1; stk.add(OTHER); return 0;
        }
        if ((op >= 153 && op <= 158) || op == 198 || op == 199) {
            return UnreachableListElemOps.pop(stk, 1) ? 0 : -1;
        }
        if (op >= 159 && op <= 166) return UnreachableListElemOps.pop(stk, 2) ? 0 : -1;
        if (op == 178 || op == 180) {
            return UnreachableListElemOps.stepGetField(ins, op, stk, classes, candLists, data);
        }
        if (op == 179 || op == 181) {
            return UnreachableListElemOps.stepPutField(ins, op, stk, classes, candLists, ctx, data);
        }
        if (op >= 182 && op <= 185) {
            return UnreachableListElemOps.stepInvoke(
                    ins, op, stk, classes, ctorMap, deadParamKeys, ctx, data);
        }
        if (op == 187) {
            stk.add(UnreachableListElemOps.EMPTY_LIST_CLASSES.contains(ins.owner())
                    ? NEW_LIST_UNINIT : new Val(Kind.NEW_OBJ, 0, ins.owner(), Map.of()));
            return 0;
        }
        if (op == 188 || op == 189 || op == 190 || op == 193) {
            if (!UnreachableListElemOps.pop(stk, 1)) return -1; stk.add(OTHER); return 0;
        }
        if (op == 192) return stk.isEmpty() ? -1 : 0;
        if (op == 194 || op == 195) return UnreachableListElemOps.pop(stk, 1) ? 0 : -1;
        if (op == 197) {
            if (!UnreachableListElemOps.pop(stk, ins.intVal())) return -1; stk.add(OTHER); return 0;
        }
        return -1;
    }

    static boolean propagate(UnreachableClassFile.Insn ins, int i, int n, int mode, Val[] loc,
            List<Val> stk, Map<Integer, Integer> pcToIdx, UnreachableCfg.CfgResult cfg,
            Val[][] inLoc, Val[][] inStk, Deque<Integer> q, ScanData data) {
        Val[] outS = stk.toArray(new Val[0]);
        if (ins.branchTargets() != null) {
            for (int tpc : ins.branchTargets()) {
                Integer ti = pcToIdx.get(tpc);
                if (ti == null || (cfg.live().get(ti) && !merge(ti, loc, outS, inLoc, inStk, q, data))) {
                    return false;
                }
            }
        }
        return mode != 0 || i + 1 >= n || !cfg.live().get(i + 1)
                || merge(i + 1, loc, outS, inLoc, inStk, q, data);
    }

    private static boolean merge(int idx, Val[] loc, Val[] stk, Val[][] inLoc, Val[][] inStk,
            Deque<Integer> q, ScanData data) {
        if (inLoc[idx] == null) { inLoc[idx] = loc.clone(); inStk[idx] = stk.clone(); q.add(idx); return true; }
        if (inStk[idx].length != stk.length) return false;
        boolean ch = false;
        for (int k = 0; k < loc.length; k++) {
            if (!inLoc[idx][k].equals(loc[k])) {
                poisonList(inLoc[idx][k], data); poisonList(loc[k], data);
                if (inLoc[idx][k] != OTHER) { inLoc[idx][k] = OTHER; ch = true; }
            }
        }
        for (int k = 0; k < stk.length; k++) {
            if (!inStk[idx][k].equals(stk[k])) {
                poisonList(inStk[idx][k], data); poisonList(stk[k], data);
                if (inStk[idx][k] != OTHER) { inStk[idx][k] = OTHER; ch = true; }
            }
        }
        if (ch) q.add(idx);
        return true;
    }

    private static void poisonList(Val v, ScanData data) {
        if (data != null && v.kind == Kind.THIS_LIST) data.badLists.add(v.str);
    }

    static Map<Integer, Integer> indexPcs(List<UnreachableClassFile.Insn> insns) {
        Map<Integer, Integer> m = new HashMap<>(insns.size() * 2);
        for (int i = 0; i < insns.size(); i++) m.put(insns.get(i).pc(), i);
        return m;
    }

    enum Kind { OTHER, THIS, PARAM, INT_CONST, NEW_LIST_UNINIT, NEW_LIST_INIT, THIS_LIST,
            LIST_ITER, LIST_ELEM, NEW_OBJ, OBJ_CONSTS }
    record Val(Kind kind, int intVal, String str, Map<String, Integer> consts) { }
    record Ctx(String mkey, UnreachableClassFile.Mth m, Set<String> instantiated,
            Map<String, List<String>> dispatch) { }

    static final class ScanData {
        final Set<String> badLists = new HashSet<>();
        final Map<String, List<Val>> addsByOwnerList = new HashMap<>();
        final Map<String, Set<String>> callListSources = new HashMap<>();
        final Set<String> badCallTargets = new HashSet<>();

        void recordAdd(String owner, String lk, Val elem) {
            addsByOwnerList.computeIfAbsent(owner + "|" + lk, k -> new ArrayList<>()).add(elem);
        }
        void recordCall(Val recv, Val arg, List<String> targets) {
            if (recv != null && recv.kind == Kind.THIS && arg.kind == Kind.LIST_ELEM) {
                for (String tk : targets) {
                    callListSources.computeIfAbsent(tk, k -> new LinkedHashSet<>()).add(arg.str);
                }
            } else badCallTargets.addAll(targets);
        }
        void poisonAll(UnreachableClassFile.Mth m, Map<String, UnreachableClassFile.Cls> classes,
                Set<String> instantiated, Map<String, List<String>> dispatch, Set<String> candLists) {
            for (UnreachableClassFile.Insn ins : m.insns()) {
                int op = ins.op();
                if (op == 180 || op == 181) {
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null && candLists.contains(fk)) badLists.add(fk);
                } else if (op == 182 || op == 183 || op == 185) {
                    badCallTargets.addAll(UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch));
                }
            }
        }
    }
}
