import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Field, invocation, load/store, and stack transfer helpers for {@link UnreachableListElemScan}. */
final class UnreachableListElemOps {
    private static final Set<String> SAFE_LIST_READS = Set.of(
            "clear", "size", "isEmpty", "get", "iterator", "remove");
    static final Set<String> EMPTY_LIST_CLASSES = Set.of(
            "java/util/ArrayList", "java/util/LinkedList");
    private static final Set<String> EMPTY_LIST_CTORS = Set.of("()V", "(I)V");

    private UnreachableListElemOps() { }

    static int stepGetField(UnreachableClassFile.Insn ins, int op,
            List<UnreachableListElemScan.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> candLists, UnreachableListElemScan.ScanData data) {
        UnreachableListElemScan.Val recv = null;
        if (op == 180) { if (stk.isEmpty()) return -1; recv = stk.remove(stk.size() - 1); }
        if ("J".equals(ins.desc()) || "D".equals(ins.desc())) {
            stk.add(UnreachableListElemScan.OTHER); stk.add(UnreachableListElemScan.OTHER); return 0;
        }
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        if (data != null && fk != null && candLists.contains(fk)) {
            if (recv != null && recv.kind() == UnreachableListElemScan.Kind.THIS) {
                stk.add(new UnreachableListElemScan.Val(
                        UnreachableListElemScan.Kind.THIS_LIST, 0, fk, Map.of()));
            } else {
                data.badLists.add(fk); stk.add(UnreachableListElemScan.OTHER);
            }
        } else stk.add(UnreachableListElemScan.OTHER);
        return 0;
    }

    static int stepPutField(UnreachableClassFile.Insn ins, int op,
            List<UnreachableListElemScan.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> candLists, UnreachableListElemScan.Ctx ctx,
            UnreachableListElemScan.ScanData data) {
        boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
        var v = UnreachableListElemScan.OTHER;
        UnreachableListElemScan.Val r = null;
        if (w) { if (!pop(stk, 2)) return -1; }
        else { if (stk.isEmpty()) return -1; v = stk.remove(stk.size() - 1); }
        if (op == 181) { if (stk.isEmpty()) return -1; r = stk.remove(stk.size() - 1); }
        if (data != null && v.kind() == UnreachableListElemScan.Kind.THIS_LIST) data.badLists.add(v.str());
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        if (data != null && fk != null && candLists.contains(fk)) {
            if (op != 181 || r == null || r.kind() != UnreachableListElemScan.Kind.THIS
                    || v.kind() != UnreachableListElemScan.Kind.NEW_LIST_INIT
                    || ctx == null || !"<init>".equals(ctx.m().name())) {
                data.badLists.add(fk);
            }
        }
        return 0;
    }

