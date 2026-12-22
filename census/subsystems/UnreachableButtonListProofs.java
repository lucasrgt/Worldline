import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR proof for closed screen button-list cascades: when a base class's private/package
 * {@code List} field is only populated in a concrete leaf subclass with constant-ID button
 * allocations and every handler call reads from that list, an {@code if_icmpne}/{@code ifne}
 * cascade covering every allocated ID leaves the fallback branch unreachable.
 */
final class UnreachableButtonListProofs {
    private UnreachableButtonListProofs() { }

    static void findGuards(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, boolean unboundedReflection,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        if (unboundedReflection
                || UnreachableFieldRangeProofs.usesReflectiveFieldWrite(classes, reachable)) return;
        Map<String, String> btnIdFields = findImmutableCtorIntFields(classes, reachable);
        if (btnIdFields.isEmpty()) return;
        Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig =
                UnreachableWrappedIfaceProofs.indexCalls(classes, reachable);
        for (String clsName : instantiated) {
            if (UnreachableAnalyzer.isThirdParty(clsName) || ldcClasses.contains(clsName)
                    || UnreachableWrappedIfaceProofs.hasLiveSubtype(clsName, instantiated, classes)) continue;
            UnreachableClassFile.Cls c = classes.get(clsName);
            if (c == null || c.superName() == null || "java/lang/Object".equals(c.superName())) continue;
            checkLeaf(clsName, c, classes, reachable, ldcClasses, cfgs, btnIdFields, callsBySig, out);
        }
    }

