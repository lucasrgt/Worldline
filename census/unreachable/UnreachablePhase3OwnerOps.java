import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Helper bytecode matchers and parameter-type narrowing for {@link UnreachablePhase3OwnerProofs}.
 */
final class UnreachablePhase3OwnerOps {
    private UnreachablePhase3OwnerOps() { }

    record SetterSpec(String base, String mkey, String sig, String field, String recipField) { }

    static Map<String, SetterSpec> findPairedSetters(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, String> onlyNonNullWriter = new HashMap<>();
        Set<String> multiWriter = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 181) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (!ins.desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes);
                if (fk == null || insns.get(i - 1).op() == 1) continue;
                String prev = onlyNonNullWriter.putIfAbsent(fk, mk);
                if (prev != null && !prev.equals(mk)) multiWriter.add(fk);
            }
        }
        Map<String, SetterSpec> out = new HashMap<>();
        for (Map.Entry<String, String> e : onlyNonNullWriter.entrySet()) {
            String fk = e.getKey(), mk = e.getValue();
            if (multiWriter.contains(fk)) continue;
            int hash = mk.indexOf('#');
            String base = mk.substring(0, hash);
            if (!fk.startsWith(base + "#")) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !("(L" + base + ";)V").equals(m.desc())) continue;
            SetterSpec sp = matchSetterBody(base, mk, m, fk, classes);
            if (sp != null && !multiWriter.contains(sp.recipField())
                    && mk.equals(onlyNonNullWriter.get(sp.recipField()))) {
                out.put(fk, sp);
            }
        }
        return out;
    }

    private static SetterSpec matchSetterBody(String base, String mk, UnreachableClassFile.Mth m,
            String fk, Map<String, UnreachableClassFile.Cls> classes) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        boolean hasNullGuard = false, hasSelfWrite = false, hasRecipWrite = false;
        String recip = null;
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 199 && i >= 1 && Integer.valueOf(1).equals(
                    UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) {
                hasNullGuard = true;
            }
            if (ins.op() == 166 && i >= 3 && insns.get(i - 3).op() == 42
                    && insns.get(i - 2).op() == 180
                    && Integer.valueOf(1).equals(
                            UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))
                    && ("L" + base + ";").equals(insns.get(i - 2).desc())) {
                recip = UnreachableHierarchy.resolveField(insns.get(i - 2).owner(),
                        insns.get(i - 2).name(), insns.get(i - 2).desc(), classes);
            }
            if (ins.op() == 181 && i >= 2) {
                String wf = UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes);
                if (fk.equals(wf)) {
                    if (insns.get(i - 1).op() == 1) continue;
                    if (Integer.valueOf(1).equals(
                            UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 2)))
                            && insns.get(i - 1).op() == 42) hasSelfWrite = true;
                    else return null;
                } else if (recip != null && recip.equals(wf)) {
                    if (insns.get(i - 1).op() == 1) continue;
                    if (insns.get(i - 2).op() == 42 && Integer.valueOf(1).equals(
                            UnreachableFreshInstanceProofs.aloadSlot(insns.get(i - 1)))) {
                        hasRecipWrite = true;
                    } else return null;
                }
            }
        }
        return (hasNullGuard && hasSelfWrite && hasRecipWrite && recip != null)
                ? new SetterSpec(base, mk, m.sig(), fk, recip) : null;
    }

    static boolean isSuperWrapper(String mk, String target,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        if (m == null) return false;
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.size() < 3 || insns.get(0).op() != 42 || insns.get(2).op() != 183
                || !Integer.valueOf(1).equals(
                        UnreachableFreshInstanceProofs.aloadSlot(insns.get(1)))) return false;
        String res = UnreachableHierarchy.resolveMethod(
                insns.get(2).owner(), insns.get(2).name() + insns.get(2).desc(), classes);
        return target.equals(res);
    }

    static boolean isSelfDismount(List<UnreachableClassFile.Insn> insns, int recvPos,
            int argPos, String recipField, Map<String, UnreachableClassFile.Cls> classes) {
        if (argPos < 1 || insns.get(argPos).op() != 180) return false;
        String fk = UnreachableHierarchy.resolveField(insns.get(argPos).owner(),
                insns.get(argPos).name(), insns.get(argPos).desc(), classes);
        if (!recipField.equals(fk)) return false;
        Integer rs = UnreachableFreshInstanceProofs.aloadSlot(insns.get(recvPos));
        return rs != null && rs.equals(
                UnreachableFreshInstanceProofs.aloadSlot(insns.get(argPos - 1)));
    }

    static boolean isGuardedSelfClear(List<UnreachableClassFile.Insn> insns, int recvPos,
            int argPos, String field, Map<String, UnreachableClassFile.Cls> classes) {
        if (recvPos < 1 || insns.get(recvPos).op() != 180) return false;
        String fk = UnreachableHierarchy.resolveField(insns.get(recvPos).owner(),
                insns.get(recvPos).name(), insns.get(recvPos).desc(), classes);
        if (!field.equals(fk)) return false;
        Integer as = UnreachableFreshInstanceProofs.aloadSlot(insns.get(argPos));
        return as != null && as.equals(
                UnreachableFreshInstanceProofs.aloadSlot(insns.get(recvPos - 1)));
    }

    static String inferRefType(UnreachableClassFile.Mth cm, String co,
            List<UnreachableClassFile.Insn> insns, int pos) {
        UnreachableClassFile.Insn ins = insns.get(pos);
        if (ins.op() == 180 || ins.op() == 178) {
            return ins.desc().startsWith("L")
                    ? ins.desc().substring(1, ins.desc().length() - 1) : null;
        }
        if (ins.op() == 192) return ins.owner();
        Integer slot = UnreachableFreshInstanceProofs.aloadSlot(ins);
        if (slot == null) return null;
        String instType = findDominatingInstanceof(insns, pos, slot);
        if (instType != null) return instType;
        if (slot == 0 && (cm.access() & UnreachableClassFile.ACC_STATIC) == 0) return co;
        int cur = (cm.access() & UnreachableClassFile.ACC_STATIC) != 0 ? 0 : 1;
        for (String pd : UnreachableRefFieldProofs.paramDescs(cm.desc())) {
            if (cur == slot && pd.startsWith("L")) return pd.substring(1, pd.length() - 1);
            cur += ("J".equals(pd) || "D".equals(pd)) ? 2 : 1;
        }
        for (int j = pos - 1; j >= 1; j--) {
            if (slot.equals(UnreachableFreshInstanceProofs.astoreSlot(insns.get(j)))) {
                UnreachableClassFile.Insn p = insns.get(j - 1);
                if (p.op() == 192) return p.owner();
                if (p.op() == 183 && "<init>".equals(p.name())) return p.owner();
                if (p.op() == 180 || p.op() == 178) {
                    return p.desc().startsWith("L")
                            ? p.desc().substring(1, p.desc().length() - 1) : null;
                }
                return null;
            }
        }
        return null;
    }

    static Map<String, Set<String>> collectNarrowParamTypes(String base,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String baseDesc = "L" + base + ";";
        Map<String, Set<String>> out = new HashMap<>();
        Set<String> unk = new HashSet<>();
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            String co = ck.substring(0, ck.indexOf('#'));
            List<UnreachableClassFile.Insn> insns = cm.insns();
            Set<Integer> targets = UnreachableHierarchy.allBranchTargets(cm);
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                int op = ins.op();
                if (op < 182 || op > 185 || !ins.desc().contains(baseDesc)) continue;
                List<String> pds = UnreachableRefFieldProofs.paramDescs(ins.desc());
                List<String> ts = UnreachableNonNullProofs.resolveTargets(
                        ins, op, classes, instantiated, dispatch);
                for (int a = 0; a < pds.size(); a++) {
                    if (!baseDesc.equals(pds.get(a))) continue;
                    int pos = UnreachableClosedTypeOps.locateArgOrRecv(
                            insns, i, a, pds.size(), targets);
                    String at = pos >= 0 ? inferRefType(cm, co, insns, pos) : null;
                    for (String tk : ts) {
                        UnreachableClassFile.Mth tm =
                                UnreachableFreshInstanceProofs.methodOf(tk, classes);
                        if (tm == null) continue;
                        int slot = UnreachablePhase3Proofs.paramSlotOf(tm, a);
                        String key = tk + "@" + slot;
                        String to = tk.substring(0, tk.indexOf('#'));
                        if (at == null || writesRefSlot(tm.insns(), slot)
                                || UnreachableHierarchy.isExternalOverride(
                                        to, tm.name(), tm.desc(), classes)) {
                            unk.add(key);
                        } else {
                            Set<String> s = out.computeIfAbsent(key, k -> new HashSet<>());
                            for (String ic : instantiated) {
                                if (UnreachableHierarchy.isSubtype(ic, at, classes)) s.add(ic);
                            }
                        }
                    }
                }
            }
        }
        out.keySet().removeAll(unk);
        return out;
    }

    private static String findDominatingInstanceof(
            List<UnreachableClassFile.Insn> insns, int pos, int slot) {
        if (pos < 3 || writesRefSlot(insns, slot)) return null;
        if (!Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(0)))
                || insns.get(1).op() != 193 || insns.get(2).op() != 153) return null;
        int skipPc = insns.get(2).branchTargets()[0], posPc = insns.get(pos).pc();
        if (skipPc <= posPc) return null;
        for (UnreachableClassFile.Insn ins : insns) {
            if (ins.pc() < skipPc) continue;
            int[] bt = ins.branchTargets();
            if (bt != null) {
                for (int t : bt) if (t > 0 && t <= posPc) return null;
            }
        }
        return insns.get(1).owner();
    }

    private static boolean writesRefSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            if (Integer.valueOf(slot).equals(UnreachableFreshInstanceProofs.astoreSlot(ins))) {
                return true;
            }
        }
        return false;
    }
}
