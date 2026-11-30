import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-Java JVMS class-file decoder that extracts ordered floating-point comparison sites
 * ({@code fcmpl}/{@code fcmpg}/{@code dcmpl}/{@code dcmpg} paired with
 * {@code iflt}/{@code ifge}/{@code ifgt}/{@code ifle}) from every method's {@code Code} attribute.
 */
final class BytecodeFpComparisons {
    private static final int MAGIC = 0xCAFEBABE;
    private static final int FCMPL = 149;
    private static final int FCMPG = 150;
    private static final int DCMPL = 151;
    private static final int DCMPG = 152;
    private static final int IFLT = 155;
    private static final int IFGE = 156;
    private static final int IFGT = 157;
    private static final int IFLE = 158;
    private static final int TABLESWITCH = 170;
    private static final int LOOKUPSWITCH = 171;
    private static final int WIDE = 196;
    private static final int IINC = 132;
    private static final int[] FIXED_WIDTH = buildFixedWidths();

    private BytecodeFpComparisons() { }

    static ClassSummary read(byte[] bytes) throws IOException {
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes));
        if (data.readInt() != MAGIC) throw new IllegalArgumentException("invalid class magic");
        data.readUnsignedShort();
        data.readUnsignedShort();
        int poolCount = data.readUnsignedShort();
        String[] utf8 = new String[poolCount];
        int[] classes = new int[poolCount];
        for (int index = 1; index < poolCount; index++) {
            int tag = data.readUnsignedByte();
            switch (tag) {
                case 1 -> utf8[index] = data.readUTF();
                case 3, 4 -> data.readInt();
                case 5, 6 -> { data.readLong(); index++; }
                case 7 -> classes[index] = data.readUnsignedShort();
                case 8, 16, 19, 20 -> data.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> {
                    data.readUnsignedShort();
                    data.readUnsignedShort();
                }
                case 15 -> { data.readUnsignedByte(); data.readUnsignedShort(); }
                default -> throw new IllegalArgumentException("unsupported constant-pool tag: " + tag);
            }
        }
        data.readUnsignedShort();
        String name = className(utf8, classes, data.readUnsignedShort());
        int superIndex = data.readUnsignedShort();
        String superName = superIndex == 0 ? null : className(utf8, classes, superIndex);
        int ifaceCount = data.readUnsignedShort();
        List<String> interfaces = new ArrayList<>(ifaceCount);
        for (int i = 0; i < ifaceCount; i++) interfaces.add(className(utf8, classes, data.readUnsignedShort()));
        skipMembers(data);
        Map<String, List<Site>> methods = readMethods(data, utf8);
        skipAttributes(data);
        return new ClassSummary(name, superName, interfaces, methods);
    }

    private static String className(String[] utf8, int[] classes, int index) {
        String value = index > 0 && index < classes.length ? utf8[classes[index]] : null;
        if (value == null || value.isEmpty()) throw new IllegalArgumentException("missing class name");
        return value;
    }

    private static void skipMembers(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            data.readUnsignedShort();
            data.readUnsignedShort();
            data.readUnsignedShort();
            skipAttributes(data);
        }
    }

    private static Map<String, List<Site>> readMethods(DataInputStream data, String[] utf8) throws IOException {
        int count = data.readUnsignedShort();
        Map<String, List<Site>> methods = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            data.readUnsignedShort();
            String name = utf8[data.readUnsignedShort()];
            String desc = utf8[data.readUnsignedShort()];
            if (name == null || desc == null) throw new IllegalArgumentException("invalid method name");
            int attrCount = data.readUnsignedShort();
            List<Site> sites = List.of();
            for (int a = 0; a < attrCount; a++) {
                String attrName = utf8[data.readUnsignedShort()];
                int length = data.readInt();
                if (length < 0) throw new IllegalArgumentException("negative attribute length");
                if ("Code".equals(attrName)) {
                    byte[] payload = data.readNBytes(length);
                    if (payload.length != length) throw new IllegalArgumentException("truncated Code attribute");
                    sites = decodeCode(payload);
                } else {
                    skipFully(data, length);
                }
            }
            methods.put(name + desc, sites);
        }
        return methods;
    }

    private static List<Site> decodeCode(byte[] payload) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        in.readUnsignedShort();
        in.readUnsignedShort();
        int codeLength = in.readInt();
        if (codeLength < 0 || codeLength > payload.length - 8)
            throw new IllegalArgumentException("invalid Code length: " + codeLength);
        byte[] code = in.readNBytes(codeLength);
        List<Site> sites = new ArrayList<>();
        int pc = 0;
        while (pc < code.length) {
            int opcode = code[pc] & 0xFF;
            int step = instructionLength(code, pc, opcode);
            int nextPc = pc + step;
            if (nextPc > code.length) throw new IllegalArgumentException("truncated instruction at pc=" + pc);
            if (opcode >= FCMPL && opcode <= DCMPG && nextPc < code.length) {
                int branch = code[nextPc] & 0xFF;
                if (branch >= IFLT && branch <= IFLE) sites.add(makeSite(opcode, branch));
            }
            pc = nextPc;
        }
        return sites;
    }

    private static Site makeSite(int cmp, int branch) {
        char precision = (cmp == FCMPL || cmp == FCMPG) ? 'F' : 'D';
        boolean ltGe = (branch == IFLT || branch == IFGE);
        boolean isL = (cmp == FCMPL || cmp == DCMPL);
        String cut = ltGe ? "LT_GE" : "LE_GT";
        String nanSide = ltGe ? (isL ? "LT" : "GE") : (isL ? "LE" : "GT");
        return new Site(precision, cmpName(cmp), branchName(branch), cut, nanSide);
    }

    private static int instructionLength(byte[] code, int pc, int opcode) {
        if (opcode == WIDE) {
            if (pc + 1 >= code.length) throw new IllegalArgumentException("truncated wide at pc=" + pc);
            return (code[pc + 1] & 0xFF) == IINC ? 6 : 4;
        }
        if (opcode == TABLESWITCH) {
            int aligned = align4(pc + 1);
            int low = readInt(code, aligned + 4);
            int high = readInt(code, aligned + 8);
            if (high < low) throw new IllegalArgumentException("invalid tableswitch bounds at pc=" + pc);
            long span = (long) high - (long) low + 1L;
            long end = aligned + 12L + 4L * span;
            if (end > code.length) throw new IllegalArgumentException("truncated tableswitch at pc=" + pc);
            return (int) (end - pc);
        }
        if (opcode == LOOKUPSWITCH) {
            int aligned = align4(pc + 1);
            int pairs = readInt(code, aligned + 4);
            if (pairs < 0) throw new IllegalArgumentException("invalid lookupswitch count at pc=" + pc);
            long end = aligned + 8L + 8L * pairs;
            if (end > code.length) throw new IllegalArgumentException("truncated lookupswitch at pc=" + pc);
            return (int) (end - pc);
        }
        int width = opcode < FIXED_WIDTH.length ? FIXED_WIDTH[opcode] : 0;
        if (width <= 0) throw new IllegalArgumentException("unsupported opcode " + opcode + " at pc=" + pc);
        return width;
    }

    private static int align4(int offset) { return (offset + 3) & ~3; }

    private static int readInt(byte[] code, int offset) {
        if (offset + 4 > code.length) throw new IllegalArgumentException("truncated switch operand");
        return ((code[offset] & 0xFF) << 24) | ((code[offset + 1] & 0xFF) << 16)
                | ((code[offset + 2] & 0xFF) << 8) | (code[offset + 3] & 0xFF);
    }

    private static void skipAttributes(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            data.readUnsignedShort();
            long length = Integer.toUnsignedLong(data.readInt());
            skipFully(data, length);
        }
    }

    private static void skipFully(DataInputStream data, long length) throws IOException {
        long remaining = length;
        while (remaining > 0) {
            long skipped = data.skip(remaining);
            if (skipped <= 0) {
                if (data.read() < 0) throw new IllegalArgumentException("truncated class attribute");
                remaining--;
            } else {
                remaining -= skipped;
            }
        }
    }

    private static String cmpName(int opcode) {
        return switch (opcode) {
            case FCMPL -> "fcmpl";
            case FCMPG -> "fcmpg";
            case DCMPL -> "dcmpl";
            case DCMPG -> "dcmpg";
            default -> throw new IllegalArgumentException("unexpected cmp opcode: " + opcode);
        };
    }

    private static String branchName(int opcode) {
        return switch (opcode) {
            case IFLT -> "iflt";
            case IFGE -> "ifge";
            case IFGT -> "ifgt";
            case IFLE -> "ifle";
            default -> throw new IllegalArgumentException("unexpected branch opcode: " + opcode);
        };
    }

    private static int[] buildFixedWidths() {
        int[] widths = new int[202];
        for (int i = 0; i <= 15; i++) widths[i] = 1;
        widths[16] = 2; widths[17] = 3; widths[18] = 2; widths[19] = 3; widths[20] = 3;
        for (int i = 21; i <= 25; i++) widths[i] = 2;
        for (int i = 26; i <= 53; i++) widths[i] = 1;
        for (int i = 54; i <= 58; i++) widths[i] = 2;
        for (int i = 59; i <= 131; i++) widths[i] = 1;
        widths[132] = 3;
        for (int i = 133; i <= 152; i++) widths[i] = 1;
        for (int i = 153; i <= 168; i++) widths[i] = 3;
        widths[169] = 2;
        for (int i = 172; i <= 177; i++) widths[i] = 1;
        for (int i = 178; i <= 184; i++) widths[i] = 3;
        widths[185] = 5; widths[186] = 5; widths[187] = 3; widths[188] = 2; widths[189] = 3;
        widths[190] = 1; widths[191] = 1; widths[192] = 3; widths[193] = 3; widths[194] = 1; widths[195] = 1;
        widths[197] = 4; widths[198] = 3; widths[199] = 3; widths[200] = 5; widths[201] = 5;
        return widths;
    }

    record Site(char precision, String cmp, String branch, String cut, String nanSide) {
        boolean sameSemantics(Site other) {
            return precision == other.precision && cut.equals(other.cut) && nanSide.equals(other.nanSide);
        }

        String transition(Site mapped) { return cmp + "/" + branch + "->" + mapped.cmp + "/" + mapped.branch; }
    }

    record ClassSummary(String name, String superName, List<String> interfaces, Map<String, List<Site>> methods) { }
}
