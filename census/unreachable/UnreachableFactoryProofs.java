import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Sound whole-JAR constant-argument static factory proofs: collects the exact finite set of
 * integer arguments ever passed to static {@code (I)L...;} factories (including constructor
 * parameter forwarding and constant ternaries) and proves both never-matched and final exhaustive
 * dispatch guards.
 */
final class UnreachableFactoryProofs {
    private UnreachableFactoryProofs() { }

    static Map<String, Map<Integer, UnreachableCfg.GuardReason>> findConstFactoryGuards(
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> result = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & UnreachableClassFile.ACC_STATIC) == 0
                        || !m.desc().startsWith("(I)L")) continue;
                Set<Integer> vals = factoryArgValues(c.name(), m.name(), m.desc(), classes);
                if (vals == null || vals.isEmpty()) continue;
                scanFactoryChain(c.name() + "#" + m.sig(), m, vals, result);
            }
        }
        return result;
    }

    private static void scanFactoryChain(String mkey, UnreachableClassFile.Mth m, Set<Integer> vals,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> result) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(insns);
        Set<Integer> rem = new TreeSet<>(vals);
        String valStr = vals.stream().map(String::valueOf).collect(Collectors.joining(","));
        int idx = 0;
        while (idx < insns.size()) {
            if (insns.get(idx).op() != 26) break;
            int brIdx;
            Integer kVal;
            if (idx + 1 < insns.size() && insns.get(idx + 1).op() == 154
                    && !targets.contains(insns.get(idx + 1).pc())) {
                kVal = 0; brIdx = idx + 1;
            } else if (idx + 2 < insns.size() && insns.get(idx + 2).op() == 160
                    && !targets.contains(insns.get(idx + 1).pc())
                    && !targets.contains(insns.get(idx + 2).pc())) {
                kVal = UnreachableHierarchy.intConstOf(insns.get(idx + 1)); brIdx = idx + 2;
            } else break;
            if (kVal == null) break;
            Integer next = pcToIdx.get(insns.get(brIdx).branchTargets()[0]);
            if (!rem.contains(kVal)) {
                result.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(brIdx,
                        new UnreachableCfg.GuardReason("factory", mkey + ":never=" + kVal, true));
            } else if (rem.size() == 1) {
                result.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(brIdx,
                        new UnreachableCfg.GuardReason("factory", mkey + ":only=" + valStr, false));
                break;
            } else {
                rem.remove(kVal);
            }
            if (next == null || next <= brIdx || !onlySingleJumpTo(insns, brIdx, next)) break;
            idx = next;
        }
    }

    private static boolean onlySingleJumpTo(List<UnreachableClassFile.Insn> insns, int fromIdx, int tgtIdx) {
        int tgtPc = insns.get(tgtIdx).pc(), prevOp = insns.get(tgtIdx - 1).op();
        if (!((prevOp >= 172 && prevOp <= 177) || prevOp == 191 || prevOp == 167 || prevOp == 200)) {
            return false;
        }
        for (int i = 0; i < insns.size(); i++) {
            if (i == fromIdx) continue;
            int[] bt = insns.get(i).branchTargets();
            if (bt != null) for (int t : bt) if (t == tgtPc) return false;
        }
        return true;
    }

    static Map<String, String> deadFactoryTargets(Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> factoryGuards) {
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, Map<Integer, UnreachableCfg.GuardReason>> entry : factoryGuards.entrySet()) {
            String mkey = entry.getKey();
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (cfg == null) continue;
            int hash = mkey.indexOf('#');
            UnreachableClassFile.Mth m = classes.get(mkey.substring(0, hash)).bySig()
                    .get(mkey.substring(hash + 1));
            Map<Integer, Integer> pcToIdx = UnreachableLocalNullProofs.indexPcs(m.insns());
            for (Map.Entry<Integer, UnreachableCfg.GuardReason> ge : entry.getValue().entrySet()) {
                Integer start = ge.getValue().taken() ? ge.getKey() + 1
                        : pcToIdx.get(m.insns().get(ge.getKey()).branchTargets()[0]);
                if (start == null) continue;
                for (int i = start; i < m.insns().size() && !cfg.live().get(i); i++) {
                    if (m.insns().get(i).op() == 187) {
                        out.put(m.insns().get(i).owner(),
                                "dead-class:const-factory-arg:" + ge.getValue().detail());
                    }
                }
            }
        }
        return out;
    }

    private static Set<Integer> factoryArgValues(String fOwner, String fName, String fDesc,
            Map<String, UnreachableClassFile.Cls> classes) {
        Set<Integer> vals = new TreeSet<>();
        int sites = 0;
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                List<UnreachableClassFile.Insn> insns = m.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
                for (int i = 0; i < insns.size(); i++) {
                    UnreachableClassFile.Insn ins = insns.get(i);
                    if (ins.op() != 184 || !fOwner.equals(ins.owner())
                            || !fName.equals(ins.name()) || !fDesc.equals(ins.desc())) continue;
                    sites++;
                    if (i == 0 || targets.contains(ins.pc())) return null;
                    UnreachableClassFile.Insn prev = insns.get(i - 1);
                    Integer cv = UnreachableHierarchy.intConstOf(prev);
                    if (cv != null) { vals.add(cv); continue; }
                    Integer slot = UnreachableHierarchy.intLoadSlot(prev);
                    if ("<init>".equals(m.name()) && slot != null
                            && collectCtorParamVals(c.name(), m.desc(), slot, classes, new HashSet<>(), vals)) {
                        continue;
                    }
                    return null;
                }
            }
        }
        return sites > 0 ? vals : null;
    }

    private static boolean collectCtorParamVals(String owner, String desc, int slot,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> visiting, Set<Integer> vals) {
        if (!visiting.add(owner + "#" + desc + "@" + slot)) return false;
        int paramIdx = paramIndexForSlot(desc, slot);
        if (paramIdx < 0) return false;
        int argCount = UnreachableHierarchy.countArgs(desc), sites = 0;
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                for (int i = 0; i < m.insns().size(); i++) {
                    UnreachableClassFile.Insn ins = m.insns().get(i);
                    if (ins.op() != 183 || !"<init>".equals(ins.name())
                            || !owner.equals(ins.owner()) || !desc.equals(ins.desc())) continue;
                    sites++;
                    if (!collectCallArgVals(c, m, i, paramIdx, argCount, classes, visiting, vals)) return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean collectCallArgVals(UnreachableClassFile.Cls caller, UnreachableClassFile.Mth m,
            int callIdx, int paramIdx, int argCount, Map<String, UnreachableClassFile.Cls> classes,
            Set<String> visiting, Set<Integer> vals) {
        int idx = skipTrailingArgs(m.insns(), callIdx - 1, argCount - 1 - paramIdx);
        if (idx < 0) return false;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        UnreachableClassFile.Insn arg = m.insns().get(idx);
        if (collectTernaryVals(m.insns(), idx, targets, vals)) return true;
        if (targets.contains(arg.pc())) return false;
        Integer direct = UnreachableHierarchy.intConstOf(arg);
        if (direct != null) { vals.add(direct); return true; }
        Integer fwdSlot = UnreachableHierarchy.intLoadSlot(arg);
        return fwdSlot != null && "<init>".equals(m.name())
                && collectCtorParamVals(caller.name(), m.desc(), fwdSlot, classes, visiting, vals);
    }

    private static int skipTrailingArgs(List<UnreachableClassFile.Insn> insns, int start, int trailing) {
        int idx = start;
        for (int a = 0; a < trailing; a++) {
            if (idx < 0) return -1;
            int op = insns.get(idx).op();
            if (op >= 1 && op <= 45 && !(op >= 18 && op <= 20)) { idx--; continue; }
            if (op == 50 && idx >= 3 && insns.get(idx - 1).op() == 3
                    && insns.get(idx - 2).op() == 180 && insns.get(idx - 3).op() == 42) {
                idx -= 4; continue;
            }
            return -1;
        }
        return idx;
    }

    private static boolean collectTernaryVals(List<UnreachableClassFile.Insn> insns, int idx,
            Set<Integer> targets, Set<Integer> vals) {
        if (idx < 3 || idx + 1 >= insns.size()) return false;
        UnreachableClassFile.Insn armB = insns.get(idx), jump = insns.get(idx - 1);
        UnreachableClassFile.Insn armA = insns.get(idx - 2), cond = insns.get(idx - 3);
        if (jump.op() != 167 || jump.branchTargets() == null || jump.branchTargets()[0] != insns.get(idx + 1).pc()) {
            return false;
        }
        if (cond.branchTargets() == null || cond.branchTargets()[0] != armB.pc() || targets.contains(armA.pc())) {
            return false;
        }
        Integer a = UnreachableHierarchy.intConstOf(armA), b = UnreachableHierarchy.intConstOf(armB);
        if (a == null || b == null) return false;
        vals.add(a); vals.add(b);
        return true;
    }

    private static int paramIndexForSlot(String desc, int targetSlot) {
        int slot = 1, idx = 0;
        for (int i = 1; desc.charAt(i) != ')'; i++) {
            char ch = desc.charAt(i);
            if (ch == 'I' && slot == targetSlot) return idx;
            if (ch == 'L') i = desc.indexOf(';', i);
            else if (ch == '[') {
                while (desc.charAt(i) == '[') i++;
                if (desc.charAt(i) == 'L') i = desc.indexOf(';', i);
            }
            slot += (ch == 'J' || ch == 'D') ? 2 : 1;
            idx++;
        }
        return -1;
    }
}
