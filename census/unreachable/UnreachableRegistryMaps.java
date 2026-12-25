import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Discovers encapsulated static {@code Map} fields populated exclusively with closed {@code Class}
 * literal sets and helper methods performing {@code map.get(obj.getClass())} lookups.
 */
final class UnreachableRegistryMaps {
    private UnreachableRegistryMaps() { }

    static void findClosedClassMaps(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Set<String>> valMaps, Map<String, Set<String>> keyMaps) {
        for (UnreachableClassFile.Cls cls : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(cls.name())) continue;
            for (UnreachableClassFile.Fld f : cls.fields()) {
                if ((f.access() & UnreachableClassFile.ACC_STATIC) == 0) continue;
                if (!"Ljava/util/Map;".equals(f.desc()) && !"Ljava/util/HashMap;".equals(f.desc())) {
                    continue;
                }
                String fk = cls.name() + "#" + f.name() + ":" + f.desc();
                inspectMapField(cls.name(), fk, classes, reachable, cfgs, valMaps, keyMaps);
            }
        }
    }

    static Map<String, Set<String>> findKeyLookupMethods(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, Set<String>> keyMaps) {
        Map<String, Set<String>> staticLookups = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || (m.access() & UnreachableClassFile.ACC_STATIC) == 0) continue;
            List<UnreachableClassFile.Insn> ins = m.insns();
            if (ins.size() == 6 && ins.get(0).op() == 178 && ins.get(1).op() == 42
                    && ins.get(2).op() == 182 && "getClass".equals(ins.get(2).name())
                    && (ins.get(3).op() == 185 || ins.get(3).op() == 182)
                    && "get".equals(ins.get(3).name()) && ins.get(4).op() == 192
                    && ins.get(5).op() == 176) {
                String fk = UnreachableHierarchy.resolveField(
                        ins.get(0).owner(), ins.get(0).name(), ins.get(0).desc(), classes);
                if (fk != null && keyMaps.containsKey(fk)) staticLookups.put(mk, keyMaps.get(fk));
            }
        }
        Map<String, Set<String>> out = new HashMap<>(staticLookups);
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) continue;
            if (UnreachableWorldBounds.hasSubclassOverride(owner, m.sig(), classes)) continue;
            List<UnreachableClassFile.Insn> ins = m.insns();
            if (ins.size() == 3 && ins.get(0).op() == 42 && ins.get(1).op() == 184
                    && ins.get(2).op() == 176) {
                String target = ins.get(1).owner() + "#" + ins.get(1).name() + ins.get(1).desc();
                if (staticLookups.containsKey(target)) out.put(mk, staticLookups.get(target));
            }
        }
        return out;
    }

    private static void inspectMapField(String owner, String fk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Set<String>> valMaps,
            Map<String, Set<String>> keyMaps) {
        int clinitPuts = 0;
        Set<String> valCls = new LinkedHashSet<>(), keyCls = new LinkedHashSet<>();
        boolean valOk = true, keyOk = true, sawPut = false;
        for (String mkey : reachable) {
            String co = mkey.substring(0, mkey.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 178 && ins.op() != 179) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes))) continue;
                if (ins.op() == 179) {
                    if (!co.equals(owner) || !"<clinit>".equals(m.name()) || i < 3
                            || insns.get(i - 3).op() != 187 || insns.get(i - 2).op() != 89
                            || insns.get(i - 1).op() != 183) return;
                    clinitPuts++;
                    continue;
                }
                if (!co.equals(owner)) return;
                int callIdx = findMapUse(insns, i);
                if (callIdx < 0) return;
                UnreachableClassFile.Insn call = insns.get(callIdx);
                if ("get".equals(call.name())) continue;
                if (!"put".equals(call.name())) return;
                sawPut = true;
                Set<String> ks = resolveClassArg(co, m, insns, i + 1, callIdx, true, classes, reachable, cfgs);
                Set<String> vs = resolveClassArg(co, m, insns, i + 1, callIdx, false, classes, reachable, cfgs);
                if (ks == null) keyOk = false; else keyCls.addAll(ks);
                if (vs == null) valOk = false; else valCls.addAll(vs);
            }
        }
        if (clinitPuts != 1 || !sawPut) return;
        if (valOk && !valCls.isEmpty()) valMaps.put(fk, Set.copyOf(valCls));
        if (keyOk && !keyCls.isEmpty()) keyMaps.put(fk, Set.copyOf(keyCls));
    }

    private static int findMapUse(List<UnreachableClassFile.Insn> insns, int getIdx) {
        int depth = 1;
        for (int j = getIdx + 1; j < Math.min(insns.size(), getIdx + 14); j++) {
            UnreachableClassFile.Insn ins = insns.get(j);
            int op = ins.op();
            if ((op == 185 || op == 182) && ("java/util/Map".equals(ins.owner())
                    || "java/util/HashMap".equals(ins.owner()))) {
                int pops = 1 + UnreachableRefFieldProofs.paramDescs(ins.desc()).size();
                if (pops == depth) return j;
            }
            depth = stackDelta(ins, depth);
            if (depth < 1) return -1;
        }
        return -1;
    }

    private static int stackDelta(UnreachableClassFile.Insn ins, int depth) {
        int op = ins.op();
        if (op >= 1 && op <= 45) return depth + ((op == 9 || op == 10 || op == 14 || op == 15
                || op == 20 || op == 22 || op == 24 || (op >= 30 && op <= 33)
                || (op >= 38 && op <= 41)) ? 2 : 1);
        if (op == 178) return depth + (("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 2 : 1);
        if (op == 180) return depth - 1 + (("J".equals(ins.desc()) || "D".equals(ins.desc())) ? 2 : 1);
        if (op >= 182 && op <= 185) {
            int pops = (op == 184 ? 0 : 1);
            for (String p : UnreachableRefFieldProofs.paramDescs(ins.desc())) {
                pops += ("J".equals(p) || "D".equals(p)) ? 2 : 1;
            }
            if (depth - pops < 1) return -1;
            String ret = ins.desc().substring(ins.desc().indexOf(')') + 1);
            int push = "V".equals(ret) ? 0 : (("J".equals(ret) || "D".equals(ret)) ? 2 : 1);
            return depth - pops + push;
        }
        return -1;
    }

    private static Set<String> resolveClassArg(String owner, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int from, int putIdx, boolean wantKey,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        int argIdx = wantKey ? from : putIdx - 1;
        if (wantKey && (argIdx >= putIdx || !isWholeFirstArg(insns, from, putIdx))) return null;
        if (!wantKey && argIdx < from) return null;
        UnreachableClassFile.Insn arg = insns.get(argIdx);
        if ((arg.op() == 18 || arg.op() == 19) && arg.classConst() != null) {
            return Set.of(arg.classConst());
        }
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(arg);
        if (slot == null || (m.access() & UnreachableClassFile.ACC_STATIC) == 0) return null;
        int pIdx = classParamIndex(m.desc(), slot);
        if (pIdx < 0) return null;
        return collectStaticClassArgs(owner, m.sig(), pIdx, classes, reachable, cfgs, new HashSet<>());
    }

    private static boolean isWholeFirstArg(List<UnreachableClassFile.Insn> insns, int from, int putIdx) {
        int depth = 2;
        for (int j = from + 1; j < putIdx; j++) {
            depth = stackDelta(insns.get(j), depth);
            if (depth < 2) return false;
        }
        return depth == 3;
    }

    private static Set<String> collectStaticClassArgs(String owner, String sig, int pIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Set<String> visiting) {
        if (!visiting.add(owner + "#" + sig + "@" + pIdx)) return null;
        int arity = UnreachableHierarchy.countArgs(sig.substring(sig.indexOf('(')));
        Set<String> out = new LinkedHashSet<>();
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 184 || !owner.equals(ins.owner())
                        || !sig.equals(ins.name() + ins.desc())) continue;
                sites++;
                int pos = locateSimpleArg(insns, i, pIdx, arity, targets);
                if (pos < 0) return null;
                UnreachableClassFile.Insn a = insns.get(pos);
                if ((a.op() == 18 || a.op() == 19) && a.classConst() != null) {
                    out.add(a.classConst());
                    continue;
                }
                Integer s = UnreachableFreshInstanceProofs.aloadSlot(a);
                String co = ck.substring(0, ck.indexOf('#'));
                int cp = s != null && (cm.access() & UnreachableClassFile.ACC_STATIC) != 0
                        ? classParamIndex(cm.desc(), s) : -1;
                if (cp < 0) return null;
                Set<String> sub = collectStaticClassArgs(co, cm.sig(), cp, classes, reachable, cfgs, visiting);
                if (sub == null) return null;
                out.addAll(sub);
            }
        }
        return sites > 0 ? out : null;
    }

    private static int locateSimpleArg(List<UnreachableClassFile.Insn> insns, int callIdx, int pIdx,
            int arity, Set<Integer> targets) {
        int pos = callIdx - 1;
        for (int a = arity - 1; a > pIdx; a--) {
            if (pos < 0 || targets.contains(insns.get(pos).pc())) return -1;
            UnreachableClassFile.Insn ins = insns.get(pos);
            int op = ins.op();
            if (UnreachableHierarchy.intConstOf(ins) != null || ins.strConst() != null
                    || ins.classConst() != null || (op >= 21 && op <= 45) || op == 178) pos--;
            else return -1;
        }
        return pos >= 0 && !targets.contains(insns.get(pos).pc()) ? pos : -1;
    }

    private static int classParamIndex(String desc, int targetSlot) {
        List<String> pds = UnreachableRefFieldProofs.paramDescs(desc);
        int slot = 0;
        for (int p = 0; p < pds.size(); p++) {
            String pd = pds.get(p);
            if (slot == targetSlot && "Ljava/lang/Class;".equals(pd)) return p;
            slot += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        return -1;
    }
}
