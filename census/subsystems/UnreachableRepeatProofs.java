import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Questions a method asks twice. A second {@code local == CONSTANT} straight after the same comparison failed
 * fails too. And when a scan that only reads left its flag at 0, the same scan run again right after it finds
 * nothing either.
 */
final class UnreachableRepeatProofs {
    private UnreachableRepeatProofs() { }

    static Map<Integer, UnreachableCfg.GuardReason> analyze(UnreachableClassFile.Mth m) {
        Map<Integer, UnreachableCfg.GuardReason> out = new LinkedHashMap<>();
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (insns.isEmpty() || UnreachableBounds.hasWide(insns)) return out;
        for (int i = 0; i + 1 < insns.size(); i++) {
            repeatedComparison(m, i, out);
            repeatedScan(m, i, out);
        }
        return out;
    }

    /** {@code if (x == C) ... else if (x == C)}: the second comparison is only reached when the first failed. */
    private static void repeatedComparison(UnreachableClassFile.Mth m, int at,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        if (at + 2 >= insns.size() || insns.get(at + 2).op() != 166 || !isRefLoad(insns.get(at))
                || insns.get(at + 1).op() != 178 || !isFinalConstant(insns.get(at + 1))) return;
        int second = indexOf(insns, insns.get(at + 2).branchTargets()[0]);
        if (second <= at + 2 || second + 2 >= insns.size()
                || UnreachableConstRetProofs.fallsThrough(insns.get(second - 1).op())
                || jumpsTo(m, insns.get(second).pc()) != 1
                || jumpsTo(m, insns.get(second + 1).pc()) + jumpsTo(m, insns.get(second + 2).pc()) != 0) return;
        for (int k = 0; k < 2; k++) if (!same(insns.get(at + k), insns.get(second + k))) return;
        if (insns.get(second + 2).op() != 166) return;
        String asked = "asked-before:" + insns.get(at + 1).name();
        out.put(second + 2, new UnreachableCfg.GuardReason("int-range", asked, true));
    }

    private static boolean isRefLoad(UnreachableClassFile.Insn ins) {
        return ins.op() == 25 || ins.op() >= 42 && ins.op() <= 45;
    }

    /** A final static of the JDK, read from the JDK itself; the game's own finals are left to other rules. */
    private static boolean isFinalConstant(UnreachableClassFile.Insn ins) {
        if (!ins.owner().startsWith("java/")) return false;
        try {
            return Modifier.isFinal(Class.forName(ins.owner().replace('/', '.'), false,
                    UnreachableRepeatProofs.class.getClassLoader()).getField(ins.name()).getModifiers());
        } catch (ReflectiveOperationException unknown) {
            return false;
        }
    }