    private static void checkLeaf(String clsName, UnreachableClassFile.Cls c,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable, Set<String> ldcClasses,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, String> btnIdFields,
            Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        String baseCls = findListHolderSuper(c.superName(), classes);
        if (baseCls == null || ldcClasses.contains(baseCls)) return;
        for (UnreachableClassFile.Fld f : classes.get(baseCls).fields()) {
            if ((f.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || !"Ljava/util/List;".equals(f.desc())) continue;
            String listFld = baseCls + "#" + f.name() + ":" + f.desc();
            ListInfo info = verifyClosedListField(clsName, baseCls, listFld,
                    classes, reachable, btnIdFields, cfgs);
            if (info == null || info.ids().isEmpty() || info.btnBase() == null) continue;
            for (UnreachableClassFile.Mth m : c.methods()) {
                String mkey = clsName + "#" + m.sig();
                if (!reachable.contains(mkey) || !m.desc().equals("(L" + info.btnBase() + ";)V")) continue;
                if (allCallsFromBaseListGet(clsName, m.sig(), baseCls, listFld, info.btnBase(),
                        classes, callsBySig)) {
                    scanCascade(mkey, m, clsName, classes, info, out);
                }
            }
        }
    }

    private static String findListHolderSuper(String cur, Map<String, UnreachableClassFile.Cls> classes) {
        while (cur != null && !"java/lang/Object".equals(cur)) {
            UnreachableClassFile.Cls sc = classes.get(cur);
            if (sc == null) return null;
            for (UnreachableClassFile.Fld f : sc.fields()) {
                if ((f.access() & UnreachableClassFile.ACC_STATIC) == 0 && "Ljava/util/List;".equals(f.desc())) {
                    return cur;
                }
            }
            cur = sc.superName();
        }
        return null;
    }

    private static ListInfo verifyClosedListField(String leaf, String baseCls, String listFld,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, String> btnIdFields, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Set<Integer> ids = new HashSet<>();
        String idFld = null, btnBase = null;
        for (String mk : reachable) {
            String co = mk.substring(0, mk.indexOf('#'));
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 180 && ins.op() != 181) || !listFld.equals(
                        UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes))) continue;
                if (!UnreachableHierarchy.isSubtype(co, baseCls, classes)) return null;
                boolean isLeafOwner = UnreachableHierarchy.isSubtype(leaf, co, classes);
                if (ins.op() == 181) {
                    if (!co.equals(baseCls) || !"<init>".equals(m.name()) || i < 3 || insns.get(i - 1).op() != 183
                            || !"java/util/ArrayList".equals(insns.get(i - 1).owner())) return null;
                    continue;
                }
                if (!isLeafOwner && !co.equals(baseCls)) continue;
                if (co.equals(baseCls)) { if (!isAllowedBaseListRead(insns, i)) return null; continue; }
                if (!co.equals(leaf)) return null;
                LeafListUse use = classifyLeafListUse(insns, i, classes, btnIdFields);
                if (use == null) return null;
                if (use.id() != null) {
                    ids.add(use.id());
                    if (btnBase == null) { btnBase = use.btnBase(); idFld = use.idFld(); }
                    else if (!idFld.equals(use.idFld())) return null;
                }
            }
        }
        return new ListInfo(ids, btnBase, idFld);
    }

    private static boolean isAllowedBaseListRead(List<UnreachableClassFile.Insn> insns, int idx) {
        if (idx + 1 >= insns.size()) return false;
        UnreachableClassFile.Insn nx = insns.get(idx + 1);
        if (nx.op() == 185 && "java/util/List".equals(nx.owner())
                && ("clear".equals(nx.name()) || "size".equals(nx.name()))) return true;
        return idx + 2 < insns.size() && insns.get(idx + 2).op() == 185
                && "java/util/List".equals(insns.get(idx + 2).owner()) && "get".equals(insns.get(idx + 2).name());
    }

    private static LeafListUse classifyLeafListUse(List<UnreachableClassFile.Insn> insns, int gfIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, String> btnIdFields) {
        for (int k = gfIdx + 1; k < Math.min(insns.size(), gfIdx + 40); k++) {
            UnreachableClassFile.Insn ki = insns.get(k);
            int op = ki.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) return null;
            if ((op == 182 || op == 185) && "java/util/List".equals(ki.owner())) {
                if ("size".equals(ki.name()) || "get".equals(ki.name()) || "clear".equals(ki.name())) {
                    return new LeafListUse(null, null, null);
                }
                return "add".equals(ki.name()) && "(Ljava/lang/Object;)Z".equals(ki.desc())
                        ? matchConstAdd(insns, gfIdx, k, btnIdFields) : null;
            }
            if ((op == 182 || op == 183) && ki.desc().startsWith("(Ljava/util/List;")
                    && ignoresParam1(ki.owner(), ki.name() + ki.desc(), classes)) {
                return new LeafListUse(null, null, null);
            }
        }
        return null;
    }

    private static LeafListUse matchConstAdd(List<UnreachableClassFile.Insn> insns, int gfIdx, int addIdx,
            Map<String, String> btnIdFields) {
        for (int k = addIdx - 1; k > gfIdx; k--) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if (ins.op() == 183 && "<init>".equals(ins.name())) {
                String btnCls = ins.owner(), idFld = btnIdFields.get(btnCls);
                if (idFld == null) return null;
                int newIdx = -1;
                for (int j = k - 1; j > gfIdx; j--) {
                    if (insns.get(j).op() == 187 && btnCls.equals(insns.get(j).owner())
                            && j + 1 < k && insns.get(j + 1).op() == 89) { newIdx = j; break; }
                }
                if (newIdx < 0 || newIdx + 2 >= k) return null;
                Integer cid = UnreachableHierarchy.intConstOf(insns.get(newIdx + 2));
                return cid == null ? null : new LeafListUse(cid, idFld.substring(0, idFld.indexOf('#')), idFld);
            }
        }
        return null;
    }

    private static boolean ignoresParam1(String owner, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String resolved = UnreachableHierarchy.resolveMethod(owner, sig, classes);
        UnreachableClassFile.Mth m = resolved == null ? null
                : UnreachableFreshInstanceProofs.methodOf(resolved, classes);
        if (m == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(ins))) return false;
        }
        return true;
    }

    private static boolean allCallsFromBaseListGet(String leaf, String sig, String baseCls, String listFld,
            String btnBase, Map<String, UnreachableClassFile.Cls> classes,
            Map<String, List<UnreachableWrappedIfaceProofs.CallSite>> callsBySig) {
        String targetKey = leaf + "#" + sig;
        boolean saw = false;
        for (UnreachableWrappedIfaceProofs.CallSite cs : callsBySig.getOrDefault(sig, List.of())) {
            int op = cs.ins().op();
            if (op == 183 && leaf.equals(cs.ins().owner())) return false;
            if ((op != 182 && op != 185) || !UnreachableHierarchy.isSubtype(leaf, cs.ins().owner(), classes)
                    || !targetKey.equals(UnreachableHierarchy.resolveMethod(leaf, sig, classes))) continue;
            if (!cs.ck().startsWith(baseCls + "#") || cs.idx() < 1) return false;
            Integer slot = UnreachableFreshInstanceProofs.aloadSlot(cs.mth().insns().get(cs.idx() - 1));
            if (slot == null || !isSlotLoadedFromListGet(
                    cs.mth().insns(), cs.idx() - 1, slot, listFld, btnBase, classes)) return false;
            saw = true;
        }
        return saw;
    }

    private static boolean isSlotLoadedFromListGet(List<UnreachableClassFile.Insn> insns, int beforeIdx,
            int slot, String listFld, String btnBase, Map<String, UnreachableClassFile.Cls> classes) {
        boolean found = false;
        for (int i = 0; i < beforeIdx; i++) {
            Integer st = UnreachableFreshInstanceProofs.astoreSlot(insns.get(i));
            if (st == null || st != slot) continue;
            if (i < 4 || insns.get(i - 1).op() != 192 || !btnBase.equals(insns.get(i - 1).owner())
                    || insns.get(i - 2).op() != 185 || !"get".equals(insns.get(i - 2).name())) return false;
            boolean sawFld = false;
            for (int k = i - 3; k >= Math.max(0, i - 6); k--) {
                if (insns.get(k).op() == 180 && listFld.equals(UnreachableHierarchy.resolveField(
                        insns.get(k).owner(), insns.get(k).name(), insns.get(k).desc(), classes))) {
                    sawFld = true; break;
                }
            }
            if (!sawFld) return false;
            found = true;
        }
        return found;
    }

    private static void scanCascade(String mkey, UnreachableClassFile.Mth m, String clsName,
            Map<String, UnreachableClassFile.Cls> classes, ListInfo info,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2), inDeg = new HashMap<>();
        for (int i = 0; i < insns.size(); i++) {
            pcToIdx.put(insns.get(i).pc(), i);
            int[] ts = insns.get(i).branchTargets();
            if (ts != null) for (int t : ts) inDeg.merge(t, 1, Integer::sum);
        }
        Set<Integer> rem = new HashSet<>(info.ids());
        int idx = 0;
        if (idx + 3 < insns.size()
                && Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(0)))
                && insns.get(1).op() == 180 && "Z".equals(insns.get(1).desc())
                && insns.get(2).op() == 154 && insns.get(3).op() == 177) idx = 4;
        while (idx + 3 < insns.size() && !rem.isEmpty()) {
            if (!Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(idx)))
                    || insns.get(idx + 1).op() != 180) break;
            String gfFld = UnreachableHierarchy.resolveField(insns.get(idx + 1).owner(),
                    insns.get(idx + 1).name(), insns.get(idx + 1).desc(), classes);
            if (!info.idFld().equals(gfFld)) break;
            int brIdx; Integer cmpVal;
            if (insns.get(idx + 2).op() == 154) { brIdx = idx + 2; cmpVal = 0; }
            else {
                cmpVal = UnreachableHierarchy.intConstOf(insns.get(idx + 2));
                if (cmpVal == null || insns.get(idx + 3).op() != 160) break;
                brIdx = idx + 3;
            }
            if (rem.size() == 1 && rem.contains(cmpVal)) {
                String det = clsName + ":" + info.idFld() + "=" + cmpVal;
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(
                        brIdx, new UnreachableCfg.GuardReason("const-list-id", det, false));
                return;
            }
            rem.remove(cmpVal);
            int[] ts = insns.get(brIdx).branchTargets();
            if (ts == null || ts.length == 0 || !Integer.valueOf(1).equals(inDeg.get(ts[0]))) break;
            Integer next = pcToIdx.get(ts[0]);
            // a matched block that runs on into the next test arrives there with its own identifier
            if (next == null || next <= brIdx || !leavesBlock(insns.get(next - 1).op())) break;
            idx = next;
        }
    }

    private static boolean leavesBlock(int op) {
        return op == 167 || op == 200 || op == 177 || op == 191;
    }

    private static Map<String, String> findImmutableCtorIntFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        Map<String, Set<String>> writers = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null) continue;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 181 && "I".equals(ins.desc())) {
                    String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                    if (fk != null) writers.computeIfAbsent(fk, k -> new HashSet<>()).add(mk);
                }
            }
        }
        Map<String, String> byCls = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            if ((c.access() & UnreachableClassFile.ACC_INTERFACE) != 0) continue;
            List<UnreachableClassFile.Mth> inits = new ArrayList<>();
            for (UnreachableClassFile.Mth m : c.methods()) if ("<init>".equals(m.name())) inits.add(m);
            if (inits.isEmpty()) continue;
            String soleFk = null; boolean ok = true;
            for (UnreachableClassFile.Mth m : inits) {
                String fk = m.desc().startsWith("(I") ? traceParam0Write(c.name(), m, classes, writers) : null;
                if (fk == null || (soleFk != null && !soleFk.equals(fk))) { ok = false; break; }
                soleFk = fk;
            }
            if (ok && soleFk != null) byCls.put(c.name(), soleFk);
        }
        return byCls;
    }

    private static String traceParam0Write(String owner, UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, Set<String>> writers) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 181 && i >= 2 && insns.get(i - 2).op() == 42 && isSlot1Int(insns.get(i - 1))) {
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                Set<String> ws = fk == null ? null : writers.get(fk);
                if (ws != null && ws.stream().allMatch(w -> w.contains("#<init>("))) return fk;
            }
            if (ins.op() == 183 && "<init>".equals(ins.name()) && !"java/lang/Object".equals(ins.owner())
                    && UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)) {
                int arity = UnreachableHierarchy.countArgs(ins.desc());
                if (arity > 0 && ins.desc().startsWith("(I") && i - arity >= 0
                        && isSlot1Int(insns.get(i - arity))) {
                    UnreachableClassFile.Mth sub = UnreachableFreshInstanceProofs.methodOf(
                            ins.owner() + "#" + ins.name() + ins.desc(), classes);
                    String fk = sub == null ? null : traceParam0Write(ins.owner(), sub, classes, writers);
                    if (fk != null) return fk;
                }
            }
        }
        return null;
    }

    private static boolean isSlot1Int(UnreachableClassFile.Insn i) {
        return i.op() == 27 || (i.op() == 21 && Integer.valueOf(1).equals(i.intVal()));
    }

    private record LeafListUse(Integer id, String btnBase, String idFld) { }
    private record ListInfo(Set<Integer> ids, String btnBase, String idFld) { }
}
