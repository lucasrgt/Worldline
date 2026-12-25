import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR {@code String} prefix dataflow proof: tracks guaranteed non-null prefixes across
 * literals, {@code String} fields/parameters/returns, linear {@code StringBuilder} chains, and
 * non-escaping {@code Map} key sets, eliminating provably impossible {@code String.startsWith(LDC)}
 * branch guards.
 */
final class UnreachableStringPrefixProofs {
    static final int MAX_PFX = 8, MAX_SET = 64;
    static final Val TOP = new Val(Kind.TOP, Set.of(), false, null);
    static final Val BOT = new Val(Kind.STR, Set.of(), false, null);
    static final Val NEW_MAP_UNINIT = new Val(Kind.NEW_MAP_UNINIT, Set.of(), true, null);
    static final Val NEW_MAP_INIT = new Val(Kind.NEW_MAP_INIT, Set.of(), true, null);
    static final Val SB_UNINIT = new Val(Kind.SB_UNINIT, Set.of(), true, null);
    static final Val SB_EMPTY = new Val(Kind.SB_EMPTY, Set.of(), true, null);

    private UnreachableStringPrefixProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        State st = new State();
        seedEntries(classes, reachable, ldcClasses, st);
        Map<String, List<String>> dispatch = new HashMap<>();
        Map<String, Set<String>> strReaders = new HashMap<>(), mapReaders = new HashMap<>(),
                retCallers = new HashMap<>();
        indexDeps(classes, reachable, instantiated, dispatch, strReaders, mapReaders, retCallers);
        Set<String> dirty = new HashSet<>(reachable);
        for (int iter = 0; iter < 24 && !dirty.isEmpty(); iter++) {
            st.clearChanged();
            for (String mkey : dirty) {
                UnreachableStringPrefixStep.step(
                        mkey, classes, instantiated, dispatch, cfgs.get(mkey), st, null);
            }
            Set<String> next = new HashSet<>();
            for (String fk : st.changedFields) next.addAll(strReaders.getOrDefault(fk, Set.of()));
            for (String fk : st.changedMaps) next.addAll(mapReaders.getOrDefault(fk, Set.of()));
            for (String pk : st.changedParams) next.add(pk.substring(0, pk.lastIndexOf('#')));
            for (String rk : st.changedRets) next.addAll(retCallers.getOrDefault(rk, Set.of()));
            dirty = next;
        }
        if (!dirty.isEmpty()) return;
        emitGuards(classes, reachable, instantiated, dispatch, cfgs, st, out);
    }

    private static void emitGuards(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Map<String, List<String>> dispatch,
            Map<String, UnreachableCfg.CfgResult> cfgs, State st,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || !hasLiveStartsWith(m.insns(), cfg)) continue;
            Map<Integer, Val> recvs = new LinkedHashMap<>();
            if (!UnreachableStringPrefixStep.step(mkey, classes, instantiated, dispatch, cfg, st, recvs)) {
                continue;
            }
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (Map.Entry<Integer, Val> e : recvs.entrySet()) {
                int idx = e.getKey();
                Val rv = e.getValue();
                if (rv == null || rv.kind() != Kind.STR || rv.pfxs().isEmpty()) continue;
                if (idx <= 0 || idx + 1 >= insns.size()) continue;
                if (targets.contains(insns.get(idx).pc()) || targets.contains(insns.get(idx + 1).pc())) {
                    continue;
                }
                String q = insns.get(idx - 1).strConst();
                UnreachableClassFile.Insn br = insns.get(idx + 1);
                if (q == null || q.isEmpty() || (br.op() != 153 && br.op() != 154)) continue;
                if (allIncompatible(rv.pfxs(), q)) {
                    out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putIfAbsent(idx + 1,
                            new UnreachableCfg.GuardReason("string-prefix", sanitize(q), br.op() == 153));
                }
            }
        }
    }

    private static boolean allIncompatible(Set<String> pfxs, String q) {
        for (String p : pfxs) {
            if (p.isEmpty() || p.startsWith(q) || q.startsWith(p)) return false;
        }
        return true;
    }

    private static boolean hasLiveStartsWith(List<UnreachableClassFile.Insn> insns,
            UnreachableCfg.CfgResult cfg) {
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (cfg.live().get(i) && ins.op() == 182 && "java/lang/String".equals(ins.owner())
                    && "startsWith".equals(ins.name()) && "(Ljava/lang/String;)Z".equals(ins.desc())) {
                return true;
            }
        }
        return false;
    }

    private static void seedEntries(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> ldcClasses, State st) {
        for (String mkey : reachable) {
            String owner = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            if (m.desc().endsWith(")Ljava/lang/String;")
                    && ((m.access() & (UnreachableClassFile.ACC_ABSTRACT
                            | UnreachableClassFile.ACC_NATIVE)) != 0
                            || UnreachableAnalyzer.isThirdParty(owner))) {
                st.rets.put(mkey, TOP);
            }
            boolean entry = UnreachableAnalyzer.isThirdParty(owner)
                    || ("main".equals(m.name()) && "([Ljava/lang/String;)V".equals(m.desc()))
                    || ("<init>".equals(m.name()) && ldcClasses.contains(owner))
                    || UnreachableHierarchy.isSubtype(owner, "java/applet/Applet", classes)
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes);
            if (!entry) continue;
            List<String> pds = UnreachableRefFieldProofs.paramDescs(m.desc());
            for (int p = 0; p < pds.size(); p++) {
                if ("Ljava/lang/String;".equals(pds.get(p))) st.params.put(mkey + "#" + p, TOP);
            }
        }
    }

    private static void indexDeps(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, List<String>> dispatch,
            Map<String, Set<String>> strReaders, Map<String, Set<String>> mapReaders,
            Map<String, Set<String>> retCallers) {
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                int op = ins.op();
                if (op == 178 || op == 180) {
                    String fk = UnreachableHierarchy.resolveField(
                            ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk == null) continue;
                    if ("Ljava/lang/String;".equals(ins.desc())) {
                        strReaders.computeIfAbsent(fk, k -> new HashSet<>()).add(mkey);
                    } else if (isMapDesc(ins.desc())) {
                        mapReaders.computeIfAbsent(fk, k -> new HashSet<>()).add(mkey);
                    }
                } else if (op >= 182 && op <= 185 && ins.desc().endsWith(")Ljava/lang/String;")) {
                    for (String tk : UnreachableNonNullProofs.resolveTargets(
                            ins, op, classes, instantiated, dispatch)) {
                        retCallers.computeIfAbsent(tk, k -> new HashSet<>()).add(mkey);
                    }
                }
            }
        }
    }

    static Val literal(String s) {
        String p = s.length() > MAX_PFX ? s.substring(0, MAX_PFX) : s;
        return p.isEmpty() ? TOP : new Val(Kind.STR, Set.of(p), true, null);
    }

    static Val toSealedSb(Val arg, boolean nullAppendsLiteral) {
        if (arg.kind() != Kind.STR) return TOP;
        Set<String> s = new LinkedHashSet<>(arg.pfxs());
        if (nullAppendsLiteral && !arg.nonNull()) s.add("null");
        if (s.isEmpty() || s.contains("") || s.size() > MAX_SET) return TOP;
        return new Val(Kind.SB_SEALED, Set.copyOf(s), true, null);
    }

    static Val withNullString(Val arg) {
        if (arg.kind() != Kind.STR) return TOP;
        if (arg.nonNull()) return arg;
        Set<String> s = new LinkedHashSet<>(arg.pfxs());
        s.add("null");
        if (s.size() > MAX_SET) return TOP;
        return new Val(Kind.STR, Set.copyOf(s), true, null);
    }

    static Val join(Val a, Val b) {
        if (a == null || a.equals(b)) return b;
        if (b == null) return a;
        if (a.kind() == Kind.TOP || b.kind() == Kind.TOP) return TOP;
        if (a.kind() == Kind.STR && b.kind() == Kind.STR) {
            if (a.pfxs().isEmpty()) return new Val(Kind.STR, b.pfxs(), a.nonNull() && b.nonNull(), null);
            if (b.pfxs().isEmpty()) return new Val(Kind.STR, a.pfxs(), a.nonNull() && b.nonNull(), null);
            Set<String> u = new LinkedHashSet<>(a.pfxs());
            u.addAll(b.pfxs());
            if (u.size() > MAX_SET) return TOP;
            return new Val(Kind.STR, Set.copyOf(u), a.nonNull() && b.nonNull(), null);
        }
        return TOP;
    }

    static void poisonMethod(String mkey, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> instantiated,
            Map<String, List<String>> dispatch, State st) {
        if (m.desc().endsWith(")Ljava/lang/String;")) st.joinRet(mkey, TOP);
        for (UnreachableClassFile.Insn ins : m.insns()) {
            int op = ins.op();
            if (op >= 178 && op <= 181) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null && isMapDesc(ins.desc())) st.escapeMap(fk);
                if (fk != null && (op == 179 || op == 181) && "Ljava/lang/String;".equals(ins.desc())) {
                    st.joinField(fk, TOP);
                }
            } else if (op >= 182 && op <= 185) {
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                for (int a = 0; a < pds.size(); a++) {
                    if ("Ljava/lang/String;".equals(pds.get(a))) {
                        for (String tk : ts) st.joinParam(tk + "#" + a, TOP);
                    }
                }
            }
        }
    }

    static boolean isMapDesc(String d) {
        return "Ljava/util/Map;".equals(d) || "Ljava/util/HashMap;".equals(d)
                || "Ljava/util/LinkedHashMap;".equals(d) || "Ljava/util/TreeMap;".equals(d);
    }

    static boolean isEmptyMapClass(String c) {
        return "java/util/HashMap".equals(c) || "java/util/LinkedHashMap".equals(c)
                || "java/util/TreeMap".equals(c);
    }

    private static String sanitize(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c > 0x20 && c < 0x7F && c != ':') sb.append(c);
            else sb.append(String.format("\\u%04x", (int) c));
        }
        return sb.toString();
    }

    enum Kind { TOP, STR, SB_UNINIT, SB_EMPTY, SB_SEALED, NEW_MAP_UNINIT, NEW_MAP_INIT, MAP, KEYSET, KEYITER }

    record Val(Kind kind, Set<String> pfxs, boolean nonNull, String field) { }

    static final class State {
        final Map<String, Val> fields = new HashMap<>(), params = new HashMap<>(),
                rets = new HashMap<>(), mapKeys = new HashMap<>();
        final Set<String> escapedMaps = new LinkedHashSet<>();
        final Set<String> changedFields = new LinkedHashSet<>(), changedParams = new LinkedHashSet<>(),
                changedRets = new LinkedHashSet<>(), changedMaps = new LinkedHashSet<>();

        void clearChanged() {
            changedFields.clear(); changedParams.clear(); changedRets.clear(); changedMaps.clear();
        }
        void joinField(String fk, Val v) {
            Val cur = fields.getOrDefault(fk, BOT), next = join(cur, toStr(v));
            if (!next.equals(cur)) { fields.put(fk, next); changedFields.add(fk); }
        }
        void joinParam(String pk, Val v) {
            Val cur = params.getOrDefault(pk, BOT), next = join(cur, toStr(v));
            if (!next.equals(cur)) { params.put(pk, next); changedParams.add(pk); }
        }
        void joinRet(String rk, Val v) {
            Val cur = rets.getOrDefault(rk, BOT), next = join(cur, toStr(v));
            if (!next.equals(cur)) { rets.put(rk, next); changedRets.add(rk); }
        }
        void joinMapKey(String fk, Val v) {
            if (escapedMaps.contains(fk)) return;
            Val cur = mapKeys.getOrDefault(fk, BOT), next = join(cur, toStr(v));
            if (!next.equals(cur)) { mapKeys.put(fk, next); changedMaps.add(fk); }
        }
        void escapeMap(String fk) {
            if (escapedMaps.add(fk)) { mapKeys.put(fk, TOP); changedMaps.add(fk); }
        }
        void escapeIfContainer(Val v) {
            if (v != null && (v.kind() == Kind.MAP || v.kind() == Kind.KEYSET || v.kind() == Kind.KEYITER)) {
                escapeMap(v.field());
            }
        }
        private static Val toStr(Val v) { return v != null && v.kind() == Kind.STR ? v : TOP; }
    }
}
