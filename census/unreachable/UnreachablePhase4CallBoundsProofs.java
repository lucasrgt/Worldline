import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Sound Phase-4+++ caller-verified world-bounds proof ({@code caller-world-bounds}): proves
 * {@code y < 0}, {@code y >= 128}, and {@code !chunkExists(x >> 4, z >> 4)} entry guards dead when
 * every live caller in the JAR has already verified {@code 0 <= y < 128 && chunkExists(x>>4, z>>4)}
 * for the exact coordinates passed.
 */
final class UnreachablePhase4CallBoundsProofs {
    private UnreachablePhase4CallBoundsProofs() { }

    static void findAll(Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch,
            Map<String, Map<Integer, UnreachableCfg.GuardReason>> out) {
        for (String mk : reachable) {
            String owner = mk.substring(0, mk.indexOf('#'));
            if (UnreachableAnalyzer.isThirdParty(owner)) continue;
            UnreachableClassFile.Mth m = UnreachableFreshInstanceProofs.methodOf(mk, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(mk);
            if (m == null || cfg == null || (m.access() & 8) != 0
                    || UnreachableHierarchy.isExternalOverride(owner, m.name(), m.desc(), classes)) {
                continue;
            }
            int[] slots = xyzSlots(m.desc());
            if (slots == null) continue;
            int[] guards = findBoundsGuards(m, cfg, slots[0], slots[1], slots[2]);
            if (guards == null) continue;
            String chunkExistsMk = UnreachableHierarchy.resolveMethod(
                    m.insns().get(guards[3]).owner(),
                    m.insns().get(guards[3]).name() + "(II)Z", classes);
            if (chunkExistsMk == null) continue;
            if (allCallersVerifyBounds(
                    mk, chunkExistsMk, classes, reachable, instantiated, cfgs, dispatch)) {
                Map<Integer, UnreachableCfg.GuardReason> gm = out.computeIfAbsent(mk, k -> new LinkedHashMap<>());
                gm.putIfAbsent(guards[0], new UnreachableCfg.GuardReason("caller-world-bounds", "y>=0", true));
                gm.putIfAbsent(guards[1], new UnreachableCfg.GuardReason("caller-world-bounds", "y<128", true));
                gm.putIfAbsent(guards[2],
                        new UnreachableCfg.GuardReason("caller-world-bounds", "chunk-loaded", true));
            }
        }
    }

    private static int[] xyzSlots(String desc) {
        if ("(III)Z".equals(desc)) return new int[] { 1, 2, 3 };
        if (desc.startsWith("(L") && desc.endsWith(";IIII)V")) return new int[] { 2, 3, 4 };
        return null;
    }

    private static int[] findBoundsGuards(UnreachableClassFile.Mth m, UnreachableCfg.CfgResult cfg,
            int xSlot, int ySlot, int zSlot) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        int gYLo = -1, gYHi = -1, gChunk = -1, chunkCall = -1;
        for (int i = 1; i < Math.min(insns.size(), 45); i++) {
            if (!cfg.live().get(i)) continue;
            UnreachableClassFile.Insn ins = insns.get(i);
            if (gYLo < 0 && ins.op() == 156
                    && Integer.valueOf(ySlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 1)))) {
                gYLo = i;
            } else if (gYHi < 0 && i >= 2 && ins.op() == 161
                    && Integer.valueOf(128).equals(UnreachableHierarchy.intConstOf(insns.get(i - 1)))
                    && Integer.valueOf(ySlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 2)))) {
                gYHi = i;
            } else if (gChunk < 0 && i >= 8 && ins.op() == 154
                    && (insns.get(i - 1).op() == 183 || insns.get(i - 1).op() == 182)
                    && "(II)Z".equals(insns.get(i - 1).desc()) && insns.get(i - 8).op() == 42
                    && Integer.valueOf(xSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 7)))
                    && Integer.valueOf(4).equals(UnreachableHierarchy.intConstOf(insns.get(i - 6)))
                    && insns.get(i - 5).op() == 122
                    && Integer.valueOf(zSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(i - 4)))
                    && Integer.valueOf(4).equals(UnreachableHierarchy.intConstOf(insns.get(i - 3)))
                    && insns.get(i - 2).op() == 122) {
                gChunk = i;
                chunkCall = i - 1;
            }
        }
        return (gYLo >= 0 && gYHi > gYLo && gChunk > gYHi)
                ? new int[] { gYLo, gYHi, gChunk, chunkCall } : null;
    }

    private static boolean allCallersVerifyBounds(String targetMk, String chunkExistsMk,
            Map<String, UnreachableClassFile.Cls> classes, Set<String> reachable,
            Set<String> instantiated, Map<String, UnreachableCfg.CfgResult> cfgs,
            Map<String, List<String>> dispatch) {
        String sig = targetMk.substring(targetMk.indexOf('#') + 1);
        int sites = 0;
        for (String ck : reachable) {
            UnreachableClassFile.Mth cm = UnreachableFreshInstanceProofs.methodOf(ck, classes);
            UnreachableCfg.CfgResult cfg = cfgs.get(ck);
            if (cm == null || cfg == null) continue;
            List<UnreachableClassFile.Insn> insns = cm.insns();
            for (int i = 4; i < insns.size(); i++) {
                if (!cfg.live().get(i)) continue;
                UnreachableClassFile.Insn ins = insns.get(i);
                if (ins.op() < 182 || ins.op() > 185 || !sig.equals(ins.name() + ins.desc())) continue;
                if (!UnreachableNonNullProofs.resolveTargets(
                        ins, ins.op(), classes, instantiated, dispatch).contains(targetMk)) continue;
                sites++;
                int[] callArgs = extractCallXyz(insns, i, sig);
                if (callArgs == null) return false;
                if (!guardedByBlockExists(insns, i, callArgs, chunkExistsMk, classes)
                        && !guardedByClampedLoop(insns, i, callArgs, chunkExistsMk, classes)) {
                    return false;
                }
            }
        }
        return sites > 0;
    }

    private static int[] extractCallXyz(List<UnreachableClassFile.Insn> insns, int callIdx, String sig) {
        if (sig.endsWith("(III)Z")) {
            if (callIdx < 4) return null;
            Integer recv = UnreachableFreshInstanceProofs.aloadSlot(insns.get(callIdx - 4));
            Integer x = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 3));
            Integer y = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2));
            Integer z = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 1));
            return (recv != null && x != null && y != null && z != null)
                    ? new int[] { recv, x, y, z } : null;
        }
        if (callIdx < 6) return null;
        Integer z = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 2));
        Integer y = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 3));
        Integer x = UnreachableHierarchy.intLoadSlot(insns.get(callIdx - 4));
        if (x == null || y == null || z == null) return null;
        for (int k = callIdx - 5; k >= Math.max(0, callIdx - 8); k--) {
            Integer recv = UnreachableFreshInstanceProofs.aloadSlot(insns.get(k));
            if (recv != null && k + 1 < callIdx - 4
                    && (insns.get(k + 1).op() != 180 || insns.get(k).op() == 43
                    || (k == callIdx - 7 && insns.get(k + 1).op() == 42))) {
                return new int[] { recv, x, y, z };
            }
        }
        return null;
    }

    private static boolean guardedByBlockExists(List<UnreachableClassFile.Insn> insns, int callIdx,
            int[] args, String chunkExistsMk, Map<String, UnreachableClassFile.Cls> classes) {
        for (int j = callIdx - 1; j >= 4; j--) {
            UnreachableClassFile.Insn ins = insns.get(j);
            if ((ins.op() != 153 && ins.op() != 154) || insns.get(j - 1).op() != 182
                    || !"(III)Z".equals(insns.get(j - 1).desc())) continue;
            if (!Integer.valueOf(args[0]).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 5)))
                    || !Integer.valueOf(args[1]).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 4)))
                    || !Integer.valueOf(args[2]).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 3)))
                    || !Integer.valueOf(args[3]).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 2)))
                    || !isBlockExistsHelper(insns.get(j - 1), chunkExistsMk, classes)) continue;
            boolean earlyRet = ins.op() == 154 && j + 1 < insns.size() && insns.get(j + 1).op() == 177
                    && ins.branchTargets()[0] <= insns.get(callIdx).pc();
            boolean skipCall = ins.op() == 153 && ins.branchTargets()[0] > insns.get(callIdx).pc();
            if ((earlyRet || skipCall)
                    && !reassignedInt(insns, j + 1, callIdx, args[1], args[2], args[3])) return true;
        }
        return false;
    }

    private static boolean isBlockExistsHelper(UnreachableClassFile.Insn call, String chunkExistsMk,
            Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + "(III)Z", classes);
        UnreachableClassFile.Mth hm = rk == null ? null
                : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (hm == null || hm.insns().size() > 25) return false;
        List<UnreachableClassFile.Insn> hi = hm.insns();
        boolean lo = false, hiB = false, chk = false;
        for (int i = 1; i < hi.size(); i++) {
            int op = hi.get(i).op();
            if (op == 155 && Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(hi.get(i - 1)))) {
                lo = true;
            }
            if ((op == 161 || op == 162) && i >= 2
                    && Integer.valueOf(128).equals(UnreachableHierarchy.intConstOf(hi.get(i - 1)))
                    && Integer.valueOf(2).equals(UnreachableHierarchy.intLoadSlot(hi.get(i - 2)))) {
                hiB = true;
            }
            if ((op == 183 || op == 182) && "(II)Z".equals(hi.get(i).desc()) && i >= 7
                    && hi.get(i - 7).op() == 42
                    && Integer.valueOf(1).equals(UnreachableHierarchy.intLoadSlot(hi.get(i - 6)))
                    && Integer.valueOf(4).equals(UnreachableHierarchy.intConstOf(hi.get(i - 5)))
                    && hi.get(i - 4).op() == 122
                    && Integer.valueOf(3).equals(UnreachableHierarchy.intLoadSlot(hi.get(i - 3)))
                    && Integer.valueOf(4).equals(UnreachableHierarchy.intConstOf(hi.get(i - 2)))
                    && hi.get(i - 1).op() == 122
                    && chunkExistsMk.equals(UnreachableHierarchy.resolveMethod(
                            hi.get(i).owner(), hi.get(i).name() + "(II)Z", classes))) {
                chk = true;
            }
        }
        return lo && hiB && chk;
    }

    private static boolean guardedByClampedLoop(List<UnreachableClassFile.Insn> insns, int callIdx,
            int[] args, String chunkExistsMk, Map<String, UnreachableClassFile.Cls> classes) {
        int callPc = insns.get(callIdx).pc();
        String minF = null, maxF = null;
        int loopStart = -1;
        for (int j = callIdx - 1; j >= 6; j--) {
            if (insns.get(j).op() == 163 && insns.get(j).branchTargets()[0] > callPc
                    && insns.get(j - 1).op() == 180 && insns.get(j - 2).op() == 42
                    && Integer.valueOf(args[2]).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 3)))
                    && Integer.valueOf(args[2]).equals(UnreachableHierarchy.intStoreSlot(insns.get(j - 4)))
                    && insns.get(j - 5).op() == 180 && insns.get(j - 6).op() == 42) {
                minF = UnreachableHierarchy.resolveField(
                        insns.get(j - 5).owner(), insns.get(j - 5).name(), "I", classes);
                maxF = UnreachableHierarchy.resolveField(
                        insns.get(j - 1).owner(), insns.get(j - 1).name(), "I", classes);
                loopStart = j - 6;
                break;
            }
        }
        if (minF == null || maxF == null || loopStart < 12) return false;
        boolean clampedLo = false, clampedHi = false;
        int flagSlot = -1;
        for (int j = loopStart - 1; j >= Math.max(2, loopStart - 22); j--) {
            if (insns.get(j).op() == 181 && insns.get(j - 1).op() == 3 && insns.get(j - 2).op() == 42
                    && j >= 5 && insns.get(j - 3).op() == 156 && insns.get(j - 4).op() == 180
                    && minF.equals(UnreachableHierarchy.resolveField(
                            insns.get(j).owner(), insns.get(j).name(), "I", classes))) {
                clampedLo = true;
            }
            if (insns.get(j).op() == 181
                    && Integer.valueOf(127).equals(UnreachableHierarchy.intConstOf(insns.get(j - 1)))
                    && insns.get(j - 2).op() == 42 && j >= 6 && insns.get(j - 3).op() == 161
                    && Integer.valueOf(128).equals(UnreachableHierarchy.intConstOf(insns.get(j - 4)))
                    && insns.get(j - 5).op() == 180
                    && maxF.equals(UnreachableHierarchy.resolveField(
                            insns.get(j).owner(), insns.get(j).name(), "I", classes))) {
                clampedHi = true;
            }
            if (flagSlot < 0 && insns.get(j).op() == 153 && insns.get(j).branchTargets()[0] > callPc) {
                Integer fs = UnreachableHierarchy.intLoadSlot(insns.get(j - 1));
                if (fs != null) flagSlot = fs;
            }
        }
        if (!clampedLo || !clampedHi || flagSlot < 0) return false;
        return flagCheckedByArea(insns, loopStart, args[0], args[1], args[3], flagSlot, chunkExistsMk, classes);
    }

    private static boolean flagCheckedByArea(List<UnreachableClassFile.Insn> insns, int limit,
            int wSlot, int xSlot, int zSlot, int flagSlot, String chunkExistsMk,
            Map<String, UnreachableClassFile.Cls> classes) {
        boolean found = false;
        for (int j = 6; j < limit; j++) {
            if (!Integer.valueOf(flagSlot).equals(UnreachableHierarchy.intStoreSlot(insns.get(j)))) {
                continue;
            }
            if (insns.get(j - 1).op() == 3) continue;
            if (insns.get(j - 1).op() == 182 && "(IIII)Z".equals(insns.get(j - 1).desc())
                    && Integer.valueOf(wSlot).equals(UnreachableFreshInstanceProofs.aloadSlot(insns.get(j - 6)))
                    && Integer.valueOf(xSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 5)))
                    && Integer.valueOf(zSlot).equals(UnreachableHierarchy.intLoadSlot(insns.get(j - 3)))
                    && isAreaChunkCheck(insns.get(j - 1), chunkExistsMk, classes)) {
                found = true;
                continue;
            }
            Integer cached = UnreachableHierarchy.intLoadSlot(insns.get(j - 1));
            if (cached != null && isCachedFromSameChunk(insns, j, cached, flagSlot)) continue;
            return false;
        }
        return found;
    }

    private static boolean isCachedFromSameChunk(List<UnreachableClassFile.Insn> insns, int idx,
            int cacheSlot, int flagSlot) {
        for (int k = idx - 2; k >= Math.max(2, idx - 12); k--) {
            if (insns.get(k).op() == 160 && insns.get(k).branchTargets()[0] > insns.get(idx).pc()) {
                for (int m = idx + 1; m < Math.min(insns.size() - 1, idx + 35); m++) {
                    if (Integer.valueOf(cacheSlot).equals(UnreachableHierarchy.intStoreSlot(insns.get(m)))
                            && Integer.valueOf(flagSlot).equals(
                                    UnreachableHierarchy.intLoadSlot(insns.get(m - 1)))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isAreaChunkCheck(UnreachableClassFile.Insn call, String chunkExistsMk,
            Map<String, UnreachableClassFile.Cls> classes) {
        String rk = UnreachableHierarchy.resolveMethod(call.owner(), call.name() + "(IIII)Z", classes);
        UnreachableClassFile.Mth m = rk == null ? null : UnreachableFreshInstanceProofs.methodOf(rk, classes);
        if (m == null || m.insns().size() > 28) return false;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.op() != 182 || !"(IIIIII)Z".equals(ins.desc())) continue;
            String rk2 = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + "(IIIIII)Z", classes);
            UnreachableClassFile.Mth m2 = rk2 == null ? null : UnreachableFreshInstanceProofs.methodOf(rk2, classes);
            if (m2 == null) return false;
            for (UnreachableClassFile.Insn i2 : m2.insns()) {
                if ((i2.op() == 183 || i2.op() == 182) && "(II)Z".equals(i2.desc())
                        && chunkExistsMk.equals(UnreachableHierarchy.resolveMethod(
                                i2.owner(), i2.name() + "(II)Z", classes))) return true;
            }
        }
        return false;
    }

    private static boolean reassignedInt(List<UnreachableClassFile.Insn> insns, int from, int to,
            int a, int b, int c) {
        for (int k = from; k < to; k++) {
            Integer s = UnreachableHierarchy.intStoreSlot(insns.get(k));
            if (s != null && (s == a || s == b || s == c)) return true;
            if (insns.get(k).op() == 132) {
                int v = insns.get(k).intVal();
                if (v == a || v == b || v == c) return true;
            }
        }
        return false;
    }
}
