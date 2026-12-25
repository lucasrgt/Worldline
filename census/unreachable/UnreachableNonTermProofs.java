import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound mechanical proof for world-border lighting fixed-point non-terminating loops: detects a
 * world class {@code W} whose {@code getLight} returns a constant {@code L >= 2} past XZ border
 * {@code ±R}, {@code setLight} ignores writes past {@code ±R}, {@code canSeeSky} returns
 * {@code false} past {@code ±R}, {@code getBlock} returns {@code 0} past {@code ±R}, a box
 * stepper re-queues neighbors via {@code neighborChanged} whenever {@code getLight != val}, and
 * every live caller of {@code W.drain()} loops {@code while (w.drain() ...)}. Guards reached
 * exclusively inside that non-terminating loop are reported as {@code nonterm-branch} rows.
 */
final class UnreachableNonTermProofs {
    private UnreachableNonTermProofs() { }

    static Map<String, UnreachableAnalyzer.Finding> findAll(
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        Map<String, UnreachableAnalyzer.Finding> out = new LinkedHashMap<>();
        for (UnreachableClassFile.Cls w : classes.values()) {
            if (UnreachableAnalyzer.isThirdParty(w.name())) continue;
            BorderLightLoop loop = detectBorderLightLoop(w, classes, reachable, cfgs);
            if (loop == null) continue;
            String mkey = w.name() + "#" + loop.canSeeSky().sig();
            if (!reachable.contains(mkey)) continue;
            List<UnreachableClassFile.Insn> insns = loop.canSeeSky().insns();
            for (int idx : loop.borderBranchIdxs()) {
                String side = insns.get(idx).op() == 164 ? "always-taken" : "never-taken";
                String target = mkey + "@" + insns.get(idx).pc();
                String proof = "nonterm-branch:border-light-loop:" + w.name() + "#"
                        + loop.drainSig() + ":R=" + loop.radius() + ":" + side;
                out.put("nonterm-branch\t" + target,
                        new UnreachableAnalyzer.Finding("nonterm-branch", target, 0, 1, proof));
            }
        }
        return out;
    }

    private static BorderLightLoop detectBorderLightLoop(UnreachableClassFile.Cls w,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        BorderMth canSee = findBorderCanSeeSky(w);
        if (canSee == null || !hasBorderGetBlockZero(w, canSee.radius())) return null;
        int r = canSee.radius();
        LightRead read = findBorderGetLight(w, r, classes);
        UnreachableClassFile.Mth setLight = read == null ? null : findBorderSetLight(w, r, read.enumCls());
        NeighborMth nbr = setLight == null ? null : findNeighborChanged(w, read, canSee.mth());
        String queueField = nbr == null ? null : findQueueField(w, nbr.schedSig(), classes);
        String boxMkey = queueField == null ? null
                : findBoxStepper(w, read, setLight, canSee.mth(), nbr.mth(), classes, reachable);
        UnreachableClassFile.Mth drain = boxMkey == null ? null
                : findDrainMethod(w, queueField, boxMkey, classes);
        if (drain == null || !allDrainCallersLoop(w.name(), drain.sig(), classes, reachable, cfgs)
                || !canSeeOnlyCalledForPositiveEnum(w.name(), canSee.mth().sig(), read,
                        nbr.mth().sig(), boxMkey, classes, reachable, cfgs)) return null;
        return new BorderLightLoop(canSee.mth(), canSee.brIdxs(), drain.sig(), r);
    }

