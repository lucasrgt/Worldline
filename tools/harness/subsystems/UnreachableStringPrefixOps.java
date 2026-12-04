import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Field, invoke, load/store, stack, and special-call transfer helpers for
 * {@link UnreachableStringPrefixStep}.
 */
final class UnreachableStringPrefixOps {
    private static final Set<String> SAFE_MAP_OPS = Set.of("get", "put", "remove", "clear",
            "containsKey", "containsValue", "size", "isEmpty", "keySet", "values", "entrySet");
    private static final Set<String> SAFE_SET_OPS = Set.of(
            "iterator", "size", "isEmpty", "contains", "remove", "clear");
    private static final Set<String> SAFE_ITER_OPS = Set.of("hasNext", "next", "remove");
    private static final Set<String> EMPTY_MAP_CTORS = Set.of("()V", "(I)V", "(IF)V");

    private UnreachableStringPrefixOps() { }

    static int stepGetField(UnreachableClassFile.Insn ins, int op,
            List<UnreachableStringPrefixProofs.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            UnreachableStringPrefixProofs.State st) {
        if (op == 180 && !pop(stk, 1)) return -1;
        if ("J".equals(ins.desc()) || "D".equals(ins.desc())) {
            stk.add(UnreachableStringPrefixProofs.TOP); stk.add(UnreachableStringPrefixProofs.TOP); return 0;
        }
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        if (fk != null && "Ljava/lang/String;".equals(ins.desc())) {
            stk.add(st.fields.getOrDefault(fk, UnreachableStringPrefixProofs.BOT));
        } else if (fk != null && UnreachableStringPrefixProofs.isMapDesc(ins.desc())
                && !st.escapedMaps.contains(fk)) {
            stk.add(new UnreachableStringPrefixProofs.Val(
                    UnreachableStringPrefixProofs.Kind.MAP, Set.of(), true, fk));
        } else {
            stk.add(UnreachableStringPrefixProofs.TOP);
        }
        return 0;
    }

    static int stepPutField(UnreachableClassFile.Insn ins, int op,
            List<UnreachableStringPrefixProofs.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            UnreachableStringPrefixProofs.State st) {
        boolean w = "J".equals(ins.desc()) || "D".equals(ins.desc());
        var v = UnreachableStringPrefixProofs.TOP;
        if (w) { if (!pop(stk, 2)) return -1; }
        else { if (stk.isEmpty()) return -1; v = stk.remove(stk.size() - 1); }
        if (op == 181 && !pop(stk, 1)) return -1;
        st.escapeIfContainer(v);
        String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        if (fk != null && "Ljava/lang/String;".equals(ins.desc())) {
            st.joinField(fk, v);
        } else if (fk != null && UnreachableStringPrefixProofs.isMapDesc(ins.desc())
                && v.kind() != UnreachableStringPrefixProofs.Kind.NEW_MAP_INIT) {
            st.escapeMap(fk);
        }
        return 0;
    }

