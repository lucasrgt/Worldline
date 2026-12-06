import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR constant-size buffer-reuse proof: if every live call to a buffer-resize method
 * {@code if (buf == null || buf.length < w * h) buf = new T[w * h]} passes a dedicated field
 * written solely by this method with a single constant {@code (w, h)} pair, the length check never
 * triggers a resize.
 */
final class UnreachableBufferProofs {
    private UnreachableBufferProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            if (m == null || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            int guardIdx = matchBufferResizeHeader(m, classes);
            if (guardIdx < 0) continue;
            if (allCallersPassConstSizeBuffer(owner, m, classes, reachable, cfgs)) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(guardIdx,
                        new UnreachableCfg.GuardReason("const-size-buffer", mkey, true));
            }
        }
    }

    private static int matchBufferResizeHeader(UnreachableClassFile.Mth m,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() < 15) return -1;
        if (!Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(0)))
                || insns.get(1).op() != 198
                || !Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(2)))
                || insns.get(3).op() != 190) return -1;
        Integer ws = UnreachableHierarchy.intLoadSlot(insns.get(4));
        Integer hs = UnreachableHierarchy.intLoadSlot(insns.get(5));
        if (ws == null || hs == null || insns.get(6).op() != 104 || insns.get(7).op() != 162) {
            return -1;
        }
        if (!ws.equals(UnreachableHierarchy.intLoadSlot(insns.get(8)))
                || !hs.equals(UnreachableHierarchy.intLoadSlot(insns.get(9)))
                || insns.get(10).op() != 104
                || (insns.get(11).op() != 188 && insns.get(11).op() != 189)
                || !Integer.valueOf(1).equals(
                        UnreachableFreshInstanceProofs.astoreSlot(insns.get(12)))) return -1;
        for (int i = 13; i < insns.size(); i++) {
            if (insns.get(i).op() == 176 && !Integer.valueOf(1).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) return -1;
            if (Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(i)))) {
                if (i < 2 || insns.get(i - 1).op() != 182
                        || !helperPreservesOrGrowsLen(insns.get(i - 1), classes)) return -1;
            }
        }
        return 7;
    }

    private static boolean helperPreservesOrGrowsLen(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes) {
        return helperPreservesOrGrowsLen(call, classes, 0);
    }

    private static boolean helperPreservesOrGrowsLen(UnreachableClassFile.Insn call,
            Map<String, UnreachableClassFile.Cls> classes, int depth) {
        if (depth > 4) return false;
        String res = UnreachableHierarchy.resolveMethod(
                call.owner(), call.name() + call.desc(), classes);
        UnreachableClassFile.Mth hm = res != null
                ? UnreachableFreshInstanceProofs.methodOf(res, classes) : null;
        if (hm == null) return false;
        List<UnreachableClassFile.Insn> hi = hm.insns();
        if (hi.size() >= 10 && hi.get(hi.size() - 1).op() == 176
                && hi.get(hi.size() - 2).op() == 182) {
            return helperPreservesOrGrowsLen(hi.get(hi.size() - 2), classes, depth + 1);
        }
        if (hi.size() < 12 || hi.get(hi.size() - 1).op() != 176
                || !Integer.valueOf(1).equals(
                        UnreachableFreshInstanceProofs.aloadSlot(hi.get(hi.size() - 2)))) {
            return false;
        }
        for (int k = 0; k + 3 < Math.min(hi.size(), 18); k++) {
            if (Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(hi.get(k)))
                    && hi.get(k + 1).op() == 198
                    && Integer.valueOf(1).equals(UnreachableFreshInstanceProofs.aloadSlot(hi.get(k + 2)))
                    && hi.get(k + 3).op() == 190) return true;
        }
        return false;
    }

    private static boolean allCallersPassConstSizeBuffer(String owner,
            UnreachableClassFile.Mth target, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, String> fieldDims = new HashMap<>();
        int sites = 0;
        for (String ck : reachable) {
            int hash = ck.indexOf('#');
            String co = ck.substring(0, hash);
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !target.name().equals(ins.name())
                        || !target.desc().equals(ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), owner, classes)) continue;
                sites++;
                if (i + 1 >= insns.size() || insns.get(i + 1).op() != 181) return false;
                String pf = UnreachableHierarchy.resolveField(insns.get(i + 1).owner(),
                        insns.get(i + 1).name(), insns.get(i + 1).desc(), classes);
                if (pf == null || !allWritesComeFrom(pf, owner, target, classes, reachable, cfgs)
                        || !readsSameFieldAsArg0(insns, i, pf, classes)) return false;
                String dims = resolveCallDims(co, cm, i, classes, reachable, cfgs);
                if (dims == null) return false;
                String prev = fieldDims.putIfAbsent(pf, dims);
                if (prev != null && !prev.equals(dims)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean allWritesComeFrom(String fk, String targetOwner,
            UnreachableClassFile.Mth target, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs) {
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                if (!fk.equals(UnreachableHierarchy.resolveField(insns.get(i).owner(),
                        insns.get(i).name(), insns.get(i).desc(), classes))) continue;
                if (i == 0) return false;
                UnreachableClassFile.Insn prev = insns.get(i - 1);
                if (prev.op() == 1) continue;
                if ((prev.op() != 182 && prev.op() != 183) || !target.name().equals(prev.name())
                        || !target.desc().equals(prev.desc())) return false;
                if (!UnreachableHierarchy.isSubtype(targetOwner, prev.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(prev.owner(), targetOwner, classes)) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean readsSameFieldAsArg0(List<UnreachableClassFile.Insn> insns, int callIdx,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        for (int k = callIdx - 1; k >= Math.max(0, callIdx - 14); k--) {
            if (insns.get(k).op() == 180 && fk.equals(UnreachableHierarchy.resolveField(
                    insns.get(k).owner(), insns.get(k).name(), insns.get(k).desc(), classes))) {
                return true;
            }
        }
        return false;
    }

    private static String resolveCallDims(String co, UnreachableClassFile.Mth cm, int callIdx,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        if (callIdx < 2) return null;
        Integer w = UnreachableHierarchy.intConstOf(insns.get(callIdx - 2));
        Integer h = UnreachableHierarchy.intConstOf(insns.get(callIdx - 1));
        if (w != null && h != null && w > 0 && h > 0) return w + "x" + h;
        Integer ws = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2));
        Integer hs = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 1));
        if (!cm.desc().startsWith("(IIII)") || !Integer.valueOf(3).equals(ws)
                || !Integer.valueOf(4).equals(hs)) return null;
        String seen = null;
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth caller = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (caller == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> ci = caller.insns();
            for (int i = 2; i < ci.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = ci.get(i);
                if ((ins.op() != 182 && ins.op() != 183) || !cm.name().equals(ins.name())
                        || !cm.desc().equals(ins.desc())) continue;
                if (!UnreachableHierarchy.isSubtype(co, ins.owner(), classes)
                        && !UnreachableHierarchy.isSubtype(ins.owner(), co, classes)) continue;
                sites++;
                Integer cw = UnreachableHierarchy.intConstOf(ci.get(i - 2));
                Integer ch = UnreachableHierarchy.intConstOf(ci.get(i - 1));
                if (cw == null || ch == null || cw <= 0 || ch <= 0) return null;
                String d = cw + "x" + ch;
                if (seen == null) seen = d;
                else if (!seen.equals(d)) return null;
            }
        }
        return sites > 0 ? seen : null;
    }
}
