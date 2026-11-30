import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Pure-Java JVMS class-file decoder for official Beta 1.7.3 JARs. Extracts class hierarchy,
 * fields, methods, constant-pool literals, and bytecode instructions without {@code --add-exports}.
 */
final class SubsystemClassFile {
    static final int ACC_STATIC = 0x0008;
    static final int ACC_ABSTRACT = 0x0400;
    static final int ACC_SYNTHETIC = 0x1000;
    static final int ACC_ENUM = 0x4000;
    static final int OP_ICONST_M1 = 2;
    static final int OP_ICONST_5 = 8;
    static final int OP_BIPUSH = 16;
    static final int OP_SIPUSH = 17;
    static final int OP_LDC = 18;
    static final int OP_LDC_W = 19;
    static final int OP_IFNE = 154;
    static final int OP_IF_ICMPNE = 160;
    static final int OP_GETSTATIC = 178;
    static final int OP_PUTSTATIC = 179;
    static final int OP_GETFIELD = 180;
    static final int OP_PUTFIELD = 181;
    static final int OP_INVOKEVIRTUAL = 182;
    static final int OP_INVOKESPECIAL = 183;
    static final int OP_INVOKESTATIC = 184;
    static final int OP_INVOKEINTERFACE = 185;
    static final int OP_NEW = 187;
    private static final int MAGIC = 0xCAFEBABE;
    private static final int OP_TABLESWITCH = 170;
    private static final int OP_LOOKUPSWITCH = 171;
    private static final int OP_WIDE = 196;
    private static final int OP_IINC = 132;
    private static final int[] WIDTHS = opcodeWidths();

    private SubsystemClassFile() { }

