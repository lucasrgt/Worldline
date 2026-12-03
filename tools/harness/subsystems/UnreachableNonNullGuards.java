import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Extended constructor initialization checks for {@link UnreachableNonNullInit} and
 * {@link UnreachableNonNullStepper}: two-arm diamond unconditional field writes (such as
 * {@code if (x == null) this.f = ""; else this.f = x;}) and throw-guarded constructor writes
 * ({@code this.f = x; if (x == null) throw ...;}) where {@code this} cannot escape before the
 * uncaught throw.
 */
final class UnreachableNonNullGuards {
    private UnreachableNonNullGuards() { }

    static boolean setsInDiamond(List<UnreachableClassFile.Insn> insns, int brIdx, String fk,
            boolean isStatic, String owner, Map<String, UnreachableClassFile.Cls> classes,
            Set<Integer> targets) {
        int[] bt = insns.get(brIdx).branchTargets();
        if (bt == null || bt.length != 1) return false;
        Map<Integer, Integer> pcToIdx = new HashMap<>(insns.size() * 2);
        for (int k = 0; k < insns.size(); k++) pcToIdx.put(insns.get(k).pc(), k);
        Integer elseIdx = pcToIdx.get(bt[0]);
        if (elseIdx == null || elseIdx <= brIdx + 2) return false;
        int gotoIdx = elseIdx - 1;
        UnreachableClassFile.Insn g = insns.get(gotoIdx);
        if (g.op() != 167 || g.branchTargets() == null || g.branchTargets().length != 1) {
            return false;
        }
        Integer joinIdx = pcToIdx.get(g.branchTargets()[0]);
        if (joinIdx == null || joinIdx <= elseIdx) return false;
        return armSetsField(insns, brIdx + 1, gotoIdx, fk, isStatic, owner, classes, targets, false)
                && armSetsField(insns, elseIdx, joinIdx, fk, isStatic, owner, classes, targets, true);
    }

    private static boolean armSetsField(List<UnreachableClassFile.Insn> insns, int from, int to,
            String fk, boolean isStatic, String owner,
            Map<String, UnreachableClassFile.Cls> classes, Set<Integer> targets,
            boolean allowStartTarget) {
        int putOp = isStatic ? 179 : 181, getOp = isStatic ? 178 : 180;
        boolean wrote = false;
        for (int k = from; k < to; k++) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if ((k > from || !allowStartTarget) && targets.contains(ins.pc())) return false;
            int op = ins.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) {
                return false;
            }
            if (op == putOp && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) {
                if (!isStatic && !UnreachableNonNullOps.isSlotPutField(insns, k, 0, targets)) {
                    return false;
                }
                wrote = true;
                continue;
            }
            if (!wrote && op == getOp && fk.equals(UnreachableHierarchy.resolveField(
                    ins.owner(), ins.name(), ins.desc(), classes))) {
                return false;
            }
            if (!wrote && UnreachableNonNullInit.mayObserveOwner(ins, owner, isStatic, classes)) {
                return false;
            }
        }
        return wrote;
    }

    /**
     * Sound check for {@code this.f = param; if (param == null) throw ...;} inside a constructor
     * where {@code this} cannot escape before the throw and no handler catches the throw.
     */
    static boolean isThrowGuardedCtorPut(String mkey, UnreachableClassFile.Mth m,
            List<UnreachableClassFile.Insn> insns, int putIdx, int recSrc, int valSrc,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (recSrc != 0 || valSrc < 1 || !"<init>".equals(m.name())
                || (m.access() & UnreachableClassFile.ACC_STATIC) != 0) {
            return false;
        }
        String owner = mkey.substring(0, mkey.indexOf('#'));
        UnreachableClassFile.Cls cls = classes.get(owner);
        if (cls == null
                || !UnreachableNonNullInit.isSuperChainSafe(cls.superName(), classes, new HashMap<>())) {
            return false;
        }
        Set<Integer> targets = UnreachableHierarchy.allBranchTargets(m);
        if (putIdx + 3 >= insns.size()) return false;
        Integer checkSlot = UnreachableFreshInstanceProofs.aloadSlot(insns.get(putIdx + 1));
        UnreachableClassFile.Insn br = insns.get(putIdx + 2);
        if (checkSlot == null || checkSlot != valSrc || br.op() != 199
                || targets.contains(insns.get(putIdx + 1).pc()) || targets.contains(br.pc())) {
            return false;
        }
        int okPc = br.branchTargets()[0];
        int okIdx = -1;
        for (int k = putIdx + 3; k < insns.size(); k++) {
            if (insns.get(k).pc() == okPc) { okIdx = k; break; }
        }
        if (okIdx <= putIdx + 3 || insns.get(okIdx - 1).op() != 191) return false;
        for (int k = 0; k < putIdx; k++) {
            UnreachableClassFile.Insn prev = insns.get(k);
            if (k > 0 && targets.contains(prev.pc())) return false;
            int op = prev.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) {
                return false;
            }
            if (op == 183 && "<init>".equals(prev.name()) && prev.owner().equals(cls.superName())) {
                continue;
            }
            if (UnreachableNonNullInit.mayObserveOwner(prev, owner, false, classes)) return false;
        }
        for (int k = putIdx + 3; k < okIdx - 1; k++) {
            UnreachableClassFile.Insn ins = insns.get(k);
            if (targets.contains(ins.pc())) return false;
            int op = ins.op();
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200) {
                return false;
            }
            Integer loaded = UnreachableFreshInstanceProofs.aloadSlot(ins);
            if (loaded != null && loaded == 0) return false;
        }
        int startPc = insns.get(putIdx).pc(), endPc = insns.get(okIdx - 1).pc();
        for (UnreachableClassFile.ExEntry ex : m.handlers()) {
            if (ex.startPc() <= endPc && ex.endPc() > startPc) return false;
        }
        return true;
    }
}
