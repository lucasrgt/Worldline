import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Pure-Java JVMS class-file decoder for mechanical reachability and dead-branch proofs across
 * official Minecraft JARs. Preserves full instruction streams, branch targets, exception tables,
 * and constant-pool class/int/member references without {@code --add-exports}.
 */
final class UnreachableClassFile {
    static final int ACC_STATIC = 0x0008;
    static final int ACC_NATIVE = 0x0100;
    static final int ACC_INTERFACE = 0x0200;
    static final int ACC_ABSTRACT = 0x0400;
    static final int ACC_SYNTHETIC = 0x1000;
    static final int ACC_ENUM = 0x4000;
    private static final int MAGIC = 0xCAFEBABE;
    private static final int[] FIXED_WIDTHS = buildWidths();

    private UnreachableClassFile() { }

    static Map<String, Cls> readJar(Path jarPath) throws IOException {
        Map<String, Cls> result = new TreeMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            for (Enumeration<JarEntry> en = jar.entries(); en.hasMoreElements(); ) {
                JarEntry entry = en.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                try (InputStream in = jar.getInputStream(entry)) {
                    Cls cls = read(in.readAllBytes());
                    result.put(cls.name(), cls);
                }
            }
        }
        return result;
    }

    static Cls read(byte[] bytes) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
        if (in.readInt() != MAGIC) throw new IllegalArgumentException("invalid class magic");
        in.readUnsignedShort();
        in.readUnsignedShort();
        ConstPool pool = readPool(in);
        int access = in.readUnsignedShort();
        String name = pool.className(in.readUnsignedShort());
        int superIdx = in.readUnsignedShort();
        String superName = superIdx == 0 ? null : pool.className(superIdx);
        int ifaceCount = in.readUnsignedShort();
        List<String> interfaces = new ArrayList<>(ifaceCount);
        for (int i = 0; i < ifaceCount; i++) interfaces.add(pool.className(in.readUnsignedShort()));
        List<Fld> fields = readFields(in, pool);
        List<Mth> methods = readMethods(in, pool);
        skipAttrs(in);
        Map<String, Mth> bySig = new LinkedHashMap<>(methods.size());
        for (Mth m : methods) bySig.put(m.sig(), m);
        return new Cls(access, name, superName, List.copyOf(interfaces),
                List.copyOf(fields), List.copyOf(methods), bySig);
    }

    static int countJaCoCoMethods(Cls cls) {
        boolean isEnum = (cls.access() & ACC_ENUM) != 0;
        int count = 0;
        for (Mth m : cls.methods()) {
            if ((m.access() & (ACC_ABSTRACT | ACC_NATIVE | ACC_SYNTHETIC)) != 0) continue;
            if (isEnum && ("values".equals(m.name()) || "valueOf".equals(m.name()))) continue;
            count++;
        }
        return count;
    }

    static int countClassBranches(Cls cls) {
        int total = 0;
        for (Mth m : cls.methods()) total += countMethodBranches(m);
        return total;
    }

    static int countMethodBranches(Mth m) {
        int total = 0;
        for (Insn ins : m.insns()) total += branchOutcomes(ins);
        return total;
    }

    static int branchOutcomes(Insn ins) {
        int op = ins.op();
        if ((op >= 153 && op <= 166) || op == 198 || op == 199) return 2;
        if (op == 170 || op == 171) return ins.switchCases();
        return 0;
    }

    private static ConstPool readPool(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        int[] tags = new int[count];
        String[] utf8 = new String[count];
        int[] first = new int[count];
        int[] second = new int[count];
        double[] doubles = new double[count];
        for (int i = 1; i < count; i++) {
            int tag = in.readUnsignedByte();
            tags[i] = tag;
            switch (tag) {
                case 1 -> utf8[i] = in.readUTF();
                case 3, 4 -> first[i] = in.readInt();
                case 5 -> { long v = in.readLong(); first[i] = (int) v; second[i] = (int) (v >>> 32); i++; }
                case 6 -> { doubles[i] = Double.longBitsToDouble(in.readLong()); i++; }
                case 7, 8, 16, 19, 20 -> first[i] = in.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> {
                    first[i] = in.readUnsignedShort();
                    second[i] = in.readUnsignedShort();
                }
                case 15 -> { first[i] = in.readUnsignedByte(); second[i] = in.readUnsignedShort(); }
                default -> throw new IllegalArgumentException("unsupported constant-pool tag: " + tag);
            }
        }
        return new ConstPool(tags, utf8, first, second, doubles);
    }

    private static List<Fld> readFields(DataInputStream in, ConstPool pool) throws IOException {
        int count = in.readUnsignedShort();
        List<Fld> fields = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int access = in.readUnsignedShort();
            String name = pool.utf8(in.readUnsignedShort());
            String desc = pool.utf8(in.readUnsignedShort());
            skipAttrs(in);
            fields.add(new Fld(access, name, desc));
        }
        return fields;
    }

    private static List<Mth> readMethods(DataInputStream in, ConstPool pool) throws IOException {
        int count = in.readUnsignedShort();
        List<Mth> methods = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int access = in.readUnsignedShort();
            String name = pool.utf8(in.readUnsignedShort());
            String desc = pool.utf8(in.readUnsignedShort());
            int attrCount = in.readUnsignedShort();
            List<Insn> insns = List.of();
            List<ExEntry> handlers = List.of();
            for (int a = 0; a < attrCount; a++) {
                String attrName = pool.utf8(in.readUnsignedShort());
                int length = in.readInt();
                if ("Code".equals(attrName)) {
                    byte[] payload = in.readNBytes(length);
                    if (payload.length != length) throw new IllegalArgumentException("truncated Code");
                    Decoded decoded = decodeCode(payload, pool);
                    insns = decoded.insns();
                    handlers = decoded.handlers();
                } else {
                    skipFully(in, Integer.toUnsignedLong(length));
                }
            }
            methods.add(new Mth(access, name, desc, insns, handlers));
        }
        return methods;
    }

    private static Decoded decodeCode(byte[] payload, ConstPool pool) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        in.readUnsignedShort();
        in.readUnsignedShort();
        int codeLen = in.readInt();
        byte[] code = in.readNBytes(codeLen);
        int exCount = in.readUnsignedShort();
        List<ExEntry> handlers = new ArrayList<>(exCount);
        for (int i = 0; i < exCount; i++) {
            int start = in.readUnsignedShort();
            int end = in.readUnsignedShort();
            int handler = in.readUnsignedShort();
            int catchIdx = in.readUnsignedShort();
            handlers.add(new ExEntry(start, end, handler, catchIdx == 0 ? null : pool.className(catchIdx)));
        }
        List<Insn> insns = new ArrayList<>();
        int pc = 0;
        while (pc < code.length) {
            int op = code[pc] & 0xFF;
            int step = stepWidth(code, pc, op);
            insns.add(decodeInsn(code, pc, op, pool));
            pc += step;
        }
        return new Decoded(List.copyOf(insns), List.copyOf(handlers));
    }

    private static Insn decodeInsn(byte[] code, int pc, int op, ConstPool pool) {
        int val = 0, aux = 0;
        boolean intLdc = false, dblLdc = false;
        double dblVal = 0.0;
        String classConst = null, strConst = null, owner = null, name = null, desc = null;
        int swCases = 0;
        int[] targets = null;
        if (op == 16) val = code[pc + 1];
        else if (op == 17) val = (short) u16(code, pc + 1);
        else if ((op >= 21 && op <= 25) || (op >= 54 && op <= 58) || op == 188) val = code[pc + 1] & 0xFF;
        else if (op == 132) { val = code[pc + 1] & 0xFF; aux = code[pc + 2]; }
        else if (op == 20) {
            int idx = u16(code, pc + 1); aux = pool.tag(idx);
            if (aux == 6) { dblVal = pool.dblVal(idx); dblLdc = true; }
            else if (aux == 5) { val = pool.intVal(idx); dblVal = pool.longVal(idx); }
        } else if (op == 18 || op == 19) {
            int idx = op == 18 ? (code[pc + 1] & 0xFF) : u16(code, pc + 1);
            aux = pool.tag(idx);
            if (aux == 7) classConst = pool.className(idx);
            else if (aux == 8) strConst = pool.className(idx);
            else if (aux == 3) { val = pool.intVal(idx); intLdc = true; }
            else if (aux == 4) dblVal = Float.intBitsToFloat(pool.intVal(idx));
        } else if ((op >= 153 && op <= 168) || op == 198 || op == 199) {
            targets = new int[] { pc + (short) u16(code, pc + 1) };
        } else if (op == 200 || op == 201) {
            targets = new int[] { pc + i32(code, pc + 1) };
        } else if (op >= 178 && op <= 185) {
            int idx = u16(code, pc + 1);
            owner = pool.memberOwner(idx);
            name = pool.memberName(idx);
            desc = pool.memberDesc(idx);
        } else if (op == 187 || op == 189 || op == 192 || op == 193) {
            owner = pool.className(u16(code, pc + 1));
        } else if (op == 197) {
            owner = pool.className(u16(code, pc + 1)); val = code[pc + 3] & 0xFF;
        } else if (op == 170) {
            int al = (pc + 4) & ~3;
            val = i32(code, al + 4); aux = i32(code, al + 8);
            int span = aux - val + 1;
            swCases = span + 1;
            targets = new int[swCases];
            targets[0] = pc + i32(code, al);
            for (int k = 0; k < span; k++) targets[k + 1] = pc + i32(code, al + 12 + k * 4);
        } else if (op == 171) {
            int al = (pc + 4) & ~3;
            int pairs = i32(code, al + 4);
            swCases = pairs + 1;
            targets = new int[swCases];
            targets[0] = pc + i32(code, al);
            for (int k = 0; k < pairs; k++) targets[k + 1] = pc + i32(code, al + 8 + k * 8 + 4);
        }
        return new Insn(pc, op, val, aux, intLdc, dblVal, dblLdc, classConst, strConst,
                owner, name, desc, swCases, targets);
    }

    private static int stepWidth(byte[] code, int pc, int op) {
        if (op == 196) return (code[pc + 1] & 0xFF) == 132 ? 6 : 4;
        if (op == 170) {
            int al = (pc + 4) & ~3;
            long span = (long) i32(code, al + 8) - i32(code, al + 4) + 1L;
            return (int) (al + 12L + 4L * span - pc);
        }
        if (op == 171) {
            int al = (pc + 4) & ~3;
            return (int) (al + 8L + 8L * i32(code, al + 4) - pc);
        }
        int w = op < FIXED_WIDTHS.length ? FIXED_WIDTHS[op] : 0;
        if (w <= 0) throw new IllegalArgumentException("unsupported opcode: " + op);
        return w;
    }

    private static int u16(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }

    private static int i32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16)
                | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static void skipAttrs(DataInputStream in) throws IOException {
        int count = in.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            in.readUnsignedShort();
            skipFully(in, Integer.toUnsignedLong(in.readInt()));
        }
    }

    private static void skipFully(DataInputStream in, long bytes) throws IOException {
        long rem = bytes;
        while (rem > 0) {
            long skipped = in.skip(rem);
            if (skipped <= 0) {
                if (in.read() < 0) throw new EOFException("truncated class file");
                rem--;
            } else {
                rem -= skipped;
            }
        }
    }

    private static int[] buildWidths() {
        String table = "1111111111111111232332222211111111111111111111111111112222211111"
                + "1111111111111111111111111111111111111111111111111111111111111111"
                + "1111311111111111111111111333333333333333320011111133333335532311"
                + "3311043355";
        int[] out = new int[table.length()];
        for (int i = 0; i < table.length(); i++) out[i] = table.charAt(i) - '0';
        return out;
    }

    private record Decoded(List<Insn> insns, List<ExEntry> handlers) { }

    private record ConstPool(int[] tags, String[] utf8, int[] first, int[] second, double[] doubles) {
        int tag(int index) { return tags[index]; }
        int intVal(int i) { return first[i]; }
        long longVal(int i) { return (((long) second[i]) << 32) | (first[i] & 0xFFFFFFFFL); }
        double dblVal(int i) { return doubles[i]; }
        String utf8(int i) { return utf8[i]; }
        String className(int i) { return utf8[first[i]]; }
        String memberOwner(int i) { return className(first[i]); }
        String memberName(int i) { return utf8[first[second[i]]]; }
        String memberDesc(int i) { return utf8[second[second[i]]]; }
    }

    record ExEntry(int startPc, int endPc, int handlerPc, String catchType) { }
    record Fld(int access, String name, String desc) { }

    record Mth(int access, String name, String desc, List<Insn> insns, List<ExEntry> handlers) {
        String sig() { return name + desc; }
    }

    record Insn(int pc, int op, int intVal, int aux, boolean intLdc, double dblVal, boolean dblLdc,
            String classConst, String strConst, String owner, String name, String desc,
            int switchCases, int[] branchTargets) { }

    record Cls(int access, String name, String superName, List<String> interfaces,
            List<Fld> fields, List<Mth> methods, Map<String, Mth> bySig) { }
}
