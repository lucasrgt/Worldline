import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts canonical floating-point arithmetic expression trees and IEEE-754 constants from
 * class-file bytecode so official and RetroMCP-recompiled methods can be compared for constant
 * unfolding, literal precision drift, reassociation, and arithmetic operation changes.
 */
final class BytecodeFpArithmetic {
    private static final int MAGIC = 0xCAFEBABE;
    private static final int ACC_FINAL = 0x0010;
    private static final Pattern OP_TOKEN = Pattern.compile(
            "\\b(fadd|fsub|fmul|fdiv|frem|dadd|dsub|dmul|ddiv|drem|fneg|dneg|"
                    + "i2f|i2d|l2f|l2d|f2i|f2l|f2d|d2i|d2l|d2f)\\b");
    private static final Pattern CONST_TOKEN = Pattern.compile("[FD]\\([^)]+\\)");

    private BytecodeFpArithmetic() { }

    static ClassSummary read(byte[] bytes) throws IOException {
        DataInputStream d = new DataInputStream(new ByteArrayInputStream(bytes));
        if (d.readInt() != MAGIC) throw new IllegalArgumentException("invalid class magic");
        d.readUnsignedShort();
        d.readUnsignedShort();
        int cp = d.readUnsignedShort();
        int[] tags = new int[cp], a = new int[cp], b = new int[cp];
        String[] utf8 = new String[cp];
        long[] longs = new long[cp];
        for (int i = 1; i < cp; i++) {
            int tag = d.readUnsignedByte();
            tags[i] = tag;
            switch (tag) {
                case 1 -> utf8[i] = d.readUTF();
                case 3, 4 -> a[i] = d.readInt();
                case 5, 6 -> { longs[i] = d.readLong(); i++; }
                case 7, 8, 16, 19, 20 -> a[i] = d.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> { a[i] = d.readUnsignedShort(); b[i] = d.readUnsignedShort(); }
                case 15 -> { a[i] = d.readUnsignedByte(); b[i] = d.readUnsignedShort(); }
                default -> throw new IllegalArgumentException("unsupported constant-pool tag: " + tag);
            }
        }
        d.readUnsignedShort();
        String name = utf8[a[d.readUnsignedShort()]];
        int sup = d.readUnsignedShort();
        String superName = sup == 0 ? null : utf8[a[sup]];
        int ic = d.readUnsignedShort();
        List<String> interfaces = new ArrayList<>(ic);
        for (int i = 0; i < ic; i++) interfaces.add(utf8[a[d.readUnsignedShort()]]);
        ConstantPool pool = new ConstantPool(name, tags, utf8, a, b, longs);
        Set<String> finalFpFields = new HashSet<>();
        Map<String, BytecodeFpStack.Expr> ownConstFields = new HashMap<>();
        readFields(d, pool, finalFpFields, ownConstFields);
        Map<String, byte[]> rawCodes = readMethodCodes(d, pool);
        BytecodeFpComparisons.skipAttributes(d);
        resolveFinalInitConstants(rawCodes, pool, finalFpFields, ownConstFields);
        Map<String, List<String>> methods = new LinkedHashMap<>(rawCodes.size());
        for (var entry : rawCodes.entrySet()) {
            byte[] payload = entry.getValue();
            methods.put(entry.getKey(), payload == null ? List.of() : extractTrees(payload, pool, ownConstFields));
        }
        List<String> finalFpConstants = new ArrayList<>(ownConstFields.size());
        for (BytecodeFpStack.Expr value : ownConstFields.values()) finalFpConstants.add(value.text());
        Collections.sort(finalFpConstants);
        return new ClassSummary(name, superName, interfaces, methods, finalFpConstants);
    }

    static MethodDiff compareMethod(List<String> official, List<String> recompiled) {
        Map<String, Integer> offBag = bag(official), recBag = bag(recompiled);
        if (offBag.equals(recBag)) return null;
        List<String> onlyOff = new ArrayList<>(), onlyRec = new ArrayList<>();
        Set<String> allKeys = new TreeSet<>(offBag.keySet());
        allKeys.addAll(recBag.keySet());
        for (String key : allKeys) {
            int delta = offBag.getOrDefault(key, 0) - recBag.getOrDefault(key, 0);
            for (int i = 0; i < delta; i++) onlyOff.add(key);
            for (int i = 0; i < -delta; i++) onlyRec.add(key);
        }
        return new MethodDiff(classify(onlyOff, onlyRec), String.join(" ; ", onlyOff), String.join(" ; ", onlyRec));
    }

