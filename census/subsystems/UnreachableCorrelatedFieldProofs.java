import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound receiver-correlated owner-provider field narrowing: when a host class {@code H} writes a
 * provider field {@code H#pField:LP;} only in {@code H.<init>} and registers itself via a single
 * back-pointer method {@code P#reg(LH;)V} (setting {@code P#backField:LH;}), and a companion class
 * {@code K} captures {@code H} only when constructed by a subset of concrete subclasses of {@code P}
 * passing {@code this.backField}, then reads of {@code P#compField} through {@code K}'s host can
 * only hold the concrete types written to {@code this.compField} by those subclasses of {@code P}.
 */
final class UnreachableCorrelatedFieldProofs {
    private UnreachableCorrelatedFieldProofs() { }

    record WriteSite(String mk, int idx) { }
    record Pair(String host, String pField, String prov, String backField) { }

    static Map<String, Map<Integer, Set<String>>> findConstraints(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Set<String> ldcClasses, Set<Integer> reflectedArities,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, Set<String>> recvTypes) {
        Map<String, List<WriteSite>> writes = indexPutFields(classes, reachable, cfgs);
        List<Pair> pairs = findOwnerProviderPairs(
                classes, reachable, instantiated, ldcClasses, reflectedArities, cfgs, writes);
        if (pairs.isEmpty()) return Map.of();
        Map<String, Map<Integer, Set<String>>> out = new HashMap<>();
        for (Pair pair : pairs) {
            Map<String, Map<String, Set<String>>> compTypes = findPerSubclassCompTypes(
                    pair.prov(), classes, writes, recvTypes);
            if (compTypes.isEmpty()) continue;
            Map<String, Set<String>> compGetters = UnreachableCorrelatedFieldOps.findHostCompGetters(
                    pair, compTypes.keySet(), classes, instantiated);
            Map<String, Set<String>> compOwners = UnreachableCorrelatedFieldOps.findCompanionProviders(
                    pair, classes, reachable, instantiated, ldcClasses, cfgs, writes, recvTypes);
            for (Map.Entry<String, Set<String>> ce : compOwners.entrySet()) {
                UnreachableCorrelatedFieldOps.narrowCompanionCalls(ce.getKey(), ce.getValue(), pair,
                        compTypes, compGetters, classes, reachable, instantiated, cfgs, out);
            }
        }
        return out;
    }

    private static Map<String, List<WriteSite>> indexPutFields(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, List<WriteSite>> out = new HashMap<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() != 181 || !ins.desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (fk != null) out.computeIfAbsent(fk, k -> new ArrayList<>()).add(new WriteSite(mk, i));
            }
        }
        return out;
    }

    private static List<Pair> findOwnerProviderPairs(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Set<String> instantiated, Set<String> ldcClasses,
            Set<Integer> reflectedArities, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<WriteSite>> writes) {
        List<Pair> pairs = new ArrayList<>();
        for (Map.Entry<String, List<WriteSite>> e : writes.entrySet()) {
            String backFk = e.getKey();
            if (e.getValue().size() != 1) continue;
            WriteSite ws = e.getValue().get(0);
            int h = backFk.indexOf('#'), col = backFk.indexOf(':');
            String prov = backFk.substring(0, h);
            String host = backFk.substring(col + 2, backFk.length() - 1);
            if (UnreachableAnalyzer.isThirdParty(prov) || UnreachableAnalyzer.isThirdParty(host)
                    || isReflectivelyConstructible(prov, classes, ldcClasses, reflectedArities)
                    || isReflectivelyConstructible(host, classes, ldcClasses, reflectedArities)
                    || !classes.containsKey(host)) continue;
            String regSig = ws.mk().substring(ws.mk().indexOf('#') + 1);
            if (!ws.mk().startsWith(prov + "#") || !regSig.endsWith("(L" + host + ";)V")) continue;
            if (!isSoleBackPointerWrite(ws.mk(), ws.idx(), classes)
                    || isOverridden(prov, regSig, instantiated, classes)) continue;
            String pField = findMatchingHostProviderField(
                    host, prov, ws.mk(), classes, reachable, cfgs, writes);
            if (pField != null) pairs.add(new Pair(host, pField, prov, backFk));
        }
        return pairs;
    }

    private static boolean isSoleBackPointerWrite(String mk, int idx,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null || idx < 2) return false;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        List<UnreachableClassFile.Insn> insns = m.insns();
        return !UnreachableBounds.anyTarget(insns, targets, idx - 1, idx)
                && insns.get(idx - 2).op() == 42
                && Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(idx - 1)));
    }

    private static boolean isOverridden(String base, String sig, Set<String> instantiated,
            Map<String, UnreachableClassFile.Cls> classes) {
        String expected = base + "#" + sig;
        for (String ic : instantiated) {
            if (!UnreachableHierarchy.isSubtype(ic, base, classes)) continue;
            if (!expected.equals(UnreachableHierarchy.resolveMethod(ic, sig, classes))) return true;
        }
        return false;
    }

    private static String findMatchingHostProviderField(String host, String prov, String regMk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, List<WriteSite>> writes) {
        String regSig = regMk.substring(regMk.indexOf('#') + 1);
        String pField = null;
        int callSites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = null;
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !regSig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(ins.owner(), prov, classes)
                        && !UnreachableHierarchy.isSubtype(prov, ins.owner(), classes)) continue;
                callSites++;
                if (!ck.startsWith(host + "#<init>(") || i < 3) return null;
                if (targets == null) targets = UnreachableHierarchy.allBranchTargets(cm);
                if (UnreachableBounds.anyTarget(insns, targets, i - 2, i)
                        || insns.get(i - 3).op() != 42 || insns.get(i - 1).op() != 42
                        || insns.get(i - 2).op() != 180) return null;
                UnreachableClassFile.Insn gf = insns.get(i - 2);
                String fk = UnreachableHierarchy.resolveField(gf.owner(), gf.name(), gf.desc(), classes);
                if (fk == null || !fk.startsWith(host + "#")
                        || !fk.endsWith(":L" + prov + ";")) return null;
                if (pField != null && !pField.equals(fk)) return null;
                pField = fk;
                if (!noWriteAfterCall(ck, i, fk, insns, writes.getOrDefault(fk, List.of()))) return null;
            }
        }
        if (callSites == 0 || pField == null) return null;
        for (WriteSite ws : writes.getOrDefault(pField, List.of())) {
            if (!ws.mk().startsWith(host + "#<init>(")) return null;
        }
        return pField;
    }

    private static boolean noWriteAfterCall(String ck, int callIdx, String fk,
            List<UnreachableClassFile.Insn> insns, List<WriteSite> fWrites) {
        int maxPut = -1;
        for (WriteSite ws : fWrites) {
            if (ws.mk().equals(ck) && ws.idx() > maxPut) maxPut = ws.idx();
        }
        if (maxPut >= callIdx) return false;
        int maxPutPc = maxPut >= 0 ? insns.get(maxPut).pc() : -1;
        for (int i = callIdx; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.branchTargets() != null) {
                for (int t : ins.branchTargets()) if (t <= maxPutPc) return false;
            }
        }
        return true;
    }

    private static Map<String, Map<String, Set<String>>> findPerSubclassCompTypes(String prov,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, List<WriteSite>> writes,
            Map<String, Set<String>> recvTypes) {
        Map<String, Map<String, Set<String>>> out = new HashMap<>();
        UnreachableClassFile.Cls pc = classes.get(prov);
        if (pc == null) return out;
        for (UnreachableClassFile.Fld f : pc.fields()) {
            if (!f.desc().startsWith("L")) continue;
            String compCls = f.desc().substring(1, f.desc().length() - 1);
            if (!classes.containsKey(compCls)) continue;
            String fk = prov + "#" + f.name() + ":" + f.desc();
            List<WriteSite> wsList = writes.getOrDefault(fk, List.of());
            if (wsList.isEmpty()) continue;
            Map<String, Set<String>> perSub = new HashMap<>();
            boolean ok = true;
            for (WriteSite ws : wsList) {
                UnreachableClassFile.Mth wm = UnreachableFreshInstanceProofs.methodOf(ws.mk(), classes);
                Set<String> subs = recvTypes.get(ws.mk());
                if (wm == null || subs == null) { ok = false; break; }
                String newType = exactThisFieldNewType(wm, ws.idx());
                if (newType == null) { ok = false; break; }
                for (String sub : subs) {
                    if (!UnreachableHierarchy.isSubtype(sub, prov, classes)) { ok = false; break; }
                    if (!"NULL".equals(newType)) {
                        perSub.computeIfAbsent(sub, k -> new HashSet<>()).add(newType);
                    }
                }
                if (!ok) break;
            }
            if (ok && !perSub.isEmpty()) out.put(fk, perSub);
        }
        return out;
    }

    private static String exactThisFieldNewType(UnreachableClassFile.Mth m, int putIdx) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        if (!UnreachableNonNullOps.isSlotPutField(insns, putIdx, 0, targets)) return null;
        if (putIdx < 1 || targets.contains(insns.get(putIdx).pc())) return null;
        UnreachableClassFile.Insn prev = insns.get(putIdx - 1);
        if (prev.op() == 1) return "NULL";
        if (prev.op() != 183 || !"<init>".equals(prev.name())) return null;
        int arity = UnreachableRefFieldProofs.paramDescs(prev.desc()).size();
        int recvPos = UnreachableClosedTypeOps.locateArgOrRecv(insns, putIdx - 1, -1, arity, targets);
        if (recvPos < 1 || targets.contains(insns.get(recvPos).pc())) return null;
        if (insns.get(recvPos).op() == 89 && insns.get(recvPos - 1).op() == 187
                && prev.owner().equals(insns.get(recvPos - 1).owner())) {
            return prev.owner();
        }
        return null;
    }

    static boolean isReflectivelyConstructible(String clsName,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> ldcClasses,
            Set<Integer> reflectedArities) {
        if (!ldcClasses.contains(clsName)) return false;
        UnreachableClassFile.Cls c = classes.get(clsName);
        if (c == null) return true;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if ("<init>".equals(m.name())
                    && reflectedArities.contains(UnreachableHierarchy.countArgs(m.desc()))) {
                return true;
            }
        }
        return false;
    }
}