    static int stepInvoke(UnreachableClassFile.Insn ins, int op, int idx,
            List<UnreachableStringPrefixProofs.Val> stk, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> instantiated, Map<String, List<String>> dispatch,
            UnreachableStringPrefixProofs.State st,
            Map<Integer, UnreachableStringPrefixProofs.Val> startsWithRecv) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
        var args = new UnreachableStringPrefixProofs.Val[pds.size()];
        for (int a = pds.size() - 1; a >= 0; a--) {
            if ("J".equals(pds.get(a)) || "D".equals(pds.get(a))) {
                if (!pop(stk, 2)) return -1; args[a] = UnreachableStringPrefixProofs.TOP;
            } else {
                if (stk.isEmpty()) return -1; args[a] = stk.remove(stk.size() - 1);
            }
        }
        UnreachableStringPrefixProofs.Val recv = null;
        if (op != 184) {
            if (stk.isEmpty()) return -1;
            recv = stk.remove(stk.size() - 1);
        }
        for (var a : args) st.escapeIfContainer(a);
        if (op == 183 && "<init>".equals(ins.name())) { handleInit(ins, recv, args, stk); return 0; }
        if ("java/lang/String".equals(ins.owner()) && "startsWith".equals(ins.name())
                && "(Ljava/lang/String;)Z".equals(ins.desc()) && startsWithRecv != null) {
            var cur = startsWithRecv.get(idx);
            startsWithRecv.put(idx, cur == null ? recv : UnreachableStringPrefixProofs.join(cur, recv));
        }
        var special = evalSpecialCall(ins, recv, args, st);
        if (special != null) { pushRet(ins.desc(), special, stk); return 0; }
        if (recv != null) st.escapeIfContainer(recv);
        List<String> targets = UnreachableNonNullProofs.resolveTargets(
                ins, op, classes, instantiated, dispatch);
        for (int a = 0; a < pds.size(); a++) {
            if ("Ljava/lang/String;".equals(pds.get(a))) {
                for (String tk : targets) st.joinParam(tk + "#" + a, args[a]);
            }
        }
        String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
        if (!"V".equals(ret)) {
            var rv = UnreachableStringPrefixProofs.TOP;
            if ("Ljava/lang/String;".equals(ret) && classes.containsKey(ins.owner()) && !targets.isEmpty()) {
                rv = UnreachableStringPrefixProofs.BOT;
                for (String tk : targets) {
                    rv = UnreachableStringPrefixProofs.join(
                            rv, st.rets.getOrDefault(tk, UnreachableStringPrefixProofs.BOT));
                }
            }
            pushRet(ins.desc(), rv, stk);
        }
        return 0;
    }

    private static void handleInit(UnreachableClassFile.Insn ins,
            UnreachableStringPrefixProofs.Val recv, UnreachableStringPrefixProofs.Val[] args,
            List<UnreachableStringPrefixProofs.Val> stk) {
        if (stk.isEmpty() || recv == null) return;
        var top = stk.get(stk.size() - 1);
        if ("java/lang/StringBuilder".equals(ins.owner())
                && top.kind() == UnreachableStringPrefixProofs.Kind.SB_UNINIT) {
            if ("()V".equals(ins.desc()) || "(I)V".equals(ins.desc())) {
                stk.set(stk.size() - 1, UnreachableStringPrefixProofs.SB_EMPTY);
            } else if ("(Ljava/lang/String;)V".equals(ins.desc()) && args.length == 1) {
                stk.set(stk.size() - 1, UnreachableStringPrefixProofs.toSealedSb(args[0], false));
            } else {
                stk.set(stk.size() - 1, UnreachableStringPrefixProofs.TOP);
            }
        } else if (UnreachableStringPrefixProofs.isEmptyMapClass(ins.owner())
                && top.kind() == UnreachableStringPrefixProofs.Kind.NEW_MAP_UNINIT) {
            stk.set(stk.size() - 1, EMPTY_MAP_CTORS.contains(ins.desc())
                    ? UnreachableStringPrefixProofs.NEW_MAP_INIT : UnreachableStringPrefixProofs.TOP);
        }
    }

    private static UnreachableStringPrefixProofs.Val evalSpecialCall(UnreachableClassFile.Insn ins,
            UnreachableStringPrefixProofs.Val recv, UnreachableStringPrefixProofs.Val[] args,
            UnreachableStringPrefixProofs.State st) {
        if ("java/lang/String".equals(ins.owner()) && "valueOf".equals(ins.name())
                && ("(Ljava/lang/Object;)Ljava/lang/String;".equals(ins.desc())
                        || "(Ljava/lang/String;)Ljava/lang/String;".equals(ins.desc()))) {
            return UnreachableStringPrefixProofs.withNullString(args[0]);
        }
        if ("java/lang/StringBuilder".equals(ins.owner()) && recv != null) {
            if ("append".equals(ins.name()) && ins.desc().endsWith(")Ljava/lang/StringBuilder;")) {
                if (recv.kind() == UnreachableStringPrefixProofs.Kind.SB_SEALED) return recv;
                if (recv.kind() == UnreachableStringPrefixProofs.Kind.SB_EMPTY && args.length == 1
                        && "(Ljava/lang/String;)Ljava/lang/StringBuilder;".equals(ins.desc())) {
                    return UnreachableStringPrefixProofs.toSealedSb(args[0], true);
                }
                return UnreachableStringPrefixProofs.TOP;
            }
            if ("toString".equals(ins.name()) && "()Ljava/lang/String;".equals(ins.desc())
                    && recv.kind() == UnreachableStringPrefixProofs.Kind.SB_SEALED) {
                return new UnreachableStringPrefixProofs.Val(
                        UnreachableStringPrefixProofs.Kind.STR, recv.pfxs(), true, null);
            }
            return null;
        }
        if (recv == null || recv.field() == null || st.escapedMaps.contains(recv.field())) return null;
        if (recv.kind() == UnreachableStringPrefixProofs.Kind.MAP) {
            if (!SAFE_MAP_OPS.contains(ins.name())) { st.escapeMap(recv.field()); return null; }
            if ("put".equals(ins.name()) && args.length == 2) st.joinMapKey(recv.field(), args[0]);
            if ("keySet".equals(ins.name()) && "()Ljava/util/Set;".equals(ins.desc())) {
                return new UnreachableStringPrefixProofs.Val(
                        UnreachableStringPrefixProofs.Kind.KEYSET, Set.of(), true, recv.field());
            }
            return UnreachableStringPrefixProofs.TOP;
        }
        if (recv.kind() == UnreachableStringPrefixProofs.Kind.KEYSET) {
            if (!SAFE_SET_OPS.contains(ins.name())) { st.escapeMap(recv.field()); return null; }
            if ("iterator".equals(ins.name()) && "()Ljava/util/Iterator;".equals(ins.desc())) {
                return new UnreachableStringPrefixProofs.Val(
                        UnreachableStringPrefixProofs.Kind.KEYITER, Set.of(), true, recv.field());
            }
            return UnreachableStringPrefixProofs.TOP;
        }
        if (recv.kind() == UnreachableStringPrefixProofs.Kind.KEYITER) {
            if (!SAFE_ITER_OPS.contains(ins.name())) { st.escapeMap(recv.field()); return null; }
            if ("next".equals(ins.name()) && "()Ljava/lang/Object;".equals(ins.desc())) {
                return st.mapKeys.getOrDefault(recv.field(), UnreachableStringPrefixProofs.BOT);
            }
            return UnreachableStringPrefixProofs.TOP;
        }
        return null;
    }

    static int stepLoad(UnreachableClassFile.Insn ins, int op,
            UnreachableStringPrefixProofs.Val[] loc, List<UnreachableStringPrefixProofs.Val> stk) {
        if (op == 25 || (op >= 42 && op <= 45)) {
            int s = op == 25 ? ins.intVal() : op - 42;
            if (s < 0 || s >= loc.length) return -1;
            stk.add(loc[s]); return 0;
        }
        stk.add(UnreachableStringPrefixProofs.TOP);
        if (op == 22 || op == 24 || (op >= 30 && op <= 33) || (op >= 38 && op <= 41)) {
            stk.add(UnreachableStringPrefixProofs.TOP);
        }
        return 0;
    }

    static int stepStore(UnreachableClassFile.Insn ins, int op,
            UnreachableStringPrefixProofs.Val[] loc, List<UnreachableStringPrefixProofs.Val> stk) {
        if (op == 58 || (op >= 75 && op <= 78)) {
            int s = op == 58 ? ins.intVal() : op - 75;
            if (stk.isEmpty() || s < 0 || s >= loc.length) return -1;
            var v = stk.remove(stk.size() - 1);
            loc[s] = isLinear(v) ? UnreachableStringPrefixProofs.TOP : v;
            return 0;
        }
        boolean w = op == 55 || op == 57 || (op >= 63 && op <= 66) || (op >= 71 && op <= 74);
        return pop(stk, w ? 2 : 1) ? 0 : -1;
    }

    static int stepStack(int op, List<UnreachableStringPrefixProofs.Val> stk) {
        int sz = stk.size();
        var top = UnreachableStringPrefixProofs.TOP;
        if (op == 89) {
            if (sz < 1) return -1;
            var v = stk.get(sz - 1);
            if (isLinearDupForbidden(v)) { stk.set(sz - 1, top); stk.add(top); } else stk.add(v);
            return 0;
        }
        if (op == 90 || op == 91) {
            int d = op == 90 ? 2 : 3;
            if (sz < d) return -1;
            var v = stk.get(sz - 1);
            if (isLinear(v)) { stk.set(sz - 1, top); stk.add(sz - d, top); } else stk.add(sz - d, v);
            return 0;
        }
        if (op == 92) {
            if (sz < 2) return -1;
            var a = stk.get(sz - 2); var b = stk.get(sz - 1);
            if (isLinear(a)) { stk.set(sz - 2, top); a = top; }
            if (isLinear(b)) { stk.set(sz - 1, top); b = top; }
            stk.add(a); stk.add(b); return 0;
        }
        if (sz < 2) return -1;
        var a = stk.get(sz - 1); var b = stk.get(sz - 2);
        stk.set(sz - 1, b); stk.set(sz - 2, a); return 0;
    }

    static void pushRet(String desc, UnreachableStringPrefixProofs.Val v,
            List<UnreachableStringPrefixProofs.Val> stk) {
        String ret = desc.substring(desc.indexOf(')') + 1);
        if ("V".equals(ret)) return;
        stk.add(v);
        if ("J".equals(ret) || "D".equals(ret)) stk.add(UnreachableStringPrefixProofs.TOP);
    }

    static boolean pop(List<UnreachableStringPrefixProofs.Val> stk, int n) {
        if (stk.size() < n) return false;
        for (int i = 0; i < n; i++) stk.remove(stk.size() - 1);
        return true;
    }

    private static boolean isLinear(UnreachableStringPrefixProofs.Val v) {
        var k = v.kind();
        return k == UnreachableStringPrefixProofs.Kind.SB_UNINIT
                || k == UnreachableStringPrefixProofs.Kind.SB_EMPTY
                || k == UnreachableStringPrefixProofs.Kind.SB_SEALED
                || k == UnreachableStringPrefixProofs.Kind.NEW_MAP_UNINIT
                || k == UnreachableStringPrefixProofs.Kind.NEW_MAP_INIT;
    }

    private static boolean isLinearDupForbidden(UnreachableStringPrefixProofs.Val v) {
        var k = v.kind();
        return k == UnreachableStringPrefixProofs.Kind.SB_EMPTY
                || k == UnreachableStringPrefixProofs.Kind.SB_SEALED
                || k == UnreachableStringPrefixProofs.Kind.NEW_MAP_INIT;
    }
}
