package worldline.probe.pd.build;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.Opcodes;

/** Shared deterministic builder utilities for the Pack Doctor probe mod family. */
public final class ProbeJarBuilder {
    public static final LocalDateTime FIXED_TIME = LocalDateTime.of(2020, 1, 1, 0, 0, 0);

    public static final String B173_SERVER_SHA =
            "033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d";
    public static final String B173_CLIENT_SHA =
            "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    public static final String M125_SERVER_SHA =
            "19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1";
    public static final String M125_CLIENT_SHA =
            "c1c3740a912ef523a8bd46605ab5708643498330140cba175c7ce6f177e468e1";

    public static final String MODLOADER_B173_SHA =
            "78bc1107a2ae78334d1086c7f372601c141b53345f23ce73931ef318df5cf83e";
    public static final String MLMP_CLIENT_SHA =
            "69dc20ce6cb578e0101471ea9a4e270a45f7f771cc46fcbab993bef7e9da4e23";
    public static final String MLMP_SERVER_SHA =
            "238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8";
    public static final String FORGE_125_SERVER_SHA =
            "1642ef6da593daf4da6a9b4f7e63e075f8c07c1bcc9146b4da886b733a975558";
    public static final String STATIONAPI_SHA =
            "2f398b25df588026bc9a53d3fcca7e55a449e5aeda670023f3ccd6acab2a1978";
    public static final String BABRIC_INTER_SHA =
            "c042865157f4c6adb957b7b191b757419542d8cabbf5b1971125cc19d4566d15";
    public static final String FABRIC_LOADER_SHA =
            "73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958";
    public static final String MIXIN_SHA =
            "9e90efec71d2bad5b96c9089f019d14a8603227d3c5f408d12f53fae89d99d41";
    public static final String ASM_SHA =
            "ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb";
    public static final String ASM_COMMONS_SHA =
            "6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895";
    public static final String ASM_TREE_SHA =
            "3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b";

    public record ProbeSpec(
            String id,
            String era,
            String loader,
            String side,
            String family,
            int javaRelease,
            Map<String, String> javaSources,
            Map<String, byte[]> resources,
            String baseClassOverride,
            int baseClassTag,
            List<Path> extraCompileJars,
            List<String> extraClassesToDrop) {
    }

    public record BuiltProbe(String id, Path jarPath, long bytes, String sha256) {
    }

    private final Path root;

    public ProbeJarBuilder(Path root) {
        this.root = root;
    }

    public Path root() {
        return root;
    }

    public Path requireOfficialJar(String relative, String expectedSha) throws Exception {
        Path jar = root.resolve(relative);
        require(Files.isRegularFile(jar), "missing official JAR: " + jar);
        String actual = sha256(jar);
        require(expectedSha.equals(actual), "SHA-256 mismatch for " + jar + ": " + actual);
        return jar;
    }

    public Path requireModArchive(String expectedSha) throws Exception {
        Path dir = root.resolve("local/mods").resolve(expectedSha);
        require(Files.isDirectory(dir), "missing local/mods bucket: " + dir);
        List<Path> files;
        try (Stream<Path> stream = Files.list(dir)) {
            files = stream.filter(Files::isRegularFile)
                    .filter(p -> p.toString().endsWith(".jar") || p.toString().endsWith(".zip"))
                    .sorted().toList();
        }
        require(files.size() == 1, "expected 1 archive in " + dir + ", found " + files.size());
        Path archive = files.get(0);
        String actual = sha256(archive);
        require(expectedSha.equals(actual), "SHA-256 mismatch for " + archive + ": " + actual);
        return archive;
    }