    static Map<String, ClassInfo> readJar(Path jarPath) throws IOException {
        Map<String, ClassInfo> classes = new TreeMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            for (Enumeration<JarEntry> en = jar.entries(); en.hasMoreElements(); ) {
                JarEntry entry = en.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                try (InputStream in = jar.getInputStream(entry)) {
                    ClassInfo info = read(in.readAllBytes());
                    classes.put(info.name(), info);
                }
            }
        }
        return classes;
    }

    static ClassInfo read(byte[] bytes) throws IOException {
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes));
        if (data.readInt() != MAGIC) throw new IllegalArgumentException("invalid class magic");
        data.readUnsignedShort();
        data.readUnsignedShort();
        Pool pool = readPool(data);
        int access = data.readUnsignedShort();
        String name = pool.className(data.readUnsignedShort());
        int superIdx = data.readUnsignedShort();
        String superName = superIdx == 0 ? null : pool.className(superIdx);
        int ifaceCount = data.readUnsignedShort();
        List<String> interfaces = new ArrayList<>(ifaceCount);
        for (int i = 0; i < ifaceCount; i++) interfaces.add(pool.className(data.readUnsignedShort()));
        List<FieldInfo> fields = readFields(data, pool);
        List<MethodInfo> methods = readMethods(data, pool);
        skipAttrs(data);
        return new ClassInfo(access, name, superName, List.copyOf(interfaces),
                List.copyOf(fields), List.copyOf(methods));
    }

    private static Pool readPool(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        int[] tags = new int[count];
        String[] utf8 = new String[count];
        int[] a = new int[count], b = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = data.readUnsignedByte();
            tags[i] = tag;
            switch (tag) {
                case 1 -> utf8[i] = data.readUTF();
                case 3, 4 -> a[i] = data.readInt();
                case 5, 6 -> { data.readLong(); i++; }
                case 7, 8, 16, 19, 20 -> a[i] = data.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> {
                    a[i] = data.readUnsignedShort();
                    b[i] = data.readUnsignedShort();
                }
                case 15 -> { a[i] = data.readUnsignedByte(); b[i] = data.readUnsignedShort(); }
                default -> throw new IllegalArgumentException("unsupported cp tag: " + tag);
            }
        }
        return new Pool(tags, utf8, a, b);
    }

    private static List<FieldInfo> readFields(DataInputStream data, Pool pool) throws IOException {
        int count = data.readUnsignedShort();
        List<FieldInfo> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int access = data.readUnsignedShort();
            String name = pool.utf8(data.readUnsignedShort());
            String desc = pool.utf8(data.readUnsignedShort());
            skipAttrs(data);
            list.add(new FieldInfo(access, name, desc));
        }
        return list;
    }

    private static List<MethodInfo> readMethods(DataInputStream data, Pool pool) throws IOException {
        int count = data.readUnsignedShort();
        List<MethodInfo> list = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int access = data.readUnsignedShort();
            String name = pool.utf8(data.readUnsignedShort());
            String desc = pool.utf8(data.readUnsignedShort());
            int attrCount = data.readUnsignedShort();
            List<Insn> insns = List.of();
            for (int a = 0; a < attrCount; a++) {
                String attrName = pool.utf8(data.readUnsignedShort());
                int length = data.readInt();
                if ("Code".equals(attrName)) {
                    byte[] payload = data.readNBytes(length);
                    if (payload.length != length) throw new IllegalArgumentException("truncated Code");
                    insns = decodeInsns(payload, pool);
                } else {
                    discard(data, Integer.toUnsignedLong(length));
                }
            }
            list.add(new MethodInfo(access, name, desc, insns));
        }
        return list;
    }

    private static List<Insn> decodeInsns(byte[] payload, Pool pool) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        in.readUnsignedShort();
        in.readUnsignedShort();
        int len = in.readInt();
        byte[] code = in.readNBytes(len);
        List<Insn> list = new ArrayList<>();
        int pc = 0;
        while (pc < code.length) {
            int op = code[pc] & 0xFF;
            int step = insnStep(code, pc, op);
            Insn insn = buildInsn(code, pc, op, pool);
            if (insn != null) list.add(insn);
            pc += step;
        }
        return List.copyOf(list);
    }

    private static Insn buildInsn(byte[] code, int pc, int op, Pool pool) {
        if (op >= OP_ICONST_M1 && op <= OP_ICONST_5) return Insn.intConst(pc, op, op - 3);
        if (op == OP_BIPUSH) return Insn.intConst(pc, op, code[pc + 1]);
        if (op == OP_SIPUSH) return Insn.intConst(pc, op, (short) u16(code, pc + 1));
        if (op == OP_LDC || op == OP_LDC_W) {
            int idx = op == OP_LDC ? (code[pc + 1] & 0xFF) : u16(code, pc + 1);
            if (pool.tag(idx) == 8) return Insn.strConst(pc, op, pool.stringVal(idx));
            if (pool.tag(idx) == 3) return Insn.intConst(pc, op, pool.intVal(idx));
            return null;
        }
        if (op >= OP_GETSTATIC && op <= OP_INVOKEINTERFACE) {
            MemberRef ref = pool.memberRef(u16(code, pc + 1));
            return new Insn(pc, op, 0, null, ref.owner(), ref.name(), ref.desc(), List.of());
        }
        if (op == OP_NEW) {
            return new Insn(pc, op, 0, null, pool.className(u16(code, pc + 1)), null, null, List.of());
        }
        if (op == OP_TABLESWITCH || op == OP_LOOKUPSWITCH) {
            return new Insn(pc, op, 0, null, null, null, null, switchKeys(code, pc, op));
        }
        if (op == OP_IFNE || op == OP_IF_ICMPNE) {
            return new Insn(pc, op, 0, null, null, null, null, List.of());
        }
        return null;
    }

    private static List<Integer> switchKeys(byte[] code, int pc, int op) {
        int aligned = (pc + 4) & ~3;
        List<Integer> keys = new ArrayList<>();
        if (op == OP_TABLESWITCH) {
            int low = i32(code, aligned + 4), high = i32(code, aligned + 8);
            for (int k = low; k <= high; k++) keys.add(k);
        } else {
            int pairs = i32(code, aligned + 4);
            for (int i = 0; i < pairs; i++) keys.add(i32(code, aligned + 8 + i * 8));
        }
        return List.copyOf(keys);
    }

    private static int insnStep(byte[] code, int pc, int op) {
        if (op == OP_WIDE) return (code[pc + 1] & 0xFF) == OP_IINC ? 6 : 4;
        if (op == OP_TABLESWITCH) {
            int aligned = (pc + 4) & ~3;
            long span = (long) i32(code, aligned + 8) - i32(code, aligned + 4) + 1L;
            return (int) (aligned + 12L + 4L * span - pc);
        }
        if (op == OP_LOOKUPSWITCH) {
            int aligned = (pc + 4) & ~3;
            return (int) (aligned + 8L + 8L * i32(code, aligned + 4) - pc);
        }
        int width = op < WIDTHS.length ? WIDTHS[op] : 0;
        if (width <= 0) throw new IllegalArgumentException("unsupported opcode " + op);
        return width;
    }

    private static int u16(byte[] b, int o) { return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF); }

    private static int i32(byte[] b, int o) {
        return ((b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16)
                | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static void skipAttrs(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            data.readUnsignedShort();
            discard(data, Integer.toUnsignedLong(data.readInt()));
        }
    }

    private static void discard(DataInputStream data, long bytes) throws IOException {
        long left = bytes;
        while (left > 0) {
            long n = data.skip(left);
            if (n <= 0) {
                if (data.read() < 0) throw new IllegalArgumentException("truncated attribute");
                left--;
            } else left -= n;
        }
    }

    private static int[] opcodeWidths() {
        String encoded = "1111111111111111232332222211111111111111111111111111112222211111"
                + "1111111111111111111111111111111111111111111111111111111111111111"
                + "1111311111111111111111111333333333333333320011111133333335532311"
                + "3311043355";
        int[] out = new int[encoded.length()];
        for (int i = 0; i < encoded.length(); i++) out[i] = encoded.charAt(i) - '0';
        return out;
    }

    private record MemberRef(String owner, String name, String desc) { }

    private record Pool(int[] tags, String[] utf8, int[] a, int[] b) {
        int tag(int index) { return tags[index]; }
        int intVal(int index) { return a[index]; }
        String utf8(int index) { return utf8[index]; }
        String className(int index) { return utf8[a[index]]; }
        String stringVal(int index) { return utf8[a[index]]; }
        MemberRef memberRef(int index) {
            return new MemberRef(className(a[index]), utf8[a[b[index]]], utf8[b[b[index]]]);
        }
    }

    record FieldInfo(int access, String name, String desc) { }

    record MethodInfo(int access, String name, String desc, List<Insn> insns) { }

    record Insn(int pc, int op, int intVal, String strVal, String owner, String name, String desc,
            List<Integer> switchKeys) {
        static Insn intConst(int pc, int op, int val) {
            return new Insn(pc, op, val, null, null, null, null, List.of());
        }
        static Insn strConst(int pc, int op, String val) {
            return new Insn(pc, op, 0, val, null, null, null, List.of());
        }
        boolean isInvoke() { return op >= OP_INVOKEVIRTUAL && op <= OP_INVOKEINTERFACE; }
        boolean isField() { return op >= OP_GETSTATIC && op <= OP_PUTFIELD; }
        boolean isIntConst() { return (op >= OP_ICONST_M1 && op <= OP_ICONST_5)
                || op == OP_BIPUSH || op == OP_SIPUSH || (strVal == null && (op == OP_LDC || op == OP_LDC_W)); }
    }

    record ClassInfo(int access, String name, String superName, List<String> interfaces,
            List<FieldInfo> fields, List<MethodInfo> methods) { }
}
