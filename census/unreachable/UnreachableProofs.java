import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Inter-procedural constant boolean/int field proofs across live CFG writes (including
 * constant-parameter constructor stores) and unconditional init verification.
 */
final class UnreachableProofs {
    private UnreachableProofs() { }

    static void findConstantFields(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachableMethods, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Integer> constParams, Map<String, Integer> outVals, Map<String, String> outProofs) {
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
                    UnreachableClassFile.Insn prev = m.insns().get(i - 1);
                    Integer cv = UnreachableHierarchy.intConstOf(prev);
                    if (cv == null) {
                        Integer ls = UnreachableHierarchy.intLoadSlot(prev);
                        if (ls != null) cv = constParams.get(mkey + "@" + ls);
                    }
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
            if ((ins.op() >= 153 && ins.op() <= 171) || ins.op() == 198 || ins.op() == 199 || ins.op() == 200) {
                return false;
            }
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
}
