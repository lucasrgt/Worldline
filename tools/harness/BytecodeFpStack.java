import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Symbolic JVM operand-stack stepper that builds canonical floating-point expression trees inside
 * a basic block while preserving non-associative evaluation order and IEEE-754 constant bits.
 */
final class BytecodeFpStack {
    private BytecodeFpStack() { }

    static void collectBranchTargets(byte[] code, Set<Integer> targets) {
        for (int pc = 0; pc < code.length; ) {
            int op = code[pc] & 0xFF;
            if ((op >= 153 && op <= 168) || op == 198 || op == 199) targets.add(pc + (short) u16(code, pc + 1));
            else if (op == 200 || op == 201) targets.add(pc + i32(code, pc + 1));
            else if (op == 170) {
                int al = (pc + 4) & ~3, lo = i32(code, al + 4), hi = i32(code, al + 8);
                targets.add(pc + i32(code, al));
                for (int k = 0; k <= hi - lo; k++) targets.add(pc + i32(code, al + 12 + k * 4));
            } else if (op == 171) {
                int al = (pc + 4) & ~3, np = i32(code, al + 4);
                targets.add(pc + i32(code, al));
                for (int k = 0; k < np; k++) targets.add(pc + i32(code, al + 8 + k * 8 + 4));
            }
            pc += BytecodeFpComparisons.instructionLength(code, pc, op);
        }
    }

    static void step(int op, byte[] code, int pc, BytecodeFpArithmetic.ConstantPool pool,
            Map<String, Expr> ownConstFields, List<Expr> s, List<String> roots) {
        Expr cp = constPush(op, code, pc, pool);
        if (cp != null) { s.add(cp); return; }
        if (op == 0 || op == 132 || op == 167 || op == 169 || op == 177 || op == 200) return;
        if ((op >= 1 && op <= 8) || op == 16 || op == 17 || op == 18 || op == 19) {
            s.add(Expr.atom("I", false, 1)); return;
        }
        if (op == 9 || op == 10 || op == 20) { s.add(Expr.atom("L", false, 2)); return; }
        if (op == 21 || (op >= 26 && op <= 29)) { s.add(Expr.atom("Iv", false, 1)); return; }
        if (op == 22 || (op >= 30 && op <= 33)) { s.add(Expr.atom("Lv", false, 2)); return; }
        if (op == 23 || (op >= 34 && op <= 37)) { s.add(Expr.atom("Fv", true, 1)); return; }
        if (op == 24 || (op >= 38 && op <= 41)) { s.add(Expr.atom("Dv", true, 2)); return; }
        if (op == 25 || (op >= 42 && op <= 45) || op == 187) { s.add(Expr.atom("A", false, 1)); return; }
        if (op >= 46 && op <= 53) {
            popN(s, 2, roots);
            s.add(op == 48 ? Expr.atom("Fa", true, 1) : op == 49 ? Expr.atom("Da", true, 2)
                    : op == 47 ? Expr.atom("La", false, 2) : Expr.atom("Ia", false, 1));
            return;
        }
        if ((op >= 54 && op <= 78) || op == 87 || (op >= 172 && op <= 176) || op == 179 || op == 191
                || op == 194 || op == 195) { emit(pop(s), roots); return; }
        if (op >= 79 && op <= 86) { popN(s, 3, roots); return; }
        if (op >= 88 && op <= 95) { stepStack(op, s, roots); return; }
        if (op == 98 || op == 102 || op == 106 || op == 110 || op == 114
                || op == 99 || op == 103 || op == 107 || op == 111 || op == 115) {
            stepFpBinary(op, s); return;
        }
        if ((op >= 96 && op <= 115) || (op >= 120 && op <= 131)) {
            popN(s, 2, roots);
            s.add((op & 1) == 1 ? Expr.atom("L", false, 2) : Expr.atom("I", false, 1));
            return;
        }
        if (op == 118 || op == 119) {
            s.add(Expr.unary(op == 118 ? "fneg" : "dneg", pop(s), true, op == 118 ? 1 : 2)); return;
        }
        if (op == 116 || op == 117) {
            popN(s, 1, roots); s.add(Expr.atom(op == 116 ? "I" : "L", false, op == 116 ? 1 : 2)); return;
        }
        if (op >= 133 && op <= 147) { stepConvert(op, s, roots); return; }
        if (op >= 148 && op <= 152) { popN(s, 2, roots); s.add(Expr.atom("I", false, 1)); return; }
        if ((op >= 153 && op <= 158) || op == 170 || op == 171 || op == 198 || op == 199) {
            popN(s, 1, roots); return;
        }
        if ((op >= 159 && op <= 166) || op == 181) { popN(s, 2, roots); return; }
        if (op == 168 || op == 201) { s.add(Expr.atom("R", false, 1)); return; }
        stepMemberOrMisc(op, code, pc, pool, ownConstFields, s, roots);
    }

