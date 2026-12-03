import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound whole-JAR constant boolean return proof: when every live {@code ireturn} of every
 * resolved target of a {@code ()Z}/{@code (...)Z} call returns the same constant ({@code 0} or
 * {@code 1}), an immediately following {@code ifeq}/{@code ifne} guard is provably one-sided.
 */
final class UnreachableConstRetProofs {
    private UnreachableConstRetProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, Integer> constRet = new HashMap<>();
        for (String mkey : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null || !m.desc().endsWith(")Z")) continue;
            if ((m.access() & (UnreachableClassFile.ACC_ABSTRACT
                    | UnreachableClassFile.ACC_NATIVE)) != 0) continue;
            Integer val = constantBoolReturn(m, cfg);
            if (val != null) constRet.put(mkey, val);
        }
        if (constRet.isEmpty()) return;
        Map<String, List<String>> dispatchCache = new HashMap<>();
        for (String mkey : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mkey.substring(0, mkey.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mkey, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
            for (int i = 0; i + 1 < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn call = insns.get(i);
                int op = call.op();
                if (op < 182 || op > 185 || !call.desc().endsWith(")Z")
                        || !classes.containsKey(call.owner())) continue;
                UnreachableClassFile.Insn br = insns.get(i + 1);
                if ((br.op() != 153 && br.op() != 154) || targets.contains(br.pc())) continue;
                List<String> callees = UnreachableNonNullProofs.resolveTargets(
                        call, op, classes, instantiated, dispatchCache);
                if (callees.isEmpty()) continue;
                Integer common = null;
                boolean ok = true;
                for (String tk : callees) {
                    Integer v = constRet.get(tk);
                    if (v == null || (common != null && !common.equals(v))) { ok = false; break; }
                    common = v;
                }
                if (ok && common != null) {
                    boolean taken = (br.op() == 153) == (common == 0);
                    String detail = call.owner() + "#" + call.name() + call.desc() + "=" + common;
                    out.computeIfAbsent(mkey, k -> new LinkedHashMap<>()).putIfAbsent(i + 1,
                            new UnreachableCfg.GuardReason("const-call-ret", detail, taken));
                }
            }
        }
    }

    private static Integer constantBoolReturn(UnreachableClassFile.Mth m,
            UnreachableCfg.CfgResult cfg) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Integer found = null;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i) || insns.get(i).op() != 172) continue;
            int retPc = insns.get(i).pc();
            for (UnreachableClassFile.ExEntry ex : m.handlers()) {
                if (ex.handlerPc() == retPc) return null;
            }
            int preds = 0;
            if (i > 0 && cfg.live().get(i - 1) && fallsThrough(insns.get(i - 1).op())) {
                int v = boolConstOp(insns.get(i - 1).op());
                if (v < 0 || (found != null && found != v)) return null;
                found = v;
                preds++;
            }
            for (int j = 0; j < insns.size(); j++) {
                if (!cfg.live().get(j)) continue;
                int[] bt = insns.get(j).branchTargets();
                if (bt == null || !contains(bt, retPc)) continue;
                int jop = insns.get(j).op();
                if ((jop != 167 && jop != 200) || j == 0 || !cfg.live().get(j - 1)
                        || cfg.liveTargets().contains(insns.get(j).pc())) return null;
                int v = boolConstOp(insns.get(j - 1).op());
                if (v < 0 || (found != null && found != v)) return null;
                found = v;
                preds++;
            }
            if (preds == 0) return null;
        }
        return found;
    }

    private static int boolConstOp(int op) { return op == 3 ? 0 : (op == 4 ? 1 : -1); }

    private static boolean fallsThrough(int op) {
        return !((op >= 167 && op <= 177) || op == 191 || op == 200);
    }

    private static boolean contains(int[] arr, int v) {
        for (int x : arr) if (x == v) return true;
        return false;
    }
}
