import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermission;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Builds deterministic ignored Playtest 0.x authoring and runner distributions. */
public final class PlaytestPackage {
    private static final String VERSION = "0.3.1";
    private static final String GROUP = "org.lazuria";
    private static final String PROVIDER_SERVICE = "META-INF/services/org.lazuria.playtest.TestRuntimeProvider";
    private static final List<String> API = Arrays.asList("api", "extensions", "testmodel", "testapi");
    private static final List<String> RUNNER = Arrays.asList("optimization", "projectconfig", "api", "extensions",
            "invariants", "semantics", "trace", "kernel", "reproduction", "mods", "analysis", "modtest",
            "minimization", "testmodel", "testapi", "testkit", "cli");
    private PlaytestPackage() {}

    public static void main(String[] arguments) throws Exception {
        if (arguments.length > 1) throw new IllegalArgumentException("usage: PlaytestPackage.java [output]");
        Path root = Paths.get("").toAbsolutePath().normalize();
        Path output = root.resolve(arguments.length == 0 ? ".worldline/dist/playtest" : arguments[0])
                .normalize();
        require(output.startsWith(root.resolve(".worldline")), "output must stay under .worldline");
        Path classes = root.resolve(".worldline/build/classes");
        Path adapters = root.resolve(".worldline/build/adapter-classes");
        for (String module : RUNNER) require(Files.isDirectory(classes.resolve(module)),
                "missing compiled module " + module + "; run Gate first");
        Files.createDirectories(output);
        Path api = output.resolve("worldline-test-api-" + VERSION + ".jar");
        Path runner = output.resolve("worldline-test-runner-" + VERSION + ".jar");
        Path provider = output.resolve(
                "worldline-test-provider-b173-server-lifecycle-" + VERSION + ".jar");
        build(api, classes, API, null, List.of(), List.of());
        Path stationApi = compileStationApi(root, classes);
        try {
            List<Path> runnerAdapters = Arrays.asList(
                    adapters.resolve("b173-server"),
                    adapters.resolve("b173-server-testkit"),
                    adapters.resolve("modloader-forge-testkit"),
                    root.resolve("loaders/modloader-forge/adapter/src/main/resources"),
                    stationApi);
            build(runner, classes, RUNNER, "worldline.cli.WorldlineCli", runnerAdapters,
                    List.of("worldline.stationapi.StationApiTestRuntimeProvider"));
        } finally { deleteTree(stationApi); }
        buildRoots(provider, Arrays.asList(adapters.resolve("b173-server"),
                adapters.resolve("b173-server-testkit")));
        maven(output.resolve("maven"), api, "worldline-test-api");
        maven(output.resolve("maven"), runner, "worldline-test-runner");
        maven(output.resolve("maven"), provider,
                "worldline-test-provider-b173-server-lifecycle", true);
        String apiHash = sha256(api), runnerHash = sha256(runner), providerHash = sha256(provider);
        Files.writeString(output.resolve("checksums.properties"), String.join("\n",
                "format=1", api.getFileName() + "=" + apiHash,
                runner.getFileName() + "=" + runnerHash,
                provider.getFileName() + "=" + providerHash) + "\n", StandardCharsets.US_ASCII);
        writeLaunchers(output, runner.getFileName().toString());
        System.out.println("WORLDLINE_PLAYTEST_PACKAGE=PASS");
        System.out.println("api=" + api); System.out.println("runner=" + runner);
        System.out.println("provider=" + provider);
        System.out.println("api.sha256=" + apiHash);
        System.out.println("runner.sha256=" + runnerHash);
        System.out.println("provider.sha256=" + providerHash);
    }