    private static void stepMemberOrMisc(int op, byte[] code, int pc, BytecodeFpArithmetic.ConstantPool pool,
            Map<String, Expr> ownConstFields, List<Expr> s, List<String> roots) {
        if (op == 178 || op == 180) {
            if (op == 180) emit(pop(s), roots);
            int idx = u16(code, pc + 1);
            Expr own = pool.thisClass().equals(pool.owner(idx)) ? ownConstFields.get(pool.memberKey(idx)) : null;
            s.add(own != null ? own : typedAtom(pool.desc(idx).charAt(0), 'f'));
            return;
        }
        if (op >= 182 && op <= 185) {
            String desc = pool.desc(u16(code, pc + 1));
            popN(s, countArgs(desc) + (op == 184 ? 0 : 1), roots);
            char ret = desc.charAt(desc.indexOf(')') + 1);
            if (ret != 'V') s.add(typedAtom(ret, 'c'));
            return;
        }
        if (op == 188 || op == 189 || op == 190 || op == 192 || op == 193) {
            popN(s, 1, roots); s.add(Expr.atom("A", false, 1)); return;
        }
        if (op == 196) {
            int sub = code[pc + 1] & 0xFF;
            if (sub == 21 || sub == 25) s.add(Expr.atom("Iv", false, 1));
            else if (sub == 22) s.add(Expr.atom("Lv", false, 2));
            else if (sub == 23) s.add(Expr.atom("Fv", true, 1));
            else if (sub == 24) s.add(Expr.atom("Dv", true, 2));
            else if (sub >= 54 && sub <= 58) emit(pop(s), roots);
            return;
        }
        if (op == 197) { popN(s, code[pc + 3] & 0xFF, roots); s.add(Expr.atom("A", false, 1)); }
    }

    private static void stepFpBinary(int op, List<Expr> s) {
        Expr r = pop(s), l = pop(s);
        String name = switch (op) {
            case 98 -> "fadd"; case 102 -> "fsub"; case 106 -> "fmul"; case 110 -> "fdiv"; case 114 -> "frem";
            case 99 -> "dadd"; case 103 -> "dsub"; case 107 -> "dmul"; case 111 -> "ddiv"; default -> "drem";
        };
        boolean commutative = op == 98 || op == 99 || op == 106 || op == 107;
        s.add(Expr.binary(name, l, r, (op & 1) == 1 ? 2 : 1, commutative));
    }

    private static void stepConvert(int op, List<Expr> s, List<String> roots) {
        switch (op) {
            case 133 -> { popN(s, 1, roots); s.add(Expr.atom("L", false, 2)); }
            case 134 -> s.add(Expr.unary("i2f", pop(s), true, 1));
            case 135 -> s.add(Expr.unary("i2d", pop(s), true, 2));
            case 136, 145, 146, 147 -> { popN(s, 1, roots); s.add(Expr.atom("I", false, 1)); }
            case 137 -> s.add(Expr.unary("l2f", pop(s), true, 1));
            case 138 -> s.add(Expr.unary("l2d", pop(s), true, 2));
            case 139 -> { emit(Expr.unary("f2i", pop(s), false, 1), roots); s.add(Expr.atom("I", false, 1)); }
            case 140 -> { emit(Expr.unary("f2l", pop(s), false, 2), roots); s.add(Expr.atom("L", false, 2)); }
            case 141 -> s.add(Expr.unary("f2d", pop(s), true, 2));
            case 142 -> { emit(Expr.unary("d2i", pop(s), false, 1), roots); s.add(Expr.atom("I", false, 1)); }
            case 143 -> { emit(Expr.unary("d2l", pop(s), false, 2), roots); s.add(Expr.atom("L", false, 2)); }
            case 144 -> s.add(Expr.unary("d2f", pop(s), true, 1));
            default -> { }
        }
    }