    /** {@code scan; if (!flag) { scan }} where the scan reads, counts, and at most sets the flag to 1. */
    private static void repeatedScan(UnreachableClassFile.Mth m, int test,
            Map<Integer, UnreachableCfg.GuardReason> out) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        Integer flag = UnreachableHierarchy.intLoadSlot(insns.get(test));
        if (flag == null || insns.get(test + 1).op() != 154) return;
        int second = test + 2, end = indexOf(insns, insns.get(test + 1).branchTargets()[0]);
        int size = end - second, first = test - size;
        if (size < 4 || first < 0 || !onlyReads(insns, second, end, flag)) return;
        for (int k = 0; k < size; k++) {
            UnreachableClassFile.Insn a = insns.get(first + k), b = insns.get(second + k);
            if (!same(a, b)) return;
            if (a.branchTargets() == null) continue;
            int from = indexOf(insns, a.branchTargets()[0]) - first;
            int to = indexOf(insns, b.branchTargets()[0]) - second;
            if (a.branchTargets().length != 1 || from != to || from < 0 || from > size) return;
        }
        if (enteredFromOutside(m, first, test) || enteredFromOutside(m, second, end)) return;
        for (int k = second + 1; k + 1 < end; k++) {
            UnreachableClassFile.Insn jump = insns.get(k - 1);
            if (insns.get(k).op() == 4 && flag.equals(UnreachableHierarchy.intStoreSlot(insns.get(k + 1)))
                    && jump.op() >= 153 && jump.op() <= 164 && jumpsTo(m, insns.get(k).pc()) == 0
                    && jumpsTo(m, insns.get(k + 1).pc()) == 0
                    && indexOf(insns, jump.branchTargets()[0]) == k + 2) {
                out.put(k - 1, new UnreachableCfg.GuardReason("int-range", "scanned-before:slot" + flag, true));
            }
        }
    }

    /** Only reads of the heap, sums of numbers, and locals that the scan itself sets before it reads them. */
    private static boolean onlyReads(List<UnreachableClassFile.Insn> insns, int from, int end, int flag) {
        Set<Integer> set = new HashSet<>(), read = new HashSet<>();
        for (int i = from; i < end; i++) {
            UnreachableClassFile.Insn ins = insns.get(i);
            int op = ins.op();
            boolean pure = op >= 2 && op <= 8 || op >= 16 && op <= 18 || op >= 42 && op <= 45 || op == 25
                    || op >= 46 && op <= 53 && op != 47 && op != 49 || op >= 96 && op <= 130 && op % 4 == 0
                    || op == 122 || op == 126 || op == 128 || op == 130 || op == 132
                    || op >= 153 && op <= 164 || op == 167
                    || op == 180 || op == 190;
            Integer load = op == 132 ? Integer.valueOf(ins.intVal()) : UnreachableHierarchy.intLoadSlot(ins);
            Integer store = UnreachableHierarchy.intStoreSlot(ins);
            if (!pure && load == null && store == null) return false;
            if (load != null && load == flag || op == 132 && !set.contains(load)) return false;
            if (load != null && !set.contains(load)) read.add(load);
            if (store != null && store == flag && insns.get(i - 1).op() != 4) return false;
            if (store != null && store != flag) {
                if (read.contains(store)) return false;
                if (set.add(store) && skippedBeforeRead(insns, from, i, end, store)) return false;
            }
        }
        return true;
    }

    /** Whether a jump passes over the first store of the slot and a later instruction reads the slot. */
    private static boolean skippedBeforeRead(List<UnreachableClassFile.Insn> insns, int from, int store, int end,
            int slot) {
        for (int i = from; i < store; i++) {
            int[] targets = insns.get(i).branchTargets();
            if (targets == null) continue;
            for (int k = indexOf(insns, targets[0]); k > store && k < end; k++) {
                UnreachableClassFile.Insn ins = insns.get(k);
                Integer load = UnreachableHierarchy.intLoadSlot(ins);
                if (ins.op() == 132) load = ins.intVal();
                if (load != null && load == slot) return true;
            }
        }
        return false;
    }

    private static boolean enteredFromOutside(UnreachableClassFile.Mth m, int from, int end) {
        List<UnreachableClassFile.Insn> insns = m.insns();
        for (int i = 0; i < insns.size(); i++) {
            int[] targets = insns.get(i).branchTargets();
            if (targets == null || i >= from && i < end) continue;
            for (int pc : targets) {
                int to = indexOf(insns, pc);
                if (to >= from && to <= end && !(to == end && i == from - 1)) return true;
            }
        }
        return !m.handlers().isEmpty();
    }

    private static int jumpsTo(UnreachableClassFile.Mth m, int pc) {
        int count = 0;
        for (UnreachableClassFile.Insn ins : m.insns()) {
            if (ins.branchTargets() != null) for (int target : ins.branchTargets()) if (target == pc) count++;
        }
        for (UnreachableClassFile.ExEntry ex : m.handlers()) if (ex.handlerPc() == pc) count++;
        return count;
    }

    private static boolean same(UnreachableClassFile.Insn a, UnreachableClassFile.Insn b) {
        return a.op() == b.op() && a.intVal() == b.intVal() && a.aux() == b.aux() && a.intLdc() == b.intLdc()
                && a.dblVal() == b.dblVal() && Objects.equals(a.classConst(), b.classConst())
                && Objects.equals(a.strConst(), b.strConst()) && Objects.equals(a.owner(), b.owner())
                && Objects.equals(a.name(), b.name()) && Objects.equals(a.desc(), b.desc());
    }

    private static int indexOf(List<UnreachableClassFile.Insn> insns, int pc) {
        for (int i = 0; i < insns.size(); i++) if (insns.get(i).pc() == pc) return i;
        return -1;
    }
}
