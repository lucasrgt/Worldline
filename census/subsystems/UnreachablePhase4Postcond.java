import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4 postcondition and two-pass column invariant proofs.
 */
final class UnreachablePhase4Postcond {
    private UnreachablePhase4Postcond() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        findRedundantCalleePostcond(classes, reachable, cfgs, out);
        findTwoPassTrunkInvariants(classes, reachable, cfgs, out);
        UnreachablePhase4DomProofs.findAll(classes, reachable, instantiated, cfgs, dispatch, out);
    }

    private record PostSpec(String readSig, String q1Sig, String q2Sig) { }

    private static void findRedundantCalleePostcond(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        Map<String, String> staticTypes = findStaticFieldConcreteTypes(classes, reachable, cfgs);
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 4; i + 12 < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 153 || insns.get(i - 1).op() != 182
                        || !insns.get(i - 1).desc().endsWith("III)Z")) continue;
                int gsIdx = findGetStaticBefore(insns, i - 1);
                if (gsIdx < 0) continue;
                String sfk = UnreachableHierarchy.resolveField(insns.get(gsIdx).owner(),
                        insns.get(gsIdx).name(), insns.get(gsIdx).desc(), classes);
                String concrete = sfk == null ? null : staticTypes.get(sfk);
                if (concrete == null) continue;
                String calleeMk = UnreachableHierarchy.resolveMethod(
                        concrete, insns.get(i - 1).name() + insns.get(i - 1).desc(), classes);
                PostSpec spec = calleeMk == null ? null
                        : matchBelowBlockPostcond(calleeMk, classes, cfgs);
                if (spec == null) continue;
                int endPc = insns.get(i).branchTargets()[0];
                Integer idSlot = UnreachableHierarchy.intLoadSlot(insns.get(i + 1));
                if (idSlot == null || insns.get(i + 2).op() != 153
                        || insns.get(i + 2).branchTargets()[0] != endPc
                        || !matchesPriorBelowRead(insns, gsIdx, idSlot, spec.readSig)) continue;
                out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 2,
                        new UnreachableCfg.GuardReason("callee-postcond", calleeMk + ":id!=0", false));
                if (idSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 3)))
                        && insns.get(i + 4).op() == 178 && insns.get(i + 5).op() == 180
                        && insns.get(i + 6).op() == 159
                        && insns.get(i + 6).branchTargets()[0] == endPc) {
                    String kSfk = UnreachableHierarchy.resolveField(insns.get(i + 4).owner(),
                            insns.get(i + 4).name(), insns.get(i + 4).desc(), classes);
                    String kType = kSfk == null ? null : staticTypes.get(kSfk);
                    if (kType != null && returnsConstFalse(kType, spec.q1Sig, classes)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 6,
                                new UnreachableCfg.GuardReason("callee-postcond",
                                        kType + "." + spec.q1Sig + "=0", false));
                    }
                }
                if (insns.get(i + 7).op() == 178
                        && idSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 8)))
                        && insns.get(i + 9).op() == 50 && insns.get(i + 10).op() == 180
                        && insns.get(i + 11).op() == 182 && insns.get(i + 12).op() == 153
                        && spec.q2Sig.equals(insns.get(i + 11).name() + insns.get(i + 11).desc())) {
                    out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 12,
                            new UnreachableCfg.GuardReason("callee-postcond",
                                    calleeMk + ":" + spec.q2Sig, false));
                }
            }
        }
    }

    private static PostSpec matchBelowBlockPostcond(String mk,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
        UnreachableCfg.CfgResult cfg = cfgs.get(mk);
        if (m == null || cfg == null) return null;
        List<UnreachableClassFile.Insn> insns = m.insns();
        String readSig = null, q1Sig = null, q2Sig = null;
        boolean hasZero = false;
        int retTrue = 0;
        for (int i = 0; i < insns.size(); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            if (ins.op() == 182 && "(III)I".equals(ins.desc()) && i >= 3
                    && insns.get(i - 2).op() == 100 && insns.get(i - 3).op() == 4) {
                readSig = ins.name() + ins.desc();
            }
            if (ins.op() == 153 && i >= 1
                    && UnreachableHierarchy.intLoadSlot(insns.get(i - 1)) != null) hasZero = true;
            if (ins.op() == 182 && "()Z".equals(ins.desc()) && i >= 1) {
                int prev = insns.get(i - 1).op();
                if (prev == 50) q1Sig = ins.name() + ins.desc();
                else if (prev == 180 || prev == 182) q2Sig = ins.name() + ins.desc();
            }
            if (ins.op() == 172 && i >= 1) {
                Integer cv = UnreachableHierarchy.intConstOf(insns.get(i - 1));
                if (cv == null || cv != 0) retTrue++;
            }
        }
        return (readSig != null && hasZero && q1Sig != null && q2Sig != null && retTrue == 1)
                ? new PostSpec(readSig, q1Sig, q2Sig) : null;
    }

    private static boolean matchesPriorBelowRead(List<UnreachableClassFile.Insn> insns, int before,
            int idSlot, String readSig) {
        for (int j = before - 1; j >= Math.max(4, before - 25); j--) {
            if (Integer.valueOf(idSlot).equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))
                    && insns.get(j - 1).op() == 182
                    && readSig.equals(insns.get(j - 1).name() + insns.get(j - 1).desc())) {
                return true;
            }
        }
        return false;
    }

    private static int findGetStaticBefore(List<UnreachableClassFile.Insn> insns, int callIdx) {
        for (int j = callIdx - 1; j >= Math.max(0, callIdx - 12); j--) {
            if (insns.get(j).op() == 178 && insns.get(j).desc().startsWith("L")) return j;
        }
        return -1;
    }

    private static boolean returnsConstFalse(String cls, String sig,
            Map<String, UnreachableClassFile.Cls> classes) {
        String mk = UnreachableHierarchy.resolveMethod(cls, sig, classes);
        UnreachableClassFile.Mth m = mk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(mk, classes);
        return m != null && m.insns().size() == 2
                && m.insns().get(0).op() == 3 && m.insns().get(1).op() == 172;
    }

    static Map<String, String> findStaticFieldConcreteTypes(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, String> out = new HashMap<>();
        Set<String> varied = new HashSet<>();
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 1; i < insns.size(); i++) {
                if (!cfg.live().get(i) || insns.get(i).op() != 179
                        || !insns.get(i).desc().startsWith("L")) continue;
                String fk = UnreachableHierarchy.resolveField(
                        insns.get(i).owner(), insns.get(i).name(), insns.get(i).desc(), classes);
                if (fk == null) continue;
                String type = findNewTypeBeforePutStatic(insns, i);
                if (type == null) varied.add(fk);
                else {
                    String prev = out.putIfAbsent(fk, type);
                    if (prev != null && !prev.equals(type)) varied.add(fk);
                }
            }
        }
        out.keySet().removeAll(varied);
        return out;
    }

    private static String findNewTypeBeforePutStatic(List<UnreachableClassFile.Insn> insns, int idx) {
        for (int j = idx - 1; j >= Math.max(0, idx - 28); j--) {
            if (insns.get(j).op() == 179) break;
            if (insns.get(j).op() == 187) return insns.get(j).owner();
        }
        return null;
    }

    private static void findTwoPassTrunkInvariants(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            if (UnreachableAnalyzer.isThirdParty(mk.substring(0, mk.indexOf('#')))) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || !m.desc().endsWith("III)Z")) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int i = 8; i + 7 < insns.size(); i++) {
                if (!cfg.live().get(i + 7)) continue;
                if (insns.get(i).op() == 182 && "(III)I".equals(insns.get(i).desc())
                        && insns.get(i + 3).op() == 153 && insns.get(i + 5).op() == 178
                        && insns.get(i + 6).op() == 180 && insns.get(i + 7).op() == 160) {
                    Integer idSlot = UnreachableHierarchy.intStoreSlot(insns.get(i + 1));
                    if (idSlot == null
                            || !idSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 2)))
                            || !idSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 4)))) {
                        continue;
                    }
                    String kField = insns.get(i + 5).owner() + "#" + insns.get(i + 5).name();
                    String readSig = insns.get(i).name() + insns.get(i).desc();
                    if (hasPriorPassChecking0OrK(insns, i, readSig, kField)) {
                        out.computeIfAbsent(mk, k -> new LinkedHashMap<>()).putIfAbsent(i + 7,
                                new UnreachableCfg.GuardReason("two-pass-column", "0|" + kField, false));
                    }
                }
            }
        }
    }

    private static boolean hasPriorPassChecking0OrK(List<UnreachableClassFile.Insn> insns,
            int pass2Idx, String readSig, String kField) {
        int pass1Check = -1;
        for (int j = 4; j < pass2Idx - 10; j++) {
            if (insns.get(j).op() == 182 && readSig.equals(insns.get(j).name() + insns.get(j).desc())
                    && j + 7 < pass2Idx && insns.get(j + 3).op() == 153
                    && insns.get(j + 5).op() == 178
                    && kField.equals(insns.get(j + 5).owner() + "#" + insns.get(j + 5).name())
                    && insns.get(j + 7).op() == 159) {
                pass1Check = j;
                break;
            }
        }
        if (pass1Check < 0) return false;
        boolean hasBailout = false;
        for (int j = pass1Check + 7; j < pass2Idx; j++) {
            if (insns.get(j).op() == 172 && j > 0 && insns.get(j - 1).op() == 3) hasBailout = true;
            if (insns.get(j).op() == 182 && insns.get(j).desc().startsWith("(IIII")) {
                boolean writesK = j >= 3 && insns.get(j - 2).op() == 178
                        && kField.equals(insns.get(j - 2).owner() + "#" + insns.get(j - 2).name());
                boolean writesYMinus1 = j >= 6 && insns.get(j - 4).op() == 100
                        && insns.get(j - 5).op() == 4;
                boolean writesKMeta = j >= 4 && insns.get(j - 3).op() == 178
                        && kField.equals(insns.get(j - 3).owner() + "#" + insns.get(j - 3).name());
                if (!writesK && !writesYMinus1 && !writesKMeta) return false;
            }
        }
        return hasBailout;
    }
}
