import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** One method as {@link UnreachablePathProofs} walks it: where ways meet, and what is still read later on. */
final class UnreachablePathCode {
    final UnreachableClassFile.Mth method;
    final List<UnreachableClassFile.Insn> insns;
    final Map<Integer, Integer> index = new HashMap<>();
    final Set<Integer> meetings = new HashSet<>();
    final TreeSet<Long> marks = new TreeSet<>();
    final TreeSet<Float> floatMarks = new TreeSet<>();
    /** The locals read later, by instruction. */
    final boolean[][] live;
    /** The fields read later with no call of unknown code before that, by instruction. */
    final List<Set<String>> reads = new ArrayList<>();
    int slots = 1;

    UnreachablePathCode(UnreachableClassFile.Mth method, Map<String, UnreachableClassFile.Cls> classes) {
        this.method = method;
        this.insns = method.insns();
        for (int i = 0; i < insns.size(); i++) index.put(insns.get(i).pc(), i);
        for (UnreachableClassFile.Insn ins : insns) {
            if (ins.branchTargets() != null) for (int pc : ins.branchTargets()) meetings.add(index.get(pc));
            slots = Math.max(slots, Math.max(loads(ins), stores(ins)) + 2);
        }
        for (UnreachableClassFile.ExEntry ex : method.handlers()) meetings.add(index.get(ex.handlerPc()));
        slots = Math.max(slots, arguments(method));
        UnreachablePathFact.marks(insns, marks, floatMarks);
        live = new boolean[insns.size()][slots];
        for (int i = 0; i < insns.size(); i++) reads.add(Set.of());
        for (boolean more = true; more; ) {
            more = false;
            for (int i = insns.size() - 1; i >= 0; i--) more |= backwards(i, classes);
        }
    }

    static void require(boolean held, String what) {
        if (!held) throw new IllegalStateException(what);
    }

    static int arguments(UnreachableClassFile.Mth method) {
        return UnreachableVirtualGuardStepper.slotSpan(method.desc())
                + ((method.access() & UnreachableClassFile.ACC_STATIC) == 0 ? 1 : 0);
    }

    /** Whether the instruction is one the walk does not know: jsr, ret, wide. */
    static boolean unknown(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        return op == 168 || op == 169 || op == 196 || op == 201 || op == 186;
    }

    private boolean backwards(int at, Map<String, UnreachableClassFile.Cls> classes) {
        UnreachableClassFile.Insn ins = insns.get(at);
        boolean[] out = new boolean[slots];
        Set<String> later = new HashSet<>();
        int op = ins.op();
        if (at + 1 < insns.size() && !(op == 167 || op >= 170 && op <= 177 || op == 191 || op == 200)) {
            meet(at + 1, out, later);
        }
        if (ins.branchTargets() != null) for (int pc : ins.branchTargets()) meet(index.get(pc), out, later);
        int store = stores(ins), load = loads(ins);
        if (store >= 0 && op != 132) out[store] = false;
        if (store >= 0 && wide(op)) out[store + 1] = false;
        if (load >= 0) out[load] = true;
        if (load >= 0 && wide(op)) out[load + 1] = true;
        for (UnreachableClassFile.ExEntry ex : method.handlers()) {
            if (ins.pc() < ex.startPc() || ins.pc() >= ex.endPc()) continue;
            boolean[] caught = live[index.get(ex.handlerPc())];
            for (int i = 0; i < slots; i++) out[i] |= caught[i];
        }
        if (op >= 182 && op <= 185 && !pure(ins)) {
            UnreachableClassFile.Mth inside = called(ins, classes);
            if (inside == null) later.clear();
            else for (UnreachableClassFile.Insn read : inside.insns()) {
                if (read.op() == 178 || read.op() == 180) later.add(field(read, classes));
                if (read.op() >= 46 && read.op() <= 53) later.add("[");
            }
        }
        if (op == 178 || op == 180) later.add(field(ins, classes));
        if (op >= 46 && op <= 53) later.add("[");
        boolean more = !later.equals(reads.get(at)) || !java.util.Arrays.equals(out, live[at]);
        reads.set(at, later);
        live[at] = out;
        return more;
    }

    private void meet(int at, boolean[] out, Set<String> later) {
        for (int i = 0; i < slots; i++) out[i] |= live[at][i];
        later.addAll(reads.get(at));
    }

    static String field(UnreachableClassFile.Insn ins, Map<String, UnreachableClassFile.Cls> classes) {
        String found = UnreachableHierarchy.resolveField(ins.owner(), ins.name(), ins.desc(), classes);
        return found != null ? found : ins.owner() + "#" + ins.name() + ":" + ins.desc();
    }

    /** A call that runs no code of the game and changes none of its fields. */
    static boolean pure(UnreachableClassFile.Insn ins) {
        return ins.owner().equals("java/lang/StringBuilder") && !ins.desc().contains("(Ljava/lang/Object;)")
                || ins.owner().equals("java/lang/String") || ins.owner().equals("java/lang/Math")
                || ins.owner().equals("java/lang/Object") && ins.name().equals("<init>");
    }

    /** The one method of the game that a call can only mean, when it is short and catches nothing. */
    static UnreachableClassFile.Mth called(UnreachableClassFile.Insn ins,
            Map<String, UnreachableClassFile.Cls> classes) {
        if (ins.op() == 185) return null;
        String found = UnreachableHierarchy.resolveMethod(ins.owner(), ins.name() + ins.desc(), classes);
        if (found == null) return null;
        UnreachableClassFile.Cls owner = classes.get(found.substring(0, found.indexOf('#')));
        UnreachableClassFile.Mth method = owner.bySig().get(ins.name() + ins.desc());
        int access = method.access(), fixed = 0x0002 | 0x0010;
        UnreachableClassFile.Cls named = classes.get(ins.owner());
        if (ins.op() == 182 && (access & fixed) == 0 && (named == null || (named.access() & 0x0010) == 0)
                || (access & (UnreachableClassFile.ACC_ABSTRACT | UnreachableClassFile.ACC_NATIVE)) != 0
                || method.insns().isEmpty() || method.insns().size() > 80
                || !method.handlers().isEmpty()) return null;
        for (UnreachableClassFile.Insn inside : method.insns()) if (unknown(inside)) return null;
        return method;
    }

    static boolean wide(int op) {
        return op == 22 || op == 24 || op == 55 || op == 57 || op >= 30 && op <= 33 || op >= 38 && op <= 41
                || op >= 63 && op <= 66 || op >= 71 && op <= 74;
    }

    /** The local an instruction reads, or -1. */
    static int loads(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op >= 21 && op <= 25 || op == 132) return ins.intVal();
        return op >= 26 && op <= 45 ? (op - 26) % 4 : -1;
    }

    /** The local an instruction writes, or -1. */
    static int stores(UnreachableClassFile.Insn ins) {
        int op = ins.op();
        if (op >= 54 && op <= 58 || op == 132) return ins.intVal();
        return op >= 59 && op <= 78 ? (op - 59) % 4 : -1;
    }
}