    private static void stepStack(int op, List<Expr> s, List<String> roots) {
        if (op == 88) { Expr v = pop(s); emit(v, roots); if (v.width == 1) emit(pop(s), roots); return; }
        if (op == 89) { Expr v = detach(pop(s), roots); s.add(v); s.add(v); return; }
        if (op == 90) { Expr v1 = detach(pop(s), roots), v2 = pop(s); s.add(v1); s.add(v2); s.add(v1); return; }
        if (op == 91) {
            Expr v1 = detach(pop(s), roots), v2 = pop(s);
            if (v2.width == 2) { s.add(v1); s.add(v2); s.add(v1); }
            else { Expr v3 = pop(s); s.add(v1); s.add(v3); s.add(v2); s.add(v1); }
            return;
        }
        if (op == 92) {
            Expr v1 = detach(pop(s), roots);
            if (v1.width == 2) { s.add(v1); s.add(v1); }
            else { Expr v2 = detach(pop(s), roots); s.add(v2); s.add(v1); s.add(v2); s.add(v1); }
            return;
        }
        if (op == 95) { Expr v1 = pop(s), v2 = pop(s); s.add(v1); s.add(v2); return; }
        flush(s, roots);
    }

    static Expr constPush(int op, byte[] code, int pc, BytecodeFpArithmetic.ConstantPool pool) {
        return switch (op) {
            case 11 -> Expr.fconst(0x00000000);
            case 12 -> Expr.fconst(0x3f800000);
            case 13 -> Expr.fconst(0x40000000);
            case 14 -> Expr.dconst(0x0000000000000000L);
            case 15 -> Expr.dconst(0x3ff0000000000000L);
            case 18 -> pool.constExpr(code[pc + 1] & 0xFF);
            case 19, 20 -> pool.constExpr(u16(code, pc + 1));
            default -> null;
        };
    }

    static void flush(List<Expr> s, List<String> roots) { for (Expr e : s) emit(e, roots); s.clear(); }
    static int u16(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }
    static int i32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static Expr detach(Expr v, List<String> roots) {
        if (!v.hasFp) return v;
        emit(v, roots);
        return Expr.atom(v.width == 2 ? "Dp" : "Fp", v.fp, v.width);
    }

    private static Expr typedAtom(char ch, char suffix) {
        return switch (ch) {
            case 'F' -> Expr.atom("F" + suffix, true, 1);
            case 'D' -> Expr.atom("D" + suffix, true, 2);
            case 'J' -> Expr.atom("L" + suffix, false, 2);
            default -> Expr.atom("I" + suffix, false, 1);
        };
    }

    private static int countArgs(String desc) {
        int n = 0;
        for (int i = 1; desc.charAt(i) != ')'; i++) {
            char c = desc.charAt(i);
            if (c == 'L') i = desc.indexOf(';', i);
            else if (c == '[') continue;
            n++;
        }
        return n;
    }

    private static void emit(Expr e, List<String> roots) { if (e != null && e.hasFp) roots.add(e.text); }
    private static Expr pop(List<Expr> s) { return s.isEmpty() ? Expr.atom("?", false, 1) : s.remove(s.size() - 1); }
    private static void popN(List<Expr> s, int n, List<String> roots) {
        for (int i = 0; i < n; i++) emit(pop(s), roots);
    }

    record Expr(String text, boolean fp, boolean hasFp, int width) {
        static Expr atom(String tag, boolean fp, int width) { return new Expr(tag, fp, false, width); }
        static Expr fconst(int bits) {
            return new Expr("F(" + Float.intBitsToFloat(bits) + ":0x" + String.format("%08x", bits) + ")",
                    true, true, 1);
        }
        static Expr dconst(long bits) {
            return new Expr("D(" + Double.longBitsToDouble(bits) + ":0x" + String.format("%016x", bits) + ")",
                    true, true, 2);
        }
        static Expr unary(String op, Expr a, boolean fp, int width) {
            return new Expr(op + "(" + a.text + ")", fp, true, width);
        }
        static Expr binary(String op, Expr l, Expr r, int width, boolean commutative) {
            String left = l.text, right = r.text;
            if (commutative && left.compareTo(right) > 0) { String tmp = left; left = right; right = tmp; }
            return new Expr(op + "(" + left + "," + right + ")", true, true, width);
        }
    }
}