    private static BorderMth findBorderCanSeeSky(UnreachableClassFile.Cls w) {
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !"(III)Z".equals(m.desc())) continue;
            BorderMatch bm = matchXZBorderPrefix(m.insns(), 0, 1, 3);
            if (bm != null && isReturnZero(m.insns(), bm.outIdx())) {
                return new BorderMth(m, bm.radius(), new int[] { 2, 5, 8, 11 });
            }
        }
        return null;
    }

    private static boolean hasBorderGetBlockZero(UnreachableClassFile.Cls w, int r) {
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !"(III)I".equals(m.desc())) continue;
            BorderMatch bm = matchXZBorderPrefix(m.insns(), 0, 1, 3);
            if (bm != null && bm.radius() == r && isReturnZero(m.insns(), bm.outIdx())) return true;
        }
        return false;
    }

    private static boolean isReturnZero(List<UnreachableClassFile.Insn> ins, int idx) {
        return idx + 1 < ins.size() && ins.get(idx).op() == 3 && ins.get(idx + 1).op() == 172;
    }

    private static LightRead findBorderGetLight(UnreachableClassFile.Cls w, int r,
            Map<String, UnreachableClassFile.Cls> classes) {
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || !m.desc().startsWith("(L") || !m.desc().endsWith(";III)I")) continue;
            String enumCls = m.desc().substring(2, m.desc().indexOf(';'));
            UnreachableClassFile.Cls ec = classes.get(enumCls);
            if (ec == null || (ec.access() & UnreachableClassFile.ACC_ENUM) == 0) continue;
            List<UnreachableClassFile.Insn> insns = m.insns();
            for (int off = 0; off + 13 < insns.size(); off++) {
                BorderMatch bm = matchXZBorderPrefix(insns, off, 2, 4);
                if (bm == null || bm.radius() != r || bm.outIdx() + 2 >= insns.size()) continue;
                int ret = bm.outIdx();
                if (insns.get(ret).op() == 43 && insns.get(ret + 1).op() == 180
                        && enumCls.equals(insns.get(ret + 1).owner())
                        && "I".equals(insns.get(ret + 1).desc()) && insns.get(ret + 2).op() == 172) {
                    String posConst = findPositiveEnumConst(ec, insns.get(ret + 1).name());
                    if (posConst != null) return new LightRead(m, enumCls, posConst);
                }
            }
        }
        return null;
    }

    private static String findPositiveEnumConst(UnreachableClassFile.Cls ec, String intField) {
        UnreachableClassFile.Mth ctor = ec.bySig().get("<init>(Ljava/lang/String;II)V");
        UnreachableClassFile.Mth cl = ec.bySig().get("<clinit>()V");
        if (ctor == null || cl == null || !storesParam3ToField(ctor, ec.name(), intField)) return null;
        List<UnreachableClassFile.Insn> ins = cl.insns();
        for (int i = 0; i + 6 < ins.size(); i++) {
            if (ins.get(i).op() == 187 && ec.name().equals(ins.get(i).owner()) && ins.get(i + 5).op() == 183
                    && ins.get(i + 6).op() == 179 && ec.name().equals(ins.get(i + 6).owner())) {
                Integer v = UnreachableHierarchy.intConstOf(ins.get(i + 4));
                if (v != null && v >= 2) return ins.get(i + 6).name();
            }
        }
        return null;
    }

    private static boolean storesParam3ToField(UnreachableClassFile.Mth ctor, String owner, String fld) {
        List<UnreachableClassFile.Insn> ins = ctor.insns();
        for (int i = 2; i < ins.size(); i++) {
            if (ins.get(i).op() == 181 && owner.equals(ins.get(i).owner()) && fld.equals(ins.get(i).name())
                    && "I".equals(ins.get(i).desc()) && ins.get(i - 2).op() == 42
                    && slotIs(ins.get(i - 1), 3)) return true;
        }
        return false;
    }

    private static UnreachableClassFile.Mth findBorderSetLight(UnreachableClassFile.Cls w,
            int r, String enumCls) {
        String expected = "(L" + enumCls + ";IIII)V";
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !expected.equals(m.desc())) continue;
            BorderMatch bm = matchXZBorderPrefix(m.insns(), 0, 2, 4);
            if (bm != null && bm.radius() == r && m.insns().get(bm.outIdx()).op() == 177) return m;
        }
        return null;
    }

    private static NeighborMth findNeighborChanged(UnreachableClassFile.Cls w, LightRead read,
            UnreachableClassFile.Mth canSee) {
        String expected = "(L" + read.enumCls() + ";IIII)V";
        String schedDesc = "(L" + read.enumCls() + ";IIIIII)V";
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !expected.equals(m.desc())) continue;
            boolean sawCanSee = false, sawGetLight = false;
            String schedSig = null;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() != 182 || !w.name().equals(ins.owner())) continue;
                String s = ins.name() + ins.desc();
                if (s.equals(canSee.sig())) sawCanSee = true;
                else if (s.equals(read.mth().sig())) sawGetLight = true;
                else if (schedDesc.equals(ins.desc())) schedSig = s;
            }
            if (sawCanSee && sawGetLight && schedSig != null) return new NeighborMth(m, schedSig);
        }
        return null;
    }

    private static String findQueueField(UnreachableClassFile.Cls w, String schedSig,
            Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Mth sched = w.bySig().get(schedSig);
        if (sched == null) return null;
        List<UnreachableClassFile.Mth> check = new ArrayList<>();
        check.add(sched);
        for (UnreachableClassFile.Insn ins : sched.insns()) {
            if (ins.op() == 182 && w.name().equals(ins.owner()) && ins.desc().endsWith("Z)V")) {
                UnreachableClassFile.Mth sub = w.bySig().get(ins.name() + ins.desc());
                if (sub != null) check.add(sub);
            }
        }
        for (UnreachableClassFile.Mth m : check) {
            List<UnreachableClassFile.Insn> ins = m.insns();
            for (int i = 0; i + 2 < ins.size(); i++) {
                if (ins.get(i).op() != 180 || !"Ljava/util/List;".equals(ins.get(i).desc())) continue;
                for (int j = i + 1; j < Math.min(ins.size(), i + 16); j++) {
                    if ((ins.get(j).op() == 185 || ins.get(j).op() == 182) && "add".equals(ins.get(j).name())) {
                        return UnreachableHierarchy.resolveField(
                                ins.get(i).owner(), ins.get(i).name(), ins.get(i).desc(), classes);
                    }
                }
            }
        }
        return null;
    }

    private static String findBoxStepper(UnreachableClassFile.Cls w, LightRead read,
            UnreachableClassFile.Mth setL, UnreachableClassFile.Mth canSee, UnreachableClassFile.Mth nbr,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable) {
        String expected = "(L" + w.name() + ";)V";
        for (String mk : reachable) {
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            if (m == null || !expected.equals(m.desc())) continue;
            int mask = 0;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() != 182 || !w.name().equals(ins.owner())) continue;
                String s = ins.name() + ins.desc();
                if (s.equals(read.mth().sig())) mask |= 1;
                else if (s.equals(setL.sig())) mask |= 2;
                else if (s.equals(canSee.sig())) mask |= 4;
                else if (s.equals(nbr.sig())) mask |= 8;
            }
            if (mask == 15) return mk;
        }
        return null;
    }

    private static UnreachableClassFile.Mth findDrainMethod(UnreachableClassFile.Cls w,
            String queueField, String boxMkey, Map<String, UnreachableClassFile.Cls> classes) {
        int h = boxMkey.indexOf('#');
        String bOwner = boxMkey.substring(0, h), bSig = boxMkey.substring(h + 1);
        for (UnreachableClassFile.Mth m : w.methods()) {
            if ((m.access() & UnreachableClassFile.ACC_STATIC) != 0 || !"()Z".equals(m.desc())) continue;
            int mask = 0;
            for (UnreachableClassFile.Insn ins : m.insns()) {
                if (ins.op() == 180 && queueField.equals(UnreachableHierarchy.resolveField(
                        ins.owner(), ins.name(), ins.desc(), classes))) mask |= 1;
                if ((ins.op() == 185 || ins.op() == 182) && "remove".equals(ins.name())) mask |= 2;
                if (ins.op() == 182 && bOwner.equals(ins.owner())
                        && bSig.equals(ins.name() + ins.desc())) mask |= 4;
            }
            if (mask == 7) return m;
        }
        return null;
    }

    private static boolean allDrainCallersLoop(String wCls, String drainSig,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        return allCallsMatch(wCls, drainSig, classes, reachable, cfgs,
                (ck, insns, i) -> isLoopingDrainSite(insns, i));
    }

    private static boolean canSeeOnlyCalledForPositiveEnum(String wCls, String canSeeSig,
            LightRead read, String nbrSig, String boxMkey,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs) {
        String nbrKey = wCls + "#" + nbrSig;
        return allCallsMatch(wCls, canSeeSig, classes, reachable, cfgs, (ck, insns, i) ->
                (ck.equals(nbrKey) || ck.equals(boxMkey))
                        && guardedByEnumConst(insns, i, read.enumCls(), read.posConst()));
    }

    private static boolean allCallsMatch(String wCls, String sig,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, CallPred pred) {
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                UnreachableClassFile.Insn ins = insns.get(i);
                if (!cfg.live().get(i) || ins.op() != 182 || !sig.equals(ins.name() + ins.desc())
                        || !UnreachableHierarchy.isSubtype(ins.owner(), wCls, classes)) continue;
                sites++;
                if (!pred.test(ck, insns, i)) return false;
            }
        }
        return sites > 0;
    }

    private static boolean isLoopingDrainSite(List<UnreachableClassFile.Insn> insns, int i) {
        if (i == 0 || i + 1 >= insns.size()) return false;
        int loopStartPc = insns.get(i - 1).pc(), nextOp = insns.get(i + 1).op();
        if (nextOp == 154 && insns.get(i + 1).branchTargets()[0] == loopStartPc) return true;
        if (nextOp != 153) return false;
        for (int j = i + 2; j < Math.min(insns.size(), i + 8); j++) {
            if (insns.get(j).op() == 167 && insns.get(j).branchTargets()[0] == loopStartPc) return true;
        }
        return false;
    }

    private static boolean guardedByEnumConst(List<UnreachableClassFile.Insn> insns, int callIdx,
            String enumCls, String posConst) {
        for (int k = callIdx - 1; k >= Math.max(1, callIdx - 12); k--) {
            if (insns.get(k).op() == 166 && insns.get(k - 1).op() == 178
                    && enumCls.equals(insns.get(k - 1).owner()) && posConst.equals(insns.get(k - 1).name())
                    && insns.get(k).branchTargets()[0] > insns.get(callIdx).pc()) return true;
        }
        return false;
    }

    private static BorderMatch matchXZBorderPrefix(List<UnreachableClassFile.Insn> insns, int off,
            int xSlot, int zSlot) {
        if (off + 12 >= insns.size()) return null;
        Integer xLo = UnreachableHierarchy.intConstOf(insns.get(off + 1));
        Integer zLo = UnreachableHierarchy.intConstOf(insns.get(off + 4));
        Integer xHi = UnreachableHierarchy.intConstOf(insns.get(off + 7));
        Integer zHi = UnreachableHierarchy.intConstOf(insns.get(off + 10));
        if (xLo == null || zLo == null || xHi == null || zHi == null) return null;
        int r = xHi;
        if (r < 1_000_000 || xLo != -r || zLo != -r || zHi != r) return null;
        if (!slotIs(insns.get(off), xSlot) || insns.get(off + 2).op() != 161
                || !slotIs(insns.get(off + 3), zSlot) || insns.get(off + 5).op() != 161
                || !slotIs(insns.get(off + 6), xSlot) || insns.get(off + 8).op() != 162
                || !slotIs(insns.get(off + 9), zSlot)) return null;
        int outPc = insns.get(off + 2).branchTargets()[0];
        if (insns.get(off + 5).branchTargets()[0] != outPc
                || insns.get(off + 8).branchTargets()[0] != outPc) return null;
        int op11 = insns.get(off + 11).op(), bt11 = insns.get(off + 11).branchTargets()[0];
        if (op11 == 164 && outPc == insns.get(off + 12).pc() && bt11 > outPc) return new BorderMatch(r, off + 12);
        if (op11 == 163 && bt11 == outPc) {
            for (int k = off + 12; k < insns.size(); k++) {
                if (insns.get(k).pc() == outPc) return new BorderMatch(r, k);
            }
        }
        return null;
    }

    private static boolean slotIs(UnreachableClassFile.Insn ins, int s) {
        return Integer.valueOf(s).equals(UnreachableHierarchy.intLoadSlot(ins));
    }

    @FunctionalInterface private interface CallPred {
        boolean test(String ck, List<UnreachableClassFile.Insn> ins, int i);
    }
    private record BorderMatch(int radius, int outIdx) { }
    private record BorderMth(UnreachableClassFile.Mth mth, int radius, int[] brIdxs) { }
    private record LightRead(UnreachableClassFile.Mth mth, String enumCls, String posConst) { }
    private record NeighborMth(UnreachableClassFile.Mth mth, String schedSig) { }
    private record BorderLightLoop(UnreachableClassFile.Mth canSeeSky, int[] borderBranchIdxs,
            String drainSig, int radius) { }
}