    private static void build(Path target, Path classes, List<String> modules, String main,
            List<Path> extraRoots, List<String> extraProviders) throws Exception {
        Set<String> names = new LinkedHashSet<>(); List<Entry> entries = new ArrayList<>();
        for (String module : modules) {
            Path moduleRoot = classes.resolve(module).toRealPath();
            require(Files.isRegularFile(moduleRoot.resolve(".complete")),
                    "compiled module is not an immutable cache entry: " + module);
            int before = entries.size();
            try (Stream<Path> stream = Files.walk(moduleRoot)) {
                for (Path path : (Iterable<Path>) stream.filter(Files::isRegularFile)
                        .filter(file -> !file.getFileName().toString().equals(".complete"))::iterator) {
                    String name = moduleRoot.relativize(path).toString().replace('\\', '/');
                    require(names.add(name), "duplicate distribution entry: " + name);
                    require(entries.size() < 20_000, "distribution contains too many entries");
                    byte[] bytes = Files.readAllBytes(path);
                    require(bytes.length <= 8_388_608, "entry too large: " + name);
                    entries.add(new Entry(name, bytes));
                }
            }
            require(entries.size() > before, "compiled module contains no distribution entries: " + module);
        }
        Set<String> services = new LinkedHashSet<>(extraProviders);
        for (Path extra : extraRoots) {
            Path source = extra.toRealPath();
            List<Path> files = new ArrayList<>();
            collectFiles(source, files);
            for (Path path : files) {
                String name = source.relativize(path).toString().replace('\\', '/');
                byte[] bytes = Files.readAllBytes(path);
                if (PROVIDER_SERVICE.equals(name)) {
                    for (String line : new String(bytes, StandardCharsets.UTF_8).split("\\R")) {
                        String trimmed = line.trim();
                        if (!trimmed.isEmpty() && !trimmed.startsWith("#")) services.add(trimmed);
                    }
                    continue;
                }
                require(names.add(name), "duplicate distribution entry: " + name);
                require(entries.size() < 20_000, "distribution contains too many entries");
                require(bytes.length <= 8_388_608, "entry too large: " + name);
                entries.add(new Entry(name, bytes));
            }
        }
        if (!services.isEmpty()) {
            List<String> sorted = new ArrayList<>(services);
            Collections.sort(sorted);
            entries.add(new Entry(PROVIDER_SERVICE,
                    (String.join("\n", sorted) + "\n").getBytes(StandardCharsets.UTF_8)));
        }
        Collections.sort(entries); Files.createDirectories(target.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(target))) {
            write(jar, "META-INF/MANIFEST.MF", manifest(main));
            for (Entry entry : entries) write(jar, entry.name, entry.bytes);
        }
    }

    private static Path compileStationApi(Path root, Path classes) throws Exception {
        Path srcDir = root.resolve("loaders/stationapi/adapter/src/main/java");
        List<Path> sources = new ArrayList<>();
        collectFiles(srcDir, sources);
        sources.removeIf(p -> !p.toString().endsWith(".java"));
        Collections.sort(sources);
        Path out = Files.createTempDirectory("playtest-stationapi-");
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "JDK compiler unavailable");
        String cp = String.join(java.io.File.pathSeparator,
                classes.resolve("api").toString(),
                classes.resolve("testmodel").toString(),
                classes.resolve("testapi").toString());
        List<String> args = new ArrayList<>(Arrays.asList("--release", "21", "-Xlint:all,-options", "-Werror",
                "-classpath", cp, "-d", out.toString()));
        for (Path s : sources) args.add(s.toString());
        java.io.ByteArrayOutputStream diag = new java.io.ByteArrayOutputStream();
        require(compiler.run(null, diag, diag, args.toArray(new String[0])) == 0,
                "stationapi adapter compile failed:\n" + diag.toString(StandardCharsets.UTF_8));
        return out;
    }

    private static void writeLaunchers(Path output, String runnerJar) throws IOException {
        Files.writeString(output.resolve("worldline-test.ps1"), String.join("\n",
                "$ErrorActionPreference = 'Stop'",
                "java -jar (Join-Path $PSScriptRoot '" + runnerJar + "') @args",
                "exit $LASTEXITCODE") + "\n", StandardCharsets.UTF_8);
        Files.writeString(output.resolve("worldline-test.cmd"), String.join("\n", "@echo off",
                "java -jar \"%~dp0" + runnerJar + "\" %*") + "\n", StandardCharsets.US_ASCII);
        Files.writeString(output.resolve("playtest.ps1"), String.join("\n",
                "$ErrorActionPreference = 'Stop'",
                "java -cp (Join-Path $PSScriptRoot '" + runnerJar + "') worldline.cli.SpecRun @args",
                "exit $LASTEXITCODE") + "\n", StandardCharsets.UTF_8);
        Files.writeString(output.resolve("playtest.cmd"), String.join("\n", "@echo off",
                "java -cp \"%~dp0" + runnerJar + "\" worldline.cli.SpecRun %*") + "\n",
                StandardCharsets.US_ASCII);
        writePosix(output.resolve("worldline-test"),
                "#!/usr/bin/env sh\nset -eu\nDIR=$(CDPATH= cd -- \"$(dirname -- \"$0\")\" && pwd)\n"
                + "exec java -jar \"$DIR/" + runnerJar + "\" \"$@\"\n");
        writePosix(output.resolve("playtest"),
                "#!/usr/bin/env sh\nset -eu\nDIR=$(CDPATH= cd -- \"$(dirname -- \"$0\")\" && pwd)\n"
                + "exec java -cp \"$DIR/" + runnerJar + "\" worldline.cli.SpecRun \"$@\"\n");
    }

    private static void writePosix(Path target, String text) throws IOException {
        Files.writeString(target, text, StandardCharsets.US_ASCII);
        try {
            Files.setPosixFilePermissions(target, EnumSet.of(
                    PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE,
                    PosixFilePermission.OWNER_EXECUTE, PosixFilePermission.GROUP_READ,
                    PosixFilePermission.GROUP_EXECUTE, PosixFilePermission.OTHERS_READ,
                    PosixFilePermission.OTHERS_EXECUTE));
        } catch (UnsupportedOperationException ignored) { }
    }

    private static void collectFiles(Path dir, List<Path> out) throws IOException {
        try (Stream<Path> list = Files.list(dir)) {
            for (Path p : list.sorted().toList()) {
                if (Files.isDirectory(p)) collectFiles(p, out);
                else if (Files.isRegularFile(p)) out.add(p);
            }
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        if (Files.isDirectory(dir)) try (Stream<Path> list = Files.list(dir)) {
            for (Path p : list.toList()) deleteTree(p);
        }
        Files.deleteIfExists(dir);
    }
    private static void buildRoots(Path target, List<Path> roots) throws Exception {
        Set<String> names = new LinkedHashSet<>(); List<Entry> entries = new ArrayList<>();
        for (Path configured : roots) {
            Path source = configured.toRealPath(); int before = entries.size();
            try (Stream<Path> stream = Files.walk(source)) {
                for (Path path : (Iterable<Path>) stream.filter(Files::isRegularFile)::iterator) {
                    String name = source.relativize(path).toString().replace('\\', '/');
                    require(names.add(name), "duplicate provider entry: " + name);
                    byte[] bytes = Files.readAllBytes(path);
                    require(bytes.length <= 8_388_608, "provider entry too large: " + name);
                    entries.add(new Entry(name, bytes));
                }
            }
            require(entries.size() > before, "provider root contains no entries: " + configured);
        }
        Collections.sort(entries); Files.createDirectories(target.getParent());
        try (JarOutputStream jar = new JarOutputStream(Files.newOutputStream(target))) {
            write(jar, "META-INF/MANIFEST.MF", manifest(null));
            for (Entry entry : entries) write(jar, entry.name, entry.bytes);
        }
    }
    private static byte[] manifest(String main) {
        String value = "Manifest-Version: 1.0\r\nImplementation-Title: Worldline Playtest\r\n"
                + "Implementation-Version: " + VERSION + "\r\n"
                + (main == null ? "" : "Main-Class: " + main + "\r\n") + "\r\n";
        return value.getBytes(StandardCharsets.US_ASCII);
    }
    private static void maven(Path repository, Path jar, String artifact) throws IOException {
        maven(repository, jar, artifact, false);
    }
    private static void maven(Path repository, Path jar, String artifact,
            boolean dependsOnApi) throws IOException {
        Path directory = repository.resolve(GROUP.replace('.', '/')).resolve(artifact).resolve(VERSION);
        Files.createDirectories(directory);
        Files.copy(jar, directory.resolve(artifact + "-" + VERSION + ".jar"),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        String pom = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<project xmlns=\"http://maven.apache.org/POM/4.0.0\" "
                + "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\" "
                + "xsi:schemaLocation=\"http://maven.apache.org/POM/4.0.0 "
                + "https://maven.apache.org/xsd/maven-4.0.0.xsd\">\n"
                + "  <modelVersion>4.0.0</modelVersion>\n  <groupId>" + GROUP + "</groupId>\n"
                + "  <artifactId>" + artifact + "</artifactId>\n  <version>" + VERSION + "</version>\n"
                + "  <name>Worldline Playtest</name>\n  <licenses><license><name>MIT</name>"
                + "<url>https://opensource.org/license/mit</url></license></licenses>\n"
                + (dependsOnApi ? "  <dependencies><dependency><groupId>" + GROUP
                        + "</groupId><artifactId>worldline-test-api</artifactId><version>"
                        + VERSION + "</version></dependency></dependencies>\n" : "")
                + "</project>\n";
        Files.writeString(directory.resolve(artifact + "-" + VERSION + ".pom"), pom,
                StandardCharsets.UTF_8);
    }
    private static void write(JarOutputStream jar, String name, byte[] bytes) throws IOException {
        JarEntry entry = new JarEntry(name); entry.setTime(0L); jar.putNextEntry(entry);
        jar.write(bytes); jar.closeEntry();
    }
    private static String sha256(Path path) throws Exception {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
        StringBuilder value = new StringBuilder();
        for (byte item : digest) value.append(String.format("%02x", item & 255)); return value.toString();
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
    private static final class Entry implements Comparable<Entry> {
        final String name; final byte[] bytes;
        Entry(String name, byte[] bytes) { this.name = name; this.bytes = bytes; }
        @Override public int compareTo(Entry other) { return name.compareTo(other.name); }
    }
}