    public BuiltProbe buildSpec(
            ProbeSpec spec,
            List<Path> baseClasspath,
            Path officialJarForOverride,
            Path outDir) throws Exception {
        Path staging = Files.createTempDirectory("wl-pd-" + spec.id() + "-");
        try {
            Path srcDir = staging.resolve("src");
            Path classesDir = staging.resolve("classes");
            Files.createDirectories(srcDir);
            Files.createDirectories(classesDir);

            List<Path> sources = new ArrayList<>();
            for (Map.Entry<String, String> entry : spec.javaSources().entrySet()) {
                Path file = srcDir.resolve(entry.getKey());
                Files.createDirectories(file.getParent());
                Files.writeString(file, entry.getValue(), StandardCharsets.UTF_8);
                sources.add(file);
            }
            if (!sources.isEmpty()) {
                List<Path> cp = new ArrayList<>(baseClasspath);
                if (spec.extraCompileJars() != null) {
                    cp.addAll(spec.extraCompileJars());
                }
                compile(spec.javaRelease(), cp, sources, classesDir);
            }
            if (spec.extraClassesToDrop() != null) {
                for (String drop : spec.extraClassesToDrop()) {
                    Files.deleteIfExists(classesDir.resolve(drop));
                }
            }
            Map<String, byte[]> extraEntries = new TreeMap<>();
            if (spec.resources() != null) {
                extraEntries.putAll(spec.resources());
            }
            if (spec.baseClassOverride() != null && !spec.baseClassOverride().isEmpty()) {
                byte[] officialBytes = readZipEntry(officialJarForOverride, spec.baseClassOverride() + ".class");
                byte[] patched = patchAddTagField(officialBytes, "WORLDLINE_PD_JARMOD_TAG", spec.baseClassTag());
                extraEntries.put(spec.baseClassOverride() + ".class", patched);
            }
            Files.createDirectories(outDir);
            Path outJar = outDir.resolve(spec.id() + ".jar");
            packageDeterministicJar(spec.id(), "1.0.0", classesDir, extraEntries, outJar);
            return new BuiltProbe(spec.id(), outJar, Files.size(outJar), sha256(outJar));
        } finally {
            deleteTree(staging);
        }
    }

    public void compile(int release, List<Path> classpath, List<Path> sources, Path outDir)
            throws Exception {
        List<String> cmd = new ArrayList<>();
        cmd.add(tool("javac"));
        cmd.add("-J-Xmx1g");
        cmd.add("-encoding");
        cmd.add("UTF-8");
        cmd.add("--release");
        cmd.add(Integer.toString(release));
        cmd.add("-proc:none");
        cmd.add("-Xlint:all,-options,-classfile,-auxiliaryclass");
        cmd.add("-Werror");
        if (!classpath.isEmpty()) {
            cmd.add("-cp");
            cmd.add(joinPaths(classpath));
        }
        cmd.add("-d");
        cmd.add(outDir.toString());
        for (Path source : sources) {
            cmd.add(source.toString());
        }
        run(cmd, 120);
    }

    public static void packageDeterministicJar(
            String title,
            String version,
            Path classesDir,
            Map<String, byte[]> extraEntries,
            Path outputJar) throws IOException {
        Map<String, byte[]> entries = new TreeMap<>();
        String manifest = "Manifest-Version: 1.0\n"
                + "Implementation-Title: " + title + "\n"
                + "Implementation-Version: " + version + "\n"
                + "Built-By: Worldline-Reproducible-Builder\n\n";
        entries.put("META-INF/MANIFEST.MF", manifest.getBytes(StandardCharsets.UTF_8));
        if (Files.isDirectory(classesDir)) {
            try (Stream<Path> stream = Files.walk(classesDir)) {
                for (Path file : stream.filter(Files::isRegularFile).sorted().toList()) {
                    String name = classesDir.relativize(file).toString().replace('\\', '/');
                    entries.put(name, Files.readAllBytes(file));
                }
            }
        }
        for (Map.Entry<String, byte[]> extra : extraEntries.entrySet()) {
            entries.put(extra.getKey(), extra.getValue());
        }
        try (OutputStream out = Files.newOutputStream(outputJar);
                ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(Deflater.DEFAULT_COMPRESSION);
            for (Map.Entry<String, byte[]> item : entries.entrySet()) {
                ZipEntry entry = new ZipEntry(item.getKey());
                entry.setTimeLocal(FIXED_TIME);
                zip.putNextEntry(entry);
                zip.write(item.getValue());
                zip.closeEntry();
            }
        }
    }

