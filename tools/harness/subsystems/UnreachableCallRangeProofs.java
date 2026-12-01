import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound interprocedural loop-bounded integer call-argument proofs over closed JAR bytecode:
 * offset loops {@code k - base in [0, this.n)} and downward loops {@code v in [0, this.e - n]}.
 */
final class UnreachableCallRangeProofs {
    private UnreachableCallRangeProofs() { }

    static void findLoopBoundedIntArgs(Map<String, UnreachableClassFile.Cls> classes,
            Set<String> reachable, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, int[]> intFieldRanges,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mkey : reachable) {
            int hash = mkey.indexOf('#');
            String owner = mkey.substring(0, hash);
            UnreachableClassFile.Cls c = classes.get(owner);
            if (c == null) continue;
            UnreachableClassFile.Mth m = c.bySig().get(mkey.substring(hash + 1));
            if (m == null || !m.desc().startsWith("(I)")
                    || (m.access() & UnreachableClassFile.ACC_STATIC) != 0
                    || UnreachableBounds.hasWide(m.insns())
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            if (writesIntSlot(m.insns(), 1)) continue;
            String nField = uniqueCallerOffsetLoopField(
                    owner, m, classes, reachable, cfgs, intFieldRanges);
            if (nField != null) markOffsetLoopBounds(mkey, m, nField, classes, out);
            String eField = uniqueCallerDownLoopField(
                    owner, m, classes, reachable, cfgs, intFieldRanges);
            if (eField != null) markSymAbsBounds(mkey, m, eField, classes, out);
        }
    }