    static MethodDiff compareFieldConstants(List<String> official, List<String> recompiled) {
        if (official.equals(recompiled)) return null;
        String off = official.isEmpty() ? "<none>" : String.join(" ; ", official);
        String rec = recompiled.isEmpty() ? "<none>" : String.join(" ; ", recompiled);
        return new MethodDiff("literal-precision", off, rec);
    }

    private static String classify(List<String> onlyOff, List<String> onlyRec) {
        Map<String, Integer> offOps = tokens(OP_TOKEN, onlyOff), recOps = tokens(OP_TOKEN, onlyRec);
        Map<String, Integer> offConst = tokens(CONST_TOKEN, onlyOff), recConst = tokens(CONST_TOKEN, onlyRec);
        if (offOps.equals(recOps) && offConst.equals(recConst)) return "fp-reassociation";
        if (stripConsts(onlyOff).equals(stripConsts(onlyRec))) return "literal-precision";
        if (!offOps.equals(recOps) && !offConst.equals(recConst)) return "constant-unfolding";
        return "op-sequence-diff";
    }

    private static Map<String, Integer> tokens(Pattern pattern, List<String> list) {
        Map<String, Integer> counts = new TreeMap<>();
        for (String item : list) {
            Matcher m = pattern.matcher(item);
            while (m.find()) counts.merge(m.group(), 1, Integer::sum);
        }
        return counts;
    }

    private static List<String> stripConsts(List<String> list) {
        List<String> out = new ArrayList<>(list.size());
        for (String item : list) out.add(CONST_TOKEN.matcher(item).replaceAll("C"));
        Collections.sort(out);
        return out;
    }

