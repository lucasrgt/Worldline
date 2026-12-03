import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

/**
 * Remaps the official b1.7.3 server JAR to Calamus intermediary gen2 for compile-time probe builds,
 * widening package-private declarations to public to match {@code -Dfabric.fixPackageAccess=true}.
 */
public final class RemapServerJar extends Remapper {
    private static final int ACCESS_MASK = Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED | Opcodes.ACC_PRIVATE;
    private final Map<String, String> classes = new HashMap<>();
    private final Map<String, String> members = new HashMap<>();
    private final Map<String, List<String>> parents = new HashMap<>();

    public static void main(String[] args) throws IOException {
        if (args.length != 3 && args.length != 4) {
            throw new IllegalArgumentException(
                    "usage: RemapServerJar MAPPINGS_JAR INPUT_JAR OUTPUT_JAR [NAMESPACE]");
        }
        String namespace = args.length == 4 ? args[3] : "serverOfficial";
        RemapServerJar remapper = new RemapServerJar();
        remapper.loadMappings(Path.of(args[0]), namespace);
        remapper.remapJar(Path.of(args[1]), Path.of(args[2]));
    }

    private void loadMappings(Path mappingsJar, String targetNamespace) throws IOException {
        try (ZipFile zip = new ZipFile(mappingsJar.toFile())) {
            ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
            if (entry == null) {
                throw new IllegalStateException("missing mappings/mappings.tiny in " + mappingsJar);
            }
            List<String> lines = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8))) {
                reader.lines().forEach(lines::add);
            }
            String[] header = lines.get(0).split("\t", -1);
            List<String> namespaces = List.of(header).subList(3, header.length);
            int targetIndex = namespaces.indexOf(targetNamespace);
            if (targetIndex < 0) {
                targetIndex = namespaces.indexOf("official");
            }
            int classCol = 1 + targetIndex;
            int memberCol = 3 + targetIndex;
            Map<String, String> back = new HashMap<>();
            for (String line : lines) {
                if (line.startsWith("c\t")) {
                    String[] part = line.split("\t", -1);
                    if (part.length > classCol && !part[classCol].isEmpty()) {
                        classes.put(part[classCol], part[1]);
                        back.put(part[1], part[classCol]);
                    }
                }
            }
            Remapper toOfficial = new Remapper() {
                @Override
                public String map(String name) {
                    return back.getOrDefault(name, name);
                }
            };
            String owner = null;
            for (String line : lines) {
                String[] part = line.split("\t", -1);
                if (line.startsWith("c\t")) {
                    owner = part.length > classCol && !part[classCol].isEmpty() ? part[classCol] : null;
                } else if (owner != null && part.length > memberCol && part[0].isEmpty()
                        && (part[1].equals("f") || part[1].equals("m")) && !part[memberCol].isEmpty()) {
                    boolean field = part[1].equals("f");
                    String desc = field ? toOfficial.mapDesc(part[2]) : toOfficial.mapMethodDesc(part[2]);
                    members.put(owner + "." + part[memberCol] + " " + desc, part[3]);
                }
            }
        }
    }

    private void remapJar(Path inputJar, Path outputJar) throws IOException {
        Map<String, byte[]> rawClasses = new TreeMap<>();
        try (ZipFile zip = new ZipFile(inputJar.toFile())) {
            for (ZipEntry entry : Collections.list(zip.entries())) {
                if (!entry.isDirectory() && entry.getName().endsWith(".class")) {
                    byte[] bytes = zip.getInputStream(entry).readAllBytes();
                    ClassReader reader = new ClassReader(bytes);
                    List<String> supers = new ArrayList<>();
                    if (reader.getSuperName() != null) {
                        supers.add(reader.getSuperName());
                    }
                    supers.addAll(List.of(reader.getInterfaces()));
                    parents.put(reader.getClassName(), supers);
                    rawClasses.put(reader.getClassName(), bytes);
                }
            }
        }
        Map<String, byte[]> outEntries = new TreeMap<>();
        for (Map.Entry<String, byte[]> item : rawClasses.entrySet()) {
            ClassWriter writer = new ClassWriter(0);
            ClassVisitor widener = new PackageAccessWidener(writer);
            new ClassReader(item.getValue()).accept(new ClassRemapper(widener, this), 0);
            outEntries.put(map(item.getKey()) + ".class", writer.toByteArray());
        }
        Files.createDirectories(outputJar.getParent());
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(outputJar))) {
            for (Map.Entry<String, byte[]> item : outEntries.entrySet()) {
                out.putNextEntry(new ZipEntry(item.getKey()));
                out.write(item.getValue());
                out.closeEntry();
            }
        }
    }

    @Override
    public String map(String name) {
        return classes.getOrDefault(name, name);
    }

    @Override
    public String mapFieldName(String owner, String name, String desc) {
        return resolveMember(owner, name, desc);
    }

    @Override
    public String mapMethodName(String owner, String name, String desc) {
        return name.startsWith("<") ? name : resolveMember(owner, name, desc);
    }

    private String resolveMember(String owner, String name, String desc) {
        Deque<String> queue = new ArrayDeque<>(List.of(owner));
        Set<String> seen = new HashSet<>();
        while (!queue.isEmpty()) {
            String type = queue.removeFirst();
            if (!seen.add(type)) {
                continue;
            }
            String mapped = members.get(type + "." + name + " " + desc);
            if (mapped != null) {
                return mapped;
            }
            queue.addAll(parents.getOrDefault(type, List.of()));
        }
        return name;
    }

    private static int widen(int access) {
        return (access & ACCESS_MASK) == 0 ? access | Opcodes.ACC_PUBLIC : access;
    }

    private static final class PackageAccessWidener extends ClassVisitor {
        PackageAccessWidener(ClassVisitor delegate) {
            super(Opcodes.ASM9, delegate);
        }

        @Override
        public void visit(int version, int access, String name, String signature,
                String superName, String[] interfaces) {
            super.visit(version, widen(access), name, signature, superName, interfaces);
        }

        @Override
        public FieldVisitor visitField(int access, String name, String descriptor,
                String signature, Object value) {
            return super.visitField(widen(access), name, descriptor, signature, value);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor,
                String signature, String[] exceptions) {
            return super.visitMethod(widen(access), name, descriptor, signature, exceptions);
        }
    }
}
