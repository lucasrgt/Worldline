import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Reproducibly builds the first-party jar-mod pair and its hand-merged copy:
 * {@code java loaders/probes/jarmod/BuildJarModProbes.java [--out DIR] [--install] [--verify-reproducible]}.
 * {@code --install} also copies each archive to {@code local/mods/<sha256>/}, where variants find it.
 * {@code worldline-probe-jarmod-a} holds {@code mod_WorldlineJarMod} and helper copy "a";
 * {@code worldline-probe-jarmod-b} holds helper copy "b"; {@code worldline-probe-jarmod-merged} is A's
 * entries overwritten by B's, the merge a jar-mod install of A then B makes.
 */
public final class BuildJarModProbes {
    private static final String MLMP_SERVER_SHA = "238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8";
    private static final String SERVER_SHA = "033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d";

    private BuildJarModProbes() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get("").toAbsolutePath().normalize();
        Path out = root.resolve(".worldline/probes");
        boolean verify = false;
        boolean install = false;
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--out") && i + 1 < args.length) {
                out = Paths.get(args[++i]).toAbsolutePath().normalize();
            } else if (args[i].equals("--verify-reproducible")) {
                verify = true;
            } else if (args[i].equals("--install")) {
                install = true;
            } else {
                throw new IllegalArgumentException("usage: BuildJarModProbes [--out DIR] [--install] [--verify-reproducible]");
            }
        }
        Map<String, byte[]> first = build(root);
        if (verify && !same(first, build(root))) {
            throw new IllegalStateException("non-reproducible jar-mod probe build");
        }
        Files.createDirectories(out);
        for (Map.Entry<String, byte[]> jar : first.entrySet()) {
            Path file = out.resolve(jar.getKey() + ".jar");
            Files.write(file, jar.getValue());
            if (install) {
                Path bucket = root.resolve("local/mods").resolve(sha256(jar.getValue()));
                Files.createDirectories(bucket);
                Files.write(bucket.resolve(jar.getKey() + ".jar"), jar.getValue());
            }
            System.out.println("BUILT " + file + " bytes=" + jar.getValue().length + " sha256=" + sha256(jar.getValue()));
        }
    }

    private static Map<String, byte[]> build(Path root) throws Exception {
        Path a = compile(root, "a");
        Path b = compile(root, "b");
        Map<String, byte[]> jars = new TreeMap<>();
        TreeMap<String, byte[]> entriesA = classes(a);
        TreeMap<String, byte[]> entriesB = classes(b);
        TreeMap<String, byte[]> merged = new TreeMap<>(entriesA);
        merged.putAll(entriesB);
        jars.put("worldline-probe-jarmod-a", jar(entriesA));
        jars.put("worldline-probe-jarmod-b", jar(entriesB));
        jars.put("worldline-probe-jarmod-merged", jar(merged));
        return jars;
    }

    private static Path compile(Path root, String part) throws Exception {
        Path server = checked(root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"), SERVER_SHA);
        Path mlmp;
        try (Stream<Path> files = Files.list(root.resolve("local/mods").resolve(MLMP_SERVER_SHA))) {
            mlmp = checked(files.findFirst().orElseThrow(), MLMP_SERVER_SHA);
        }
        Path classes = Files.createTempDirectory("worldline-jarmod-" + part + "-");
        List<String> command = new ArrayList<>(List.of(Paths.get(System.getProperty("java.home"), "bin", "javac")
                .toString(), "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options", "-Werror", "-cp",
                mlmp + java.io.File.pathSeparator + server, "-d", classes.toString()));
        try (Stream<Path> files = Files.list(root.resolve("loaders/probes/jarmod").resolve(part))) {
            files.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> command.add(p.toString()));
        }
        if (part.equals("a")) {
            command.add(root.resolve("loaders/probes/jarmod/a/WorldlineJarModShared.java").toString());
        }
        Process javac = new ProcessBuilder(command).inheritIO().start();
        if (!javac.waitFor(120, TimeUnit.SECONDS) || javac.exitValue() != 0) {
            throw new IllegalStateException("javac failed for " + part);
        }
        return classes;
    }

    private static TreeMap<String, byte[]> classes(Path dir) throws IOException {
        TreeMap<String, byte[]> out = new TreeMap<>();
        try (Stream<Path> files = Files.walk(dir)) {
            for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                out.put(dir.relativize(file).toString().replace('\\', '/'), Files.readAllBytes(file));
            }
        }
        return out;
    }

    private static byte[] jar(TreeMap<String, byte[]> entries) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (OutputStream sink = bytes; ZipOutputStream zip = new ZipOutputStream(sink)) {
            for (String name : entries.navigableKeySet()) {
                ZipEntry entry = new ZipEntry(name);
                entry.setTimeLocal(java.time.LocalDateTime.of(2020, 1, 1, 0, 0));
                zip.putNextEntry(entry);
                zip.write(entries.get(name));
                zip.closeEntry();
            }
        }
        return bytes.toByteArray();
    }

    private static boolean same(Map<String, byte[]> a, Map<String, byte[]> b) {
        if (!a.keySet().equals(b.keySet())) {
            return false;
        }
        for (String key : a.keySet()) {
            if (!java.util.Arrays.equals(a.get(key), b.get(key))) {
                return false;
            }
        }
        return true;
    }

    private static Path checked(Path file, String sha) throws Exception {
        if (!Files.isRegularFile(file) || !sha256(Files.readAllBytes(file)).equals(sha)) {
            throw new IllegalStateException(file + " is missing or does not hash to " + sha);
        }
        return file;
    }

    private static String sha256(byte[] bytes) throws Exception {
        StringBuilder hex = new StringBuilder();
        for (byte b : MessageDigest.getInstance("SHA-256").digest(bytes)) {
            hex.append(String.format("%02x", b));
        }
        return hex.toString();
    }
}
