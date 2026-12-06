import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Packages the reproducible worldline-cli-&lt;version&gt;.zip distribution and runs a forbidden-content
 * scan rejecting Mojang game classes, game assets, and third-party mods.
 */
public final class CliDistPackage {
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 2, 1, 0, 0, 0);
    private static final List<String> LIB_ARTIFACTS = List.of(
            "worldline-api", "worldline-engine", "worldline-spec",
            "worldline-runner", "worldline-cli", "worldline-provider-b173-server-lifecycle");
    private static final List<String> PROVIDER_SOURCES = List.of(
            "worldline-provider-b173-client",
            "worldline-provider-stationapi",
            "worldline-provider-modloader-forge");

    private CliDistPackage() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 1 && "--self-test".equals(arguments[0])) {
            selfTest();
            return;
        }
        Path root = Path.of(".").toAbsolutePath().normalize();
        Path engineDist = root.resolve(".worldline/dist/engine");
        Path outDir = root.resolve(".worldline/dist/cli");
        for (int i = 0; i < arguments.length; i++) {
            switch (arguments[i]) {
                case "--engine-dist" -> engineDist = root.resolve(arguments[++i]).normalize();
                case "--output" -> outDir = root.resolve(arguments[++i]).normalize();
                default -> throw new IllegalArgumentException("unknown argument: " + arguments[i]);
            }
        }
        String version = readVersion(root);
        Path zip = build(root, engineDist, outDir);
        List<String> problems = scanForbiddenContent(zip);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
        String hash = sha256All(engineDist.resolve("worldline-spec-" + version + ".jar"),
                List.of(Files.readAllBytes(zip))).get(0);
        System.out.println("WORLDLINE_CLI_DIST=PASS");
        System.out.println("zip=" + zip);
        System.out.println("sha256=" + hash);
    }

    static Path build(Path root, Path engineDist, Path outDir) throws Exception {
        String version = readVersion(root);
        String top = "worldline-cli-" + version + "/";
        TreeMap<String, byte[]> files = new TreeMap<>();

        for (String artifact : LIB_ARTIFACTS) {
            String name = artifact + "-" + version + ".jar";
            Path jar = engineDist.resolve(name);
            if (!Files.isRegularFile(jar)) throw new IllegalStateException("missing engine jar: " + jar);
            files.put(top + "lib/" + name, Files.readAllBytes(jar));
        }
        for (String provider : PROVIDER_SOURCES) {
            String name = provider + "-" + version + "-sources.jar";
            Path jar = engineDist.resolve(name);
            if (!Files.isRegularFile(jar)) throw new IllegalStateException("missing provider jar: " + jar);
            files.put(top + "providers/" + name, Files.readAllBytes(jar));
        }

        Path wrapperJar = buildWrapperJar(root, engineDist, version);
        files.put(top + "lib/worldline-dist-cli-" + version + ".jar", Files.readAllBytes(wrapperJar));
        Files.deleteIfExists(wrapperJar);

        files.put(top + "bin/worldline", posixLauncher().getBytes(StandardCharsets.UTF_8));
        files.put(top + "bin/worldline.cmd", windowsLauncher().getBytes(StandardCharsets.US_ASCII));
        files.put(top + "LICENSE", Files.readAllBytes(root.resolve("LICENSE")));
        files.put(top + "THIRD_PARTY_NOTICES.md", Files.readAllBytes(root.resolve("THIRD_PARTY_NOTICES.md")));

        Path specJar = engineDist.resolve("worldline-spec-" + version + ".jar");
        List<String> relNames = new ArrayList<>(files.size());
        List<byte[]> payloads = new ArrayList<>(files.size());
        for (var entry : files.entrySet()) {
            relNames.add(entry.getKey().substring(top.length()));
            payloads.add(entry.getValue());
        }
        List<String> hashes = sha256All(specJar, payloads);
        StringBuilder sums = new StringBuilder();
        for (int i = 0; i < relNames.size(); i++) {
            sums.append(hashes.get(i)).append("  ").append(relNames.get(i)).append('\n');
        }
        files.put(top + "SHA256SUMS", sums.toString().getBytes(StandardCharsets.UTF_8));

        Files.createDirectories(outDir);
        Path zipPath = outDir.resolve("worldline-cli-" + version + ".zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(zipPath))) {
            for (var entry : files.entrySet()) {
                ZipEntry ze = new ZipEntry(entry.getKey());
                ze.setTimeLocal(FIXED_TIME);
                zip.putNextEntry(ze);
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        return zipPath;
    }

    static List<String> scanForbiddenContent(Path zipPath) throws IOException {
        List<String> problems = new ArrayList<>();
        try (ZipFile zip = new ZipFile(zipPath.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                checkEntryName(name, name, problems);
                if (name.endsWith(".jar")) {
                    boolean inProviders = name.contains("/providers/");
                    byte[] jarBytes = zip.getInputStream(entry).readAllBytes();
                    try (ZipInputStream nested = new ZipInputStream(new ByteArrayInputStream(jarBytes))) {
                        ZipEntry inner;
                        while ((inner = nested.getNextEntry()) != null) {
                            if (!inner.isDirectory())
                                checkEntryName(name + "!" + inner.getName(), inner.getName(), inProviders, problems);
                        }
                    }
                }
            }
        }
        return problems;
    }

    private static void checkEntryName(String label, String entryName, List<String> problems) {
        checkEntryName(label, entryName, false, problems);
    }

    private static void checkEntryName(
            String label, String entryName, boolean inProviders, List<String> problems) {
        String lower = entryName.toLowerCase();
        String file = entryName.contains("/") ? entryName.substring(entryName.lastIndexOf('/') + 1) : entryName;
        boolean worldlineProbeJava = inProviders
                && file.startsWith("mod_Worldline") && file.endsWith(".java");
        if (!worldlineProbeJava && (lower.startsWith("net/minecraft/") || lower.startsWith("com/mojang/")
                || lower.contains("/net/minecraft/") || lower.contains("/com/mojang/")
                || lower.startsWith("assets/minecraft/") || lower.contains("/assets/minecraft/"))) {
            problems.add("forbidden game content: " + label);
        }
        if ((lower.endsWith(".class") && (lower.contains("org/lwjgl/") || lower.contains("paulscode/")
                || lower.contains("net/java/jinput/")))) {
            problems.add("forbidden runtime library class: " + label);
        }
        if (lower.endsWith("terrain.png") || lower.endsWith("pack.mcmeta")
                || lower.endsWith(".ogg") || lower.endsWith(".wav")
                || lower.endsWith("minecraft.jar") || lower.endsWith("minecraft_server.jar")
                || lower.contains("minecraft-b1.7.3") || lower.contains("minecraft-1.2.5")) {
            problems.add("forbidden game asset or jar: " + label);
        }
        String fileLower = file.toLowerCase();
        if ((!worldlineProbeJava && fileLower.startsWith("mod_")) || fileLower.startsWith("fabric-loader-")
                || fileLower.startsWith("sponge-mixin-") || fileLower.startsWith("stationapi-")
                || fileLower.startsWith("minecraftforge-") || fileLower.startsWith("modloadermp-")) {
            problems.add("forbidden mod or loader artifact: " + label);
        }
    }

    private static Path buildWrapperJar(Path root, Path engineDist, String version) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-dist-cli-build-");
        try {
            Path classes = tmp.resolve("classes");
            Files.createDirectories(classes);
            Path src = root.resolve("release/cli/src/worldline/release/WorldlineDistCli.java");
            Path cliJar = engineDist.resolve("worldline-cli-" + version + ".jar");
            Path apiJar = engineDist.resolve("worldline-api-" + version + ".jar");
            Path specJar = engineDist.resolve("worldline-spec-" + version + ".jar");
            String sep = System.getProperty("path.separator");
            JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
            if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
            int rc = compiler.run(null, null, System.err, "--release", "21",
                    "-classpath", cliJar + sep + apiJar + sep + specJar,
                    "-d", classes.toString(), src.toString());
            if (rc != 0) throw new IllegalStateException("javac failed for WorldlineDistCli");

            TreeMap<String, byte[]> entries = new TreeMap<>();
            collectDir(classes, classes, entries);
            entries.put("worldline-release.properties",
                    ("version=" + version + "\n").getBytes(StandardCharsets.UTF_8));
            entries.put("META-INF/LICENSE", Files.readAllBytes(root.resolve("LICENSE")));
            entries.put("META-INF/THIRD_PARTY_NOTICES.md",
                    Files.readAllBytes(root.resolve("THIRD_PARTY_NOTICES.md")));

            Path outJar = Files.createTempFile("worldline-dist-cli-", ".jar");
            try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(outJar))) {
                JarEntry mf = new JarEntry("META-INF/MANIFEST.MF");
                mf.setTimeLocal(FIXED_TIME);
                jar.putNextEntry(mf);
                jar.write(("Manifest-Version: 1.0\r\nMain-Class: worldline.release.WorldlineDistCli\r\n\r\n")
                        .getBytes(StandardCharsets.UTF_8));
                jar.closeEntry();
                for (var e : entries.entrySet()) {
                    JarEntry je = new JarEntry(e.getKey());
                    je.setTimeLocal(FIXED_TIME);
                    jar.putNextEntry(je);
                    jar.write(e.getValue());
                    jar.closeEntry();
                }
            }
            return outJar;
        } finally {
            deleteTree(tmp);
        }
    }

    private static String posixLauncher() {
        return "#!/usr/bin/env sh\n"
                + "set -eu\n"
                + "BASE_DIR=$(CDPATH= cd -- \"$(dirname -- \"$0\")/..\" && pwd)\n"
                + "exec java -Xmx1g -cp \"$BASE_DIR/lib/*\" worldline.release.WorldlineDistCli \"$@\"\n";
    }

    private static String windowsLauncher() {
        return "@echo off\r\n"
                + "setlocal\r\n"
                + "set BASE_DIR=%~dp0..\r\n"
                + "java -Xmx1g -cp \"%BASE_DIR%\\lib\\*\" worldline.release.WorldlineDistCli %*\r\n";
    }

    private static String readVersion(Path root) throws IOException {
        Properties props = new Properties();
        try (var r = Files.newBufferedReader(root.resolve("playtest/release/worldline.properties"),
                StandardCharsets.UTF_8)) {
            props.load(r);
        }
        String version = props.getProperty("version");
        if (version == null || version.isBlank()) throw new IllegalStateException("missing version");
        return version.trim();
    }

    private static void collectDir(Path base, Path dir, Map<String, byte[]> out) throws IOException {
        try (Stream<Path> s = Files.list(dir)) {
            for (Path child : s.sorted().toList()) {
                if (Files.isDirectory(child)) collectDir(base, child, out);
                else out.put(base.relativize(child).toString().replace('\\', '/'), Files.readAllBytes(child));
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (Stream<Path> s = Files.list(dir)) {
            for (Path c : s.toList()) {
                if (Files.isDirectory(c)) deleteTree(c);
                else Files.delete(c);
            }
        }
        Files.delete(dir);
    }

    private static List<String> sha256All(Path specJar, List<byte[]> payloads) throws Exception {
        List<String> hashes = new ArrayList<>(payloads.size());
        try (URLClassLoader loader = new URLClassLoader(new URL[] { specJar.toUri().toURL() })) {
            Method digestMethod = loader.loadClass("worldline.testmodel.ScenarioHexDigest")
                    .getMethod("sha256", byte[].class);
            for (byte[] payload : payloads) {
                hashes.add((String) digestMethod.invoke(null, payload));
            }
        }
        return hashes;
    }

    private static void selfTest() throws Exception {
        Path badZip = Files.createTempFile("worldline-bad-cli-", ".zip");
        try {
            try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(badZip))) {
                z.putNextEntry(new ZipEntry("worldline-cli/lib/net/minecraft/client/Minecraft.class"));
                z.write(new byte[] {1, 2, 3});
                z.closeEntry();
                z.putNextEntry(new ZipEntry("worldline-cli/assets/minecraft/textures/terrain.png"));
                z.write(new byte[] {4, 5});
                z.closeEntry();
                z.putNextEntry(new ZipEntry("worldline-cli/lib/mod_Example.class"));
                z.write(new byte[] {6, 7});
                z.closeEntry();
            }
            List<String> hits = scanForbiddenContent(badZip);
            if (hits.size() < 3) throw new IllegalStateException("expected 3 forbidden hits, got: " + hits);
            System.out.println("  cli forbidden-content scan self-test: passed (" + hits.size() + " hits blocked)");
        } finally {
            Files.deleteIfExists(badZip);
        }
    }
}