    private static String uniqueCallerOffsetLoopField(String owner, UnreachableClassFile.Mth target,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> ranges) {
        String field = null;
        int sites = 0;
        for (String ck : reachable) {
            int hash = ck.indexOf('#');
            String co = ck.substring(0, hash);
            UnreachableClassFile.Cls cc = classes.get(co);
            if (cc == null) continue;
            UnreachableClassFile.Mth cm = cc.bySig().get(ck.substring(hash + 1));
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                if (!couldInvokeSelf(insns.get(i), owner, target, classes)) continue;
                sites++;
                String f = co.equals(owner) ? matchOffsetLoopArg(cm, i, classes, ranges) : null;
                if (f == null || (field != null && !field.equals(f))) return null;
                field = f;
            }
        }
        return sites > 0 ? field : null;
    }

    private static String matchOffsetLoopArg(UnreachableClassFile.Mth cm, int callIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> ranges) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        if (callIdx < 11 || insns.get(callIdx - 1).op() != 100
                || insns.get(callIdx - 4).op() != 42) return null;
        Integer kSlot = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 3));
        Integer baseSlot = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2));
        if (kSlot == null || baseSlot == null || writesIntSlot(insns, baseSlot)) return null;
        for (int j = callIdx - 5; j >= 9; j--) {
            if (insns.get(j).op() != 162
                    || !kSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 2)))) continue;
            Integer limSlot = UnreachableHierarchy.intLoadSlot(insns.get(j - 1));
            if (limSlot == null) continue;
            if (!baseSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 9)))
                    || !kSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(j - 8)))
                    || !baseSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 7)))
                    || insns.get(j - 6).op() != 42 || insns.get(j - 5).op() != 180
                    || insns.get(j - 4).op() != 96
                    || !limSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(j - 3)))) continue;
            String nf = UnreachableHierarchy.resolveField(
                    insns.get(j - 5).owner(), insns.get(j - 5).name(), "I", classes);
            int[] nr = nf != null ? ranges.get(nf) : null;
            if (nr != null && nr[2] >= 0 && nr[3] <= 100000
                    && onlyInitAndInc(insns, kSlot, j - 8, 1)) return nf;
        }
        return null;
    }

    private static void markOffsetLoopBounds(String mkey, UnreachableClassFile.Mth m, String nField,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        for (int i = 1; i < insns.size(); i++) {
            UnreachableClassFile.Insn br = insns.get(i);
            if (br.op() == 155 && !targets.contains(br.pc())
                    && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i,
                        new UnreachableCfg.GuardReason(
                                "call-arg-range", "arg0in[0," + nField + ")", false));
            } else if ((br.op() == 161 || br.op() == 162) && i >= 3
                    && !UnreachableBounds.anyTarget(insns, targets, i - 2, i)
                    && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 3)))
                    && insns.get(i - 2).op() == 42 && insns.get(i - 1).op() == 180
                    && nField.equals(UnreachableHierarchy.resolveField(
                            insns.get(i - 1).owner(), insns.get(i - 1).name(), "I", classes))) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i,
                        new UnreachableCfg.GuardReason(
                                "call-arg-range", "arg0in[0," + nField + ")", br.op() == 161));
            }
        }
    }

    private static String uniqueCallerDownLoopField(String owner, UnreachableClassFile.Mth target,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Map<String, UnreachableCfg.CfgResult> cfgs, Map<String, int[]> ranges) {
        String eField = null;
        int sites = 0;
        for (String ck : reachable) {
            int hash = ck.indexOf('#');
            String co = ck.substring(0, hash);
            UnreachableClassFile.Cls cc = classes.get(co);
            if (cc == null) continue;
            UnreachableClassFile.Mth cm = cc.bySig().get(ck.substring(hash + 1));
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 0; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                if (!couldInvokeSelf(insns.get(i), owner, target, classes)) continue;
                sites++;
                String ef = co.equals(owner) ? matchDownLoopArg(cm, i, classes, ranges) : null;
                if (ef == null || (eField != null && !eField.equals(ef))) return null;
                eField = ef;
            }
        }
        return sites > 0 ? eField : null;
    }

    private static String matchDownLoopArg(UnreachableClassFile.Mth cm, int callIdx,
            Map<String, UnreachableClassFile.Cls> classes, Map<String, int[]> ranges) {
        List<UnreachableClassFile.Insn> insns = cm.insns();
        if (callIdx < 10 || insns.get(callIdx - 2).op() != 42) return null;
        Integer vSlot = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 1));
        if (vSlot == null) return null;
        int hdr = -1;
        for (int j = callIdx - 3; j >= 1; j--) {
            if (insns.get(j).op() == 155
                    && vSlot.equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 1)))) {
                hdr = j - 1;
                break;
            }
        }
        if (hdr < 12) return null;
        int initIdx = -1;
        Integer ySlot = null;
        for (int j = hdr - 1; j >= 6; j--) {
            if (vSlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))
                    && insns.get(j - 1).op() == 100 && insns.get(j - 2).op() == 46) {
                ySlot = UnreachableHierarchy.intLoadSlot(insns.get(j - 6));
                initIdx = j;
                break;
            }
        }
        if (initIdx < 0 || ySlot == null || !onlyInitAndInc(insns, vSlot, initIdx, -1)) return null;
        for (int j = initIdx - 7; j >= 10; j--) {
            if (!ySlot.equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))
                    || insns.get(j - 1).op() != 100 || insns.get(j - 2).op() != 180
                    || insns.get(j - 4).op() != 96 || insns.get(j - 5).op() != 180
                    || insns.get(j - 7).op() != 46) continue;
            if (!sameArrayRead(insns, j - 10, initIdx - 5)) continue;
            String ef = UnreachableHierarchy.resolveField(
                    insns.get(j - 5).owner(), insns.get(j - 5).name(), "I", classes);
            String nf = UnreachableHierarchy.resolveField(
                    insns.get(j - 2).owner(), insns.get(j - 2).name(), "I", classes);
            int[] er = ef != null ? ranges.get(ef) : null, nr = nf != null ? ranges.get(nf) : null;
            if (er != null && er[0] >= 1 && er[1] <= 1000 && nr != null && nr[2] >= 1 && nr[3] <= 100) {
                return ef;
            }
        }
        return null;
    }

    private static void markSymAbsBounds(String mkey, UnreachableClassFile.Mth m, String eField,
            Map<String, UnreachableClassFile.Cls> classes,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        if (insns.size() < 32 || !Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(0)))
                || insns.get(1).op() != 135 || insns.get(2).op() != 42 || insns.get(3).op() != 180
                || !eField.equals(UnreachableHierarchy.resolveField(
                        insns.get(3).owner(), insns.get(3).name(), "I", classes))
                || insns.get(4).op() != 134 || insns.get(5).op() != 141 || insns.get(7).op() != 107
                || (insns.get(8).op() != 151 && insns.get(8).op() != 152)
                || insns.get(9).op() != 156) return;
        Double ratio = UnreachableHierarchy.doubleConstOf(insns.get(6));
        if (ratio == null || !Double.isFinite(ratio) || ratio <= 0.0 || ratio >= 1.0) return;
        for (int i = 10; i + 4 < insns.size(); i++) {
            UnreachableClassFile.Insn abs = insns.get(i + 1);
            if (abs.op() != 184 || !"java/lang/Math".equals(abs.owner())
                    || !"abs".equals(abs.name()) || !"(F)F".equals(abs.desc())) continue;
            if (insns.get(i + 3).op() != 149 || insns.get(i + 4).op() != 155) continue;
            if (UnreachableBounds.anyTarget(insns, targets, i + 1, i + 4)) continue;
            Integer s3 = floatLoadSlot(insns.get(i)), s2 = floatLoadSlot(insns.get(i + 2));
            if (s2 != null && s3 != null && isHalfMinusArg(insns, i, s2, s3, eField, classes)) {
                out.computeIfAbsent(mkey, x -> new LinkedHashMap<>()).put(i + 4,
                        new UnreachableCfg.GuardReason("call-arg-range", "arg0in(0," + eField + ")", true));
            }
        }
    }

    private static boolean isHalfMinusArg(List<UnreachableClassFile.Insn> insns, int limit,
            int halfSlot, int diffSlot, String eField, Map<String, UnreachableClassFile.Cls> classes) {
        boolean foundHalf = false, foundDiff = false;
        for (int i = 10; i + 4 < limit; i++) {
            if (insns.get(i).op() == 42 && insns.get(i + 1).op() == 180
                    && eField.equals(UnreachableHierarchy.resolveField(
                            insns.get(i + 1).owner(), insns.get(i + 1).name(), "I", classes))
                    && insns.get(i + 2).op() == 134 && insns.get(i + 3).op() == 13
                    && insns.get(i + 4).op() == 110) {
                if (Integer.valueOf(halfSlot).equals(floatStoreSlot(insns.get(i + 5)))) foundHalf = true;
                if (i + 8 < limit && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(insns.get(i + 5)))
                        && insns.get(i + 6).op() == 134 && insns.get(i + 7).op() == 102
                        && Integer.valueOf(diffSlot).equals(floatStoreSlot(insns.get(i + 8)))) foundDiff = true;
            }
        }
        return foundHalf && foundDiff;
    }

    private static boolean couldInvokeSelf(UnreachableClassFile.Insn ins, String owner,
            UnreachableClassFile.Mth target, Map<String, UnreachableClassFile.Cls> classes) {
        return (ins.op() == 182 || ins.op() == 183) && target.name().equals(ins.name())
                && target.desc().equals(ins.desc())
                && (UnreachableHierarchy.isSubtype(owner, ins.owner(), classes)
                        || UnreachableHierarchy.isSubtype(ins.owner(), owner, classes));
    }

    private static boolean sameArrayRead(List<UnreachableClassFile.Insn> insns, int a, int b) {
        for (int k = 0; k < 4; k++) {
            UnreachableClassFile.Insn x = insns.get(a + k), y = insns.get(b + k);
            if (x.op() != y.op() || x.intVal() != y.intVal()) return false;
            if (x.name() != null && (!x.name().equals(y.name()) || !x.owner().equals(y.owner()))) {
                return false;
            }
        }
        return true;
    }

    private static boolean onlyInitAndInc(List<UnreachableClassFile.Insn> insns, int slot,
            int initIdx, int step) {
        for (int i = 0; i < insns.size(); i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if (st != null && st == slot && i != initIdx) return false;
            if (ins.op() == 132 && ins.intVal() == slot && ins.aux() != step) return false;
        }
        return true;
    }

    private static boolean writesIntSlot(List<UnreachableClassFile.Insn> insns, int slot) {
        for (UnreachableClassFile.Insn ins : insns) {
            Integer st = UnreachableHierarchy.intStoreSlot(ins);
            if ((st != null && st == slot) || (ins.op() == 132 && ins.intVal() == slot)) return true;
        }
        return false;
    }

    private static Integer floatLoadSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 23) return ins.intVal();
        return (ins.op() >= 34 && ins.op() <= 37) ? ins.op() - 34 : null;
    }

    private static Integer floatStoreSlot(UnreachableClassFile.Insn ins) {
        if (ins.op() == 56) return ins.intVal();
        return (ins.op() >= 67 && ins.op() <= 70) ? ins.op() - 67 : null;
    }
}