    static int stepInvoke(UnreachableClassFile.Insn ins, int op, List<UnreachableListElemScan.Val> stk,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Map<String, UnreachableListElemCtor.CtorVal>> ctorMap,
            Set<String> deadParamKeys, UnreachableListElemScan.Ctx ctx,
            UnreachableListElemScan.ScanData data) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        var args = new UnreachableListElemScan.Val[pds.size()];
        for (int a = pds.size() - 1; a >= 0; a--) {
            if ("J".equals(pds.get(a)) || "D".equals(pds.get(a))) {
                if (!pop(stk, 2)) return -1; args[a] = UnreachableListElemScan.OTHER;
            } else {
                if (stk.isEmpty()) return -1; args[a] = stk.remove(stk.size() - 1);
            }
        }
        UnreachableListElemScan.Val recv = null;
        if (op != 184) { if (stk.isEmpty()) return -1; recv = stk.remove(stk.size() - 1); }
        if (data != null && ctx != null) {
            List<String> targets = UnreachableNonNullProofs.resolveTargets(
                    ins, op, classes, ctx.instantiated(), ctx.dispatch());
            for (int a = 0; a < args.length; a++) {
                if (args[a].kind() == UnreachableListElemScan.Kind.THIS_LIST
                        && !allDeadParam(targets, a, deadParamKeys)) {
                    data.badLists.add(args[a].str());
                }
            }
            if (op == 183 && "<init>".equals(ins.name())) {
                handleNewInit(ins, args, stk, ctorMap); return 0;
            }
            if (recv != null && recv.kind() == UnreachableListElemScan.Kind.THIS_LIST) {
                pushRet(ins.desc(), handleListOp(ins, recv.str(), args, ctx, data), stk); return 0;
            }
            if (recv != null && recv.kind() == UnreachableListElemScan.Kind.LIST_ITER
                    && "next".equals(ins.name()) && "()Ljava/lang/Object;".equals(ins.desc())) {
                pushRet(ins.desc(), new UnreachableListElemScan.Val(
                        UnreachableListElemScan.Kind.LIST_ELEM, 0, recv.str(), Map.of()), stk);
                return 0;
            }
            if ((op == 182 || op == 183 || op == 185) && args.length == 1 && pds.get(0).startsWith("L")) {
                data.recordCall(recv, args[0], targets);
            }
        }
        pushRet(ins.desc(), UnreachableListElemScan.OTHER, stk);
        return 0;
    }

    private static void handleNewInit(UnreachableClassFile.Insn ins,
            UnreachableListElemScan.Val[] args, List<UnreachableListElemScan.Val> stk,
            Map<String, Map<String, UnreachableListElemCtor.CtorVal>> ctorMap) {
        if (stk.isEmpty()) return;
        var top = stk.get(stk.size() - 1);
        if (EMPTY_LIST_CLASSES.contains(ins.owner())
                && top.kind() == UnreachableListElemScan.Kind.NEW_LIST_UNINIT) {
            stk.set(stk.size() - 1, EMPTY_LIST_CTORS.contains(ins.desc())
                    ? UnreachableListElemScan.NEW_LIST_INIT : UnreachableListElemScan.OTHER);
        } else if (top.kind() == UnreachableListElemScan.Kind.NEW_OBJ && ins.owner().equals(top.str())) {
            var cm = ctorMap.get(ins.owner() + "#<init>" + ins.desc());
            Map<String, Integer> consts = new HashMap<>();
            if (cm != null) {
                for (var e : cm.entrySet()) {
                    var cv = e.getValue();
                    if (!cv.isParam()) consts.put(e.getKey(), cv.val());
                    else if (cv.val() < args.length
                            && args[cv.val()].kind() == UnreachableListElemScan.Kind.INT_CONST) {
                        consts.put(e.getKey(), args[cv.val()].intVal());
                    }
                }
            }
            stk.set(stk.size() - 1, consts.isEmpty() ? UnreachableListElemScan.OTHER
                    : new UnreachableListElemScan.Val(
                            UnreachableListElemScan.Kind.OBJ_CONSTS, 0, ins.owner(), Map.copyOf(consts)));
        }
    }

    private static UnreachableListElemScan.Val handleListOp(UnreachableClassFile.Insn ins, String lk,
            UnreachableListElemScan.Val[] args, UnreachableListElemScan.Ctx ctx,
            UnreachableListElemScan.ScanData data) {
        if ("add".equals(ins.name()) && "(Ljava/lang/Object;)Z".equals(ins.desc()) && args.length == 1) {
            data.recordAdd(ctx.mkey().substring(0, ctx.mkey().indexOf('#')), lk, args[0]);
            return UnreachableListElemScan.OTHER;
        }
        if (!SAFE_LIST_READS.contains(ins.name())) {
            data.badLists.add(lk); return UnreachableListElemScan.OTHER;
        }
        if ("get".equals(ins.name()) && "(I)Ljava/lang/Object;".equals(ins.desc())) {
            return new UnreachableListElemScan.Val(UnreachableListElemScan.Kind.LIST_ELEM, 0, lk, Map.of());
        }
        if ("iterator".equals(ins.name()) && "()Ljava/util/Iterator;".equals(ins.desc())) {
            return new UnreachableListElemScan.Val(UnreachableListElemScan.Kind.LIST_ITER, 0, lk, Map.of());
        }
        return UnreachableListElemScan.OTHER;
    }

    private static boolean allDeadParam(List<String> targets, int argIdx, Set<String> deadParamKeys) {
        if (targets.isEmpty()) return false;
        for (String tk : targets) if (!deadParamKeys.contains(tk + "#" + argIdx)) return false;
        return true;
    }

    static int stepLoad(UnreachableClassFile.Insn ins, int op,
            UnreachableListElemScan.Val[] loc, List<UnreachableListElemScan.Val> stk) {
        if (op == 25 || (op >= 42 && op <= 45) || op == 21 || (op >= 26 && op <= 29)) {
            int s = (op == 25 || op == 21) ? ins.intVal() : (op >= 42 ? op - 42 : op - 26);
            if (s < 0 || s >= loc.length) return -1;
            stk.add(loc[s]); return 0;
        }
        stk.add(UnreachableListElemScan.OTHER);
        if (op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)) {
            stk.add(UnreachableListElemScan.OTHER);
        }
        return 0;
    }

    static int stepStore(UnreachableClassFile.Insn ins, int op, UnreachableListElemScan.Val[] loc,
            List<UnreachableListElemScan.Val> stk, UnreachableListElemScan.ScanData data) {
        if (op == 58 || (op >= 75 && op <= 78) || op == 54 || (op >= 59 && op <= 62)) {
            int s = (op == 58 || op == 54) ? ins.intVal() : (op >= 75 ? op - 75 : op - 59);
            if (stk.isEmpty() || s < 0 || s >= loc.length) return -1;
            var v = stk.remove(stk.size() - 1);
            if (data != null && v.kind() == UnreachableListElemScan.Kind.THIS_LIST) {
                data.badLists.add(v.str()); loc[s] = UnreachableListElemScan.OTHER;
            } else {
                loc[s] = v.kind() == UnreachableListElemScan.Kind.NEW_LIST_INIT
                        ? UnreachableListElemScan.OTHER : v;
            }
            return 0;
        }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(stk, w ? 2 : 1) ? 0 : -1;
    }

    static int stepStack(int op, List<UnreachableListElemScan.Val> stk) {
        int sz = stk.size();
        var other = UnreachableListElemScan.OTHER;
        if (op == 89) {
            if (sz < 1) return -1;
            var v = stk.get(sz - 1);
            if (v.kind() == UnreachableListElemScan.Kind.NEW_LIST_INIT) {
                stk.set(sz - 1, other); stk.add(other);
            } else stk.add(v);
            return 0;
        }
        if (op == 90 || op == 91) {
            int d = op == 90 ? 2 : 3;
            if (sz < d) return -1;
            var v = stk.get(sz - 1);
            if (v.kind() == UnreachableListElemScan.Kind.NEW_LIST_INIT) {
                stk.set(sz - 1, other); stk.add(sz - d, other);
            } else stk.add(sz - d, v);
            return 0;
        }
        if (op == 92) {
            if (sz < 2) return -1;
            stk.add(stk.get(sz - 2)); stk.add(stk.get(sz - 1)); return 0;
        }
        if (sz < 2) return -1;
        var a = stk.get(sz - 1); var b = stk.get(sz - 2);
        stk.set(sz - 1, b); stk.set(sz - 2, a); return 0;
    }

    static void pushRet(String desc, UnreachableListElemScan.Val v,
            List<UnreachableListElemScan.Val> stk) {
        String ret = desc.substring(desc.indexOf(')') + 1);
        if ("V".equals(ret)) return;
        stk.add(v); if ("J".equals(ret) || "D".equals(ret)) stk.add(UnreachableListElemScan.OTHER);
    }

    static boolean pop(List<UnreachableListElemScan.Val> stk, int n) {
        if (stk.size() < n) return false;
        for (int i = 0; i < n; i++) stk.remove(stk.size() - 1);
        return true;
    }
}