    private static void readFields(DataInputStream d, ConstantPool pool, Set<String> finalFpFields,
            Map<String, BytecodeFpStack.Expr> ownConstFields) throws IOException {
        int count = d.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            int access = d.readUnsignedShort();
            String fname = pool.utf8[d.readUnsignedShort()];
            String fdesc = pool.utf8[d.readUnsignedShort()];
            boolean isFinalFp = (access & ACC_FINAL) != 0 && ("F".equals(fdesc) || "D".equals(fdesc));
            String key = fname + ":" + fdesc;
            if (isFinalFp) finalFpFields.add(key);
            int attrs = d.readUnsignedShort();
            for (int a = 0; a < attrs; a++) {
                String aname = pool.utf8[d.readUnsignedShort()];
                int len = d.readInt();
                if (isFinalFp && "ConstantValue".equals(aname) && len == 2) {
                    BytecodeFpStack.Expr value = pool.constExpr(d.readUnsignedShort());
                    if (value != null) ownConstFields.put(key, value);
                } else BytecodeFpComparisons.skipFully(d, Integer.toUnsignedLong(len));
            }
        }
    }

    private static Map<String, byte[]> readMethodCodes(DataInputStream d, ConstantPool pool) throws IOException {
        int count = d.readUnsignedShort();
        Map<String, byte[]> codes = new LinkedHashMap<>(count);
        for (int i = 0; i < count; i++) {
            d.readUnsignedShort();
            String mn = pool.utf8[d.readUnsignedShort()], md = pool.utf8[d.readUnsignedShort()];
            int attrs = d.readUnsignedShort();
            byte[] payload = null;
            for (int a = 0; a < attrs; a++) {
                String aname = pool.utf8[d.readUnsignedShort()];
                int len = d.readInt();
                if ("Code".equals(aname)) payload = d.readNBytes(len);
                else BytecodeFpComparisons.skipFully(d, Integer.toUnsignedLong(len));
            }
            codes.put(mn + md, payload);
        }
        return codes;
    }

    private static void resolveFinalInitConstants(Map<String, byte[]> rawCodes, ConstantPool pool,
            Set<String> finalFpFields, Map<String, BytecodeFpStack.Expr> ownConstFields) throws IOException {
        if (finalFpFields.isEmpty()) return;
        List<byte[]> inits = new ArrayList<>();
        for (var entry : rawCodes.entrySet())
            if (entry.getKey().startsWith("<init>(") && entry.getValue() != null) inits.add(entry.getValue());
        if (inits.isEmpty()) return;
        Map<String, BytecodeFpStack.Expr> agreed = null;
        for (byte[] payload : inits) {
            Map<String, BytecodeFpStack.Expr> perInit = scanUnconditionalFieldInits(payload, pool, finalFpFields);
            if (agreed == null) agreed = new HashMap<>(perInit);
            else agreed.entrySet().removeIf(e -> !e.getValue().equals(perInit.get(e.getKey())));
        }
        if (agreed != null) agreed.forEach(ownConstFields::putIfAbsent);
    }

    private static Map<String, BytecodeFpStack.Expr> scanUnconditionalFieldInits(byte[] payload, ConstantPool pool,
            Set<String> finalFpFields) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        in.readUnsignedShort(); in.readUnsignedShort();
        byte[] code = in.readNBytes(in.readInt());
        Map<String, BytecodeFpStack.Expr> found = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        int pc = 0, prevOp = -1, prevPc = -1, prev2Op = -1;
        while (pc < code.length) {
            int op = code[pc] & 0xFF;
            if ((op >= 153 && op <= 171) || op == 198 || op == 199 || op == 200 || op == 201) break;
            if (op == 181) {
                int idx = BytecodeFpStack.u16(code, pc + 1);
                String owner = pool.owner(idx), key = pool.memberKey(idx);
                if (pool.thisClass.equals(owner) && finalFpFields.contains(key)) {
                    BytecodeFpStack.Expr cst = prev2Op == 42
                            ? BytecodeFpStack.constPush(prevOp, code, prevPc, pool) : null;
                    if (cst != null && !ambiguous.contains(key) && !found.containsKey(key)) found.put(key, cst);
                    else { found.remove(key); ambiguous.add(key); }
                }
            }
            prev2Op = prevOp; prevOp = op; prevPc = pc;
            pc += BytecodeFpComparisons.instructionLength(code, pc, op);
        }
        return found;
    }

    private static List<String> extractTrees(byte[] payload, ConstantPool pool,
            Map<String, BytecodeFpStack.Expr> ownConstFields) throws IOException {
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
        in.readUnsignedShort(); in.readUnsignedShort();
        byte[] code = in.readNBytes(in.readInt());
        int exLen = in.readUnsignedShort();
        Set<Integer> joinPcs = new HashSet<>();
        for (int i = 0; i < exLen; i++) {
            in.readUnsignedShort(); in.readUnsignedShort();
            joinPcs.add(in.readUnsignedShort());
            in.readUnsignedShort();
        }
        BytecodeFpStack.collectBranchTargets(code, joinPcs);
        List<String> roots = new ArrayList<>();
        List<BytecodeFpStack.Expr> stack = new ArrayList<>();
        for (int pc = 0; pc < code.length; ) {
            if (joinPcs.contains(pc)) BytecodeFpStack.flush(stack, roots);
            int op = code[pc] & 0xFF;
            int step = BytecodeFpComparisons.instructionLength(code, pc, op);
            BytecodeFpStack.step(op, code, pc, pool, ownConstFields, stack, roots);
            if ((op >= 153 && op <= 177) || op == 191 || op == 198 || op == 199 || op == 200 || op == 201)
                BytecodeFpStack.flush(stack, roots);
            pc += step;
        }
        BytecodeFpStack.flush(stack, roots);
        return roots;
    }

    private static Map<String, Integer> bag(List<String> list) {
        Map<String, Integer> out = new TreeMap<>();
        for (String item : list) out.merge(item, 1, Integer::sum);
        return out;
    }

    record ConstantPool(String thisClass, int[] tags, String[] utf8, int[] a, int[] b, long[] longs) {
        BytecodeFpStack.Expr constExpr(int idx) {
            if (idx <= 0 || idx >= tags.length) return null;
            if (tags[idx] == 4) return BytecodeFpStack.Expr.fconst(a[idx]);
            if (tags[idx] == 6) return BytecodeFpStack.Expr.dconst(longs[idx]);
            return null;
        }
        String owner(int refIdx) { return utf8[a[a[refIdx]]]; }
        String memberKey(int refIdx) { int nt = b[refIdx]; return utf8[a[nt]] + ":" + utf8[b[nt]]; }
        String desc(int refIdx) { return utf8[b[b[refIdx]]]; }
    }

    record MethodDiff(String kind, String officialExpr, String recompiledExpr) { }
    record ClassSummary(String name, String superName, List<String> interfaces, Map<String, List<String>> methods,
            List<String> finalFpConstants) { }
}
