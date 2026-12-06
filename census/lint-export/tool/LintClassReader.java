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
 * Pure-Java JVMS class-file decoder reading class hierarchy and declared members from JARs
 * without {@code --add-exports}.
 */
public final class LintClassReader {
    private static final int MAGIC = 0xCAFEBABE;

    private LintClassReader() { }

    public record MemberDecl(int flags, String name, String desc) { }

    public record ClassDecl(
            int flags,
            String name,
            String superName,
            List<String> interfaces,
            List<MemberDecl> fields,
            List<MemberDecl> methods) { }

    public static Map<String, ClassDecl> readJar(Path jarPath) throws IOException {
        Map<String, ClassDecl> out = new TreeMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            for (Enumeration<JarEntry> en = jar.entries(); en.hasMoreElements(); ) {
                JarEntry entry = en.nextElement();
                if (!entry.getName().endsWith(".class")) {
                    continue;
                }
                try (InputStream in = jar.getInputStream(entry)) {
                    ClassDecl info = read(in.readAllBytes());
                    out.put(info.name(), info);
                }
            }
        }
        return out;
    }

    static ClassDecl read(byte[] bytes) throws IOException {
        DataInputStream data = new DataInputStream(new ByteArrayInputStream(bytes));
        if (data.readInt() != MAGIC) {
            throw new IllegalArgumentException("Invalid class magic");
        }
        data.readUnsignedShort();
        data.readUnsignedShort();
        String[] classNames = readConstantPoolClassNames(data);
        int flags = data.readUnsignedShort();
        String name = classNames[data.readUnsignedShort()];
        int superIdx = data.readUnsignedShort();
        String superName = superIdx == 0 ? null : classNames[superIdx];
        int ifaceCount = data.readUnsignedShort();
        List<String> interfaces = new ArrayList<>(ifaceCount);
        for (int i = 0; i < ifaceCount; i++) {
            interfaces.add(classNames[data.readUnsignedShort()]);
        }
        List<MemberDecl> fields = readMembers(data, classNames);
        List<MemberDecl> methods = readMembers(data, classNames);
        return new ClassDecl(flags, name, superName, List.copyOf(interfaces),
                List.copyOf(fields), List.copyOf(methods));
    }

    private static String[] readConstantPoolClassNames(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        int[] tags = new int[count];
        String[] utf8 = new String[count];
        int[] classRef = new int[count];
        for (int i = 1; i < count; i++) {
            int tag = data.readUnsignedByte();
            tags[i] = tag;
            switch (tag) {
                case 1 -> utf8[i] = data.readUTF();
                case 3, 4 -> data.readInt();
                case 5, 6 -> {
                    data.readLong();
                    i++;
                }
                case 7 -> classRef[i] = data.readUnsignedShort();
                case 8, 16, 19, 20 -> data.readUnsignedShort();
                case 9, 10, 11, 12, 17, 18 -> data.readInt();
                case 15 -> {
                    data.readUnsignedByte();
                    data.readUnsignedShort();
                }
                default -> throw new IllegalArgumentException("Unsupported CP tag " + tag);
            }
        }
        String[] out = new String[count];
        for (int i = 1; i < count; i++) {
            if (tags[i] == 1) {
                out[i] = utf8[i];
            } else if (tags[i] == 7) {
                out[i] = utf8[classRef[i]];
            }
        }
        return out;
    }

    private static List<MemberDecl> readMembers(DataInputStream data, String[] pool)
            throws IOException {
        int count = data.readUnsignedShort();
        List<MemberDecl> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int flags = data.readUnsignedShort();
            String name = pool[data.readUnsignedShort()];
            String desc = pool[data.readUnsignedShort()];
            skipAttrs(data);
            out.add(new MemberDecl(flags, name, desc));
        }
        return out;
    }

    private static void skipAttrs(DataInputStream data) throws IOException {
        int count = data.readUnsignedShort();
        for (int i = 0; i < count; i++) {
            data.readUnsignedShort();
            int len = data.readInt();
            int skipped = 0;
            while (skipped < len) {
                int step = data.skipBytes(len - skipped);
                if (step <= 0) {
                    data.readFully(new byte[len - skipped]);
                    break;
                }
                skipped += step;
            }
        }
    }
}