    public static byte[] patchAddTagField(byte[] officialClass, String fieldName, int tagValue) {
        ClassReader reader = new ClassReader(officialClass);
        ClassWriter writer = new ClassWriter(0);
        ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            private boolean seen = false;

            @Override
            public FieldVisitor visitField(
                    int access, String name, String descriptor, String signature, Object value) {
                if (fieldName.equals(name)) {
                    seen = true;
                }
                return super.visitField(access, name, descriptor, signature, value);
            }

            @Override
            public void visitEnd() {
                if (!seen) {
                    FieldVisitor fv = super.visitField(
                            Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_FINAL,
                            fieldName, "I", null, Integer.valueOf(tagValue));
                    if (fv != null) {
                        fv.visitEnd();
                    }
                }
                super.visitEnd();
            }
        };
        reader.accept(visitor, 0);
        return writer.toByteArray();
    }

    public static byte[] readZipEntry(Path archive, String entryName) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = zip.getEntry(entryName);
            require(entry != null, "missing entry " + entryName + " in " + archive);
            try (InputStream in = zip.getInputStream(entry)) {
                return in.readAllBytes();
            }
        }
    }

    public void extractNestedJars(Path parentArchive, String prefix, Path targetDir) throws IOException {
        Files.createDirectories(targetDir);
        try (ZipFile zip = new ZipFile(parentArchive.toFile())) {
            for (ZipEntry entry : zip.stream().sorted(Comparator.comparing(ZipEntry::getName)).toList()) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith(prefix) && name.endsWith(".jar")) {
                    String base = name.substring(name.lastIndexOf('/') + 1);
                    Path dest = targetDir.resolve(base);
                    try (InputStream in = zip.getInputStream(entry)) {
                        Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        }
    }

    public void installToLocalBucket(BuiltProbe built) throws IOException {
        Path bucket = root.resolve("local/mods").resolve(built.sha256());
        Files.createDirectories(bucket);
        Path dest = bucket.resolve(built.jarPath().getFileName());
        Files.copy(built.jarPath(), dest, StandardCopyOption.REPLACE_EXISTING);
    }

    public void writeDescriptor(ProbeSpec spec, BuiltProbe built) throws IOException {
        Path dir = root.resolve("artifacts/mods");
        Files.createDirectories(dir);
        Path desc = dir.resolve(spec.id() + ".properties");
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("id", spec.id());
        fields.put("era", spec.era());
        fields.put("loader", spec.loader());
        fields.put("side", spec.side());
        fields.put("expected.bytes", Long.toString(built.bytes()));
        fields.put("expected.sha256", built.sha256());
        fields.put("source.url", "build:java mods/probes/packdoctor/BuildPackDoctorProbes.java --loader "
                + spec.family() + " --id " + spec.id());
        fields.put("license", "MIT");
        fields.put("redistributable", "true");
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            sb.append(entry.getKey()).append('=').append(entry.getValue()).append('\n');
        }
        Files.writeString(desc, sb.toString(), StandardCharsets.UTF_8);
    }

    public String run(List<String> command, int timeoutSeconds) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true);
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process process = pb.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(timeoutSeconds, TimeUnit.SECONDS),
                "command timed out: " + String.join(" ", command));
        if (process.exitValue() != 0) {
            throw new IllegalStateException("command failed (" + command.get(0) + "):\n" + output);
        }
        return output;
    }

    public static String sha256(Path path) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        return HexFormat.of().formatHex(digest);
    }

    public static String tool(String name) {
        return Paths.get(System.getProperty("java.home"), "bin", name).toString();
    }

    public static String joinPaths(List<Path> paths) {
        return String.join(File.pathSeparator, paths.stream().map(Path::toString).toList());
    }

    public static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    public static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
