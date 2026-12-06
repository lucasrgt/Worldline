import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Inter-procedural bytecode proofs: constant boolean/int fields across live CFG writes and
 * bounded constant-argument static factory proofs.
 */
final class UnreachableProofs {
    private UnreachableProofs() { }

    static void findConstantFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachableMethods, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> outVals, Map<String, String> outProofs) {
        Map<String, Set<String>> writes = new HashMap<>();
        Map<String, Integer> nonInitWrites = new HashMap<>();
        for (String mkey : reachableMethods) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            UnreachableCfg.CfgResult cfg = cfgs.get(mkey);
            if (m == null || cfg == null) continue;
            for (int i = 0; i < m.insns().size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = m.insns().get(i);
                if (ins.op() != 179 && ins.op() != 181) continue;
                String decl = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
                if (decl == null) continue;
                String declOwner = decl.substring(0, decl.indexOf('#'));
                boolean initWrite = owner.equals(declOwner)
                        && ((ins.op() == 179 && "<clinit>".equals(m.name()))
                                || (ins.op() == 181 && "<init>".equals(m.name())));
                if (!initWrite) nonInitWrites.merge(decl, 1, Integer::sum);
                String val = "VAR";
                if (i > 0 && cfg.live().get(i - 1) && !cfg.liveTargets().contains(ins.pc())) {
                    Integer cv = UnreachableHierarchy.intConstOf(m.insns().get(i - 1));
                    if (cv != null) val = "I" + cv;
                }
                writes.computeIfAbsent(decl, k -> new TreeSet<>()).add(val);
            }
        }
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Fld f : c.fields()) {
                if (!"Z".equals(f.desc()) && !"I".equals(f.desc())) continue;
                String fk = c.name() + "#" + f.name() + ":" + f.desc();
                Set<String> w = writes.getOrDefault(fk, Set.of());
                if (w.isEmpty() || w.equals(Set.of("I0"))) {
                    outVals.put(fk, 0);
                    outProofs.put(fk, "const-field-zero:" + fk);
                } else if (!w.contains("VAR") && w.size() == 1 && nonInitWrites.getOrDefault(fk, 0) == 0) {
                    int val = Integer.parseInt(w.iterator().next().substring(1));
                    if (verifiedUnconditionalInit(c, f, fk, val, classes, reachableMethods)) {
                        outVals.put(fk, val);
                        outProofs.put(fk, "const-field-init:" + fk + "=" + val);
                    }
                }
            }
        }
    }

    static Map<String, Map<Integer, UnreachableCfg.GuardReason>> findConstFactoryGuards(
            Map<String, UnreachableClassFile.Cls> classes) {
        Map<String, Map<Integer, UnreachableCfg.GuardReason>> result = new HashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                if ((m.access() & UnreachableClassFile.ACC_STATIC) == 0
                        || !m.desc().startsWith("(I)L")) continue;
                List<UnreachableClassFile.Insn> insns = m.insns();
                Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
                String mkey = c.name() + "#" + m.sig();
                for (int i = 2; i < insns.size(); i++) {
                    UnreachableClassFile.Insn br = insns.get(i);
                    if (br.op() != 160 || targets.contains(br.pc())) continue;
                    if (insns.get(i - 2).op() != 26 || targets.contains(insns.get(i - 1).pc())) continue;
                    Integer kVal = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                    if (kVal != null && factoryNeverReceives(c.name(), m.name(), m.desc(), kVal, classes)) {
                        result.computeIfAbsent(mkey, x -> new LinkedHashMap<>())
                                .put(i, new UnreachableCfg.GuardReason("factory",
                                        mkey + ":never=" + kVal, true));
                    }
                }
            }
        }
        return result;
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
            for (Map.Entry<Integer, UnreachableCfg.GuardReason> ge : entry.getValue().entrySet()) {
                for (int i = ge.getKey() + 1; i < m.insns().size() && !cfg.live().get(i); i++) {
                    if (m.insns().get(i).op() == 187) {
                        out.put(m.insns().get(i).owner(),
                                "dead-class:const-factory-arg:" + ge.getValue().detail());
                    }
                }
            }
        }
        return out;
    }

    private static boolean factoryNeverReceives(String fOwner, String fName, String fDesc, int forbidden,
            Map<String, UnreachableClassFile.Cls> classes) {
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
                    if (i == 0 || targets.contains(ins.pc())) return false;
                    UnreachableClassFile.Insn prev = insns.get(i - 1);
                    Integer cv = UnreachableHierarchy.intConstOf(prev);
                    if (cv != null && cv != forbidden) continue;
                    Integer slot = intLoadSlot(prev);
                    if ("<init>".equals(m.name()) && slot != null
                            && ctorParamNeverEquals(c.name(), m.desc(), slot, forbidden,
                                    classes, new HashSet<>())) continue;
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean ctorParamNeverEquals(String owner, String desc, int slot, int forbidden,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> visiting) {
        if (!visiting.add(owner + "#" + desc + "@" + slot)) return false;
        int paramIdx = paramIndexForSlot(desc, slot);
        if (paramIdx < 0) return false;
        int argCount = UnreachableHierarchy.countArgs(desc);
        int sites = 0;
        for (UnreachableClassFile.Cls c : classes.values()) {
            for (UnreachableClassFile.Mth m : c.methods()) {
                for (int i = 0; i < m.insns().size(); i++) {
                    UnreachableClassFile.Insn ins = m.insns().get(i);
                    if (ins.op() != 183 || !"<init>".equals(ins.name())
                            || !owner.equals(ins.owner()) || !desc.equals(ins.desc())) continue;
                    sites++;
                    if (!callArgNeverEquals(c, m, i, paramIdx, argCount, forbidden, classes, visiting))
                        return false;
                }
            }
        }
        return sites > 0;
    }

    private static boolean callArgNeverEquals(UnreachableClassFile.Cls caller, UnreachableClassFile.Mth m,
            int callIdx, int paramIdx, int argCount, int forbidden,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> visiting) {
        int idx = skipTrailingArgs(m.insns(), callIdx - 1, argCount - 1 - paramIdx);
        if (idx < 0) return false;
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        UnreachableClassFile.Insn arg = m.insns().get(idx);
        if (isTernaryAvoiding(m.insns(), idx, forbidden, targets)) return true;
        if (targets.contains(arg.pc())) return false;
        Integer direct = UnreachableHierarchy.intConstOf(arg);
        if (direct != null) return direct != forbidden;
        Integer fwdSlot = intLoadSlot(arg);
        return fwdSlot != null && "<init>".equals(m.name())
                && ctorParamNeverEquals(caller.name(), m.desc(), fwdSlot, forbidden, classes, visiting);
    }

    private static int skipTrailingArgs(List<UnreachableClassFile.Insn> insns, int start, int trailing) {
        int idx = start;
        for (int a = 0; a < trailing; a++) {
            if (idx < 0) return -1;
            int op = insns.get(idx).op();
            if (op >= 1 && op <= 45 && !(op >= 18 && op <= 20)) { idx--; continue; }
            if (op == 50 && idx >= 3 && insns.get(idx - 1).op() == 3
                    && insns.get(idx - 2).op() == 180 && insns.get(idx - 3).op() == 42) {
                idx -= 4;
                continue;
            }
            return -1;
        }
        return idx;
    }

    private static boolean isTernaryAvoiding(List<UnreachableClassFile.Insn> insns, int idx,
            int forbidden, Set<Integer> targets) {
        if (idx < 3 || idx + 1 >= insns.size()) return false;
        UnreachableClassFile.Insn armB = insns.get(idx), jump = insns.get(idx - 1);
        UnreachableClassFile.Insn armA = insns.get(idx - 2), cond = insns.get(idx - 3);
        if (jump.op() != 167 || jump.branchTargets() == null || jump.branchTargets()[0] != insns.get(idx + 1).pc())
            return false;
        if (cond.branchTargets() == null || cond.branchTargets()[0] != armB.pc() || targets.contains(armA.pc()))
            return false;
        Integer a = UnreachableHierarchy.intConstOf(armA), b = UnreachableHierarchy.intConstOf(armB);
        return a != null && b != null && a != forbidden && b != forbidden;
    }

    private static boolean verifiedUnconditionalInit(UnreachableClassFile.Cls c, UnreachableClassFile.Fld f,
            String fk, int val, Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        if ((f.access() & UnreachableClassFile.ACC_STATIC) != 0) {
            UnreachableClassFile.Mth clinit = c.bySig().get("<clinit>()V");
            return clinit != null && setsBeforeBranch(c.name(), clinit, fk, val, true, classes);
        }
        int seenInits = 0;
        for (UnreachableClassFile.Mth m : c.methods()) {
            if (!"<init>".equals(m.name()) || !reachable.contains(c.name() + "#" + m.sig())) continue;
            seenInits++;
            if (!setsBeforeBranch(c.name(), m, fk, val, false, classes)) return false;
        }
        return seenInits > 0;
    }

    private static boolean setsBeforeBranch(String owner, UnreachableClassFile.Mth m, String fk,
            int expected, boolean isStatic, Map<String, UnreachableClassFile.Cls> classes) {
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        boolean seenSuper = isStatic;
        int putOp = isStatic ? 179 : 181;
        for (int i = 0; i < m.insns().size(); i++) {
            UnreachableClassFile.Insn ins = m.insns().get(i);
            if (targets.contains(ins.pc())) return false;
            if (!isStatic && ins.op() == 183 && "<init>".equals(ins.name())) {
                if (!seenSuper && owner.equals(ins.owner())) return true;
                if (!seenSuper) { seenSuper = true; continue; }
            }
            if (ins.op() == putOp && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) {
                if (!isStatic && (i < 2 || m.insns().get(i - 2).op() != 42)) return false;
                Integer cv = i > 0 ? UnreachableHierarchy.intConstOf(m.insns().get(i - 1)) : null;
                return cv != null && cv == expected;
            }
            if ((ins.op() >= 153 && ins.op() <= 171) || ins.op() == 198 || ins.op() == 199 || ins.op() == 200)
                return false;
            if (isStatic && ins.op() == 178 && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) return false;
            if (!isStatic && seenSuper) {
                if (ins.op() == 182 || ins.op() == 185) return false;
                if ((ins.op() == 183 || ins.op() == 184) && hasRefParam(ins.desc())) return false;
                if (ins.op() == 179 && (ins.desc().startsWith("L") || ins.desc().startsWith("["))) return false;
            }
        }
        return false;
    }

    private static boolean hasRefParam(String desc) {
        int end = desc.indexOf(')');
        for (int i = 1; i < end; i++) {
            char ch = desc.charAt(i);
            if (ch == 'L' || ch == '[') return true;
        }
        return false;
    }

    private static Integer intLoadSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 21) return ins.intVal();
        if (ins.op() >= 26 && ins.op() <= 29) return ins.op() - 26;
        return null;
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
