import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/** Builds and lock-verifies deterministic Worldline engine artifacts and source-only provider bundles. */
public final class EnginePackage {
    static final String LOCK_PATH = "release/engine-artifacts.lock";
    private static final String DEFAULT_DIST = ".worldline/dist/engine";

    private EnginePackage() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of(".").toAbsolutePath().normalize();
        boolean compile = false;
        boolean writeLock = false;
        Path output = root.resolve(DEFAULT_DIST);
        for (int i = 0; i < arguments.length; i++) {
            switch (arguments[i]) {
                case "--compile" -> compile = true;
                case "--write-lock" -> writeLock = true;
                case "--output" -> output = root.resolve(arguments[++i]).normalize();
                default -> throw new IllegalArgumentException("unknown argument: " + arguments[i]);
            }
        }
        execute(root, output, compile, writeLock);
    }

    static void validate(Path root) throws Exception {
        execute(root, root.resolve(DEFAULT_DIST), false, false);
    }

    static void execute(Path root, Path output, boolean compile, boolean writeLock) throws Exception {
        Properties release = StrictProperties.load(root.resolve("playtest/release/worldline.properties"));
        String version = required(release, "version");
        if (compile) ensureCompiled(root);
        Files.createDirectories(output);

        Properties generatedLock = new Properties();
        generatedLock.setProperty("schema", "1");
        generatedLock.setProperty("version", version);

        Path classesDir = root.resolve(".worldline/build/classes");
        Path adaptersDir = root.resolve(".worldline/build/adapter-classes");
        List<String> summary = new ArrayList<>();

        for (var spec : compiledSpecs()) {
            Path jar = output.resolve(spec.id + "-" + version + ".jar");
            Path sourcesJar = output.resolve(spec.id + "-" + version + "-sources.jar");
            Path javadocJar = output.resolve(spec.id + "-" + version + "-javadoc.jar");

            Map<String, byte[]> classEntries = collectCompiledEntries(root, classesDir, adaptersDir, spec);
            EnginePackageWriter.writeJar(jar, classEntries, spec.mainClass, version, root);
            Map<String, byte[]> sourceEntries = collectCompiledSources(root, spec);
            EnginePackageWriter.writeJar(sourcesJar, sourceEntries, null, version, root);
            EnginePackageWriter.writeJavadocJar(javadocJar, spec.id, version, classEntries.keySet(), root);

            recordCompiledLock(generatedLock, spec.lockKey, jar, sourcesJar, javadocJar);
            summary.add(spec.id + ".sha256=" + generatedLock.getProperty("artifact." + spec.lockKey + ".sha256"));
        }

        for (var provider : sourceProviderSpecs()) {
            Path sourcesJar = output.resolve(provider.id + "-" + version + "-sources.jar");
            Path sourcesZip = output.resolve(provider.id + "-" + version + "-sources.zip");
            Map<String, byte[]> entries = collectProviderSources(root, provider);
            EnginePackageWriter.writeJar(sourcesJar, entries, null, version, root);
            EnginePackageWriter.writeZip(sourcesZip, entries, root);

            recordSourceBundleLock(generatedLock, provider.lockKey, sourcesJar, sourcesZip);
            summary.add(provider.id + ".sources.sha256="
                    + generatedLock.getProperty("artifact." + provider.lockKey + ".sources.sha256"));
        }

        Path lockFile = root.resolve(LOCK_PATH);
        if (writeLock) {
            writeSortedProperties(lockFile, generatedLock);
        } else if (Files.isRegularFile(lockFile)) {
            verifyLock(lockFile, generatedLock);
        }
        System.out.println("WORLDLINE_ENGINE_PACKAGE=PASS");
        for (String line : summary) System.out.println(line);
    }

    private static void ensureCompiled(Path root) throws Exception {
        RepositoryConfiguration config = new RepositoryConfiguration(root);
        config.load();
        List<String> modules = config.modules();
        Path build = root.resolve(".worldline/build");
        boolean needModules = modules.stream()
                .anyMatch(m -> !Files.isRegularFile(build.resolve("classes").resolve(m).resolve(".complete")));
        if (needModules) new ModuleBuild(root, build, config.values(), modules).compileAll();
        Path serverAdapter = build.resolve("adapter-classes/b173-server");
        Path serverTestkit = build.resolve("adapter-classes/b173-server-testkit");
        if (!Files.isDirectory(serverAdapter) || !Files.isDirectory(serverTestkit)) {
            new PortableAdapterCheck(root, build, config.required("java.release")).execute();
        }
    }

    private static Map<String, byte[]> collectCompiledEntries(
            Path root, Path classesDir, Path adaptersDir, CompiledSpec spec) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        if (spec.modules != null) {
            for (String module : spec.modules) {
                Path modRoot = classesDir.resolve(module);
                if (!Files.isRegularFile(modRoot.resolve(".complete")))
                    throw new IllegalStateException("missing compiled module " + module + "; pass --compile");
                EnginePackageWriter.collectDirectory(modRoot, "", true, Set.of(".complete"), entries);
            }
        }
        if (spec.adapterDirs != null) {
            for (String dir : spec.adapterDirs) {
                EnginePackageWriter.collectDirectory(adaptersDir.resolve(dir), "", true, Set.of(), entries);
            }
        }
        return entries;
    }

    private static Map<String, byte[]> collectCompiledSources(Path root, CompiledSpec spec) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        if (spec.modules != null) {
            for (String module : spec.modules) {
                Path base = HarnessLayout.module(root, module);
                Path javaRoot = base.resolve("src/main/java");
                if (Files.isDirectory(javaRoot))
                    EnginePackageWriter.collectDirectory(javaRoot, "", false, Set.of(), entries);
                Path resRoot = base.resolve("src/main/resources");
                if (Files.isDirectory(resRoot))
                    EnginePackageWriter.collectDirectory(resRoot, "", false, Set.of(), entries);
            }
        }
        if (spec.extraSourceRoots != null) {
            for (String rel : spec.extraSourceRoots) {
                Path dir = root.resolve(rel);
                if (Files.isDirectory(dir))
                    EnginePackageWriter.collectDirectory(dir, "", false, Set.of(), entries);
            }
        }
        return entries;
    }

    private static Map<String, byte[]> collectProviderSources(Path root, SourceProviderSpec spec)
            throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (String rel : spec.dirs) {
            Path path = root.resolve(rel);
            if (Files.isDirectory(path))
                EnginePackageWriter.collectDirectory(path, rel + "/", false, Set.of(), entries);
            else if (Files.isRegularFile(path))
                EnginePackageWriter.addSingleFile(path, rel, entries);
            else
                throw new IllegalStateException("missing provider source path: " + rel);
        }
        return entries;
    }

    private static void recordCompiledLock(
            Properties lock, String key, Path jar, Path sourcesJar, Path javadocJar) throws Exception {
        String p = "artifact." + key + ".";
        EnginePackageWriter.LockStats mainStats = EnginePackageWriter.inspectJar(jar);
        EnginePackageWriter.LockStats srcStats = EnginePackageWriter.inspectJar(sourcesJar);
        EnginePackageWriter.LockStats docStats = EnginePackageWriter.inspectJar(javadocJar);
        lock.setProperty(p + "file", jar.getFileName().toString());
        lock.setProperty(p + "bytes", Long.toString(mainStats.bytes()));
        lock.setProperty(p + "sha256", mainStats.sha256());
        lock.setProperty(p + "entry.count", Integer.toString(mainStats.entryCount()));
        lock.setProperty(p + "class.count", Integer.toString(mainStats.classCount()));
        lock.setProperty(p + "entries.sha256", mainStats.entriesSha256());
        lock.setProperty(p + "sources.file", sourcesJar.getFileName().toString());
        lock.setProperty(p + "sources.sha256", srcStats.sha256());
        lock.setProperty(p + "javadoc.file", javadocJar.getFileName().toString());
        lock.setProperty(p + "javadoc.sha256", docStats.sha256());
    }

    private static void recordSourceBundleLock(Properties lock, String key, Path sourcesJar, Path sourcesZip)
            throws Exception {
        String p = "artifact." + key + ".";
        EnginePackageWriter.LockStats jarStats = EnginePackageWriter.inspectJar(sourcesJar);
        String zipHash = HexDigest.sha256Hex(Files.readAllBytes(sourcesZip));
        lock.setProperty(p + "sources.file", sourcesJar.getFileName().toString());
        lock.setProperty(p + "sources.bytes", Long.toString(jarStats.bytes()));
        lock.setProperty(p + "sources.sha256", jarStats.sha256());
        lock.setProperty(p + "sources.entries.sha256", jarStats.entriesSha256());
        lock.setProperty(p + "zip.file", sourcesZip.getFileName().toString());
        lock.setProperty(p + "zip.bytes", Long.toString(Files.size(sourcesZip)));
        lock.setProperty(p + "zip.sha256", zipHash);
    }

    private static void verifyLock(Path lockFile, Properties actual) throws IOException {
        Properties expected = StrictProperties.load(lockFile);
        if (!expected.stringPropertyNames().equals(actual.stringPropertyNames())) {
            throw new IllegalStateException(LOCK_PATH + " keys differ from packaged engine artifacts");
        }
        for (String key : new TreeMap<String, Object>(expected.size() == 0 ? Map.of() : Map.of()).keySet()) {
            assert key != null;
        }
        for (String key : expected.stringPropertyNames().stream().sorted().toList()) {
            String want = expected.getProperty(key);
            String got = actual.getProperty(key);
            if (!want.equals(got)) {
                throw new IllegalStateException(LOCK_PATH + " drift at " + key + ": " + got + " != " + want);
            }
        }
    }

    private static void writeSortedProperties(Path path, Properties props) throws IOException {
        Files.createDirectories(path.getParent());
        StringBuilder out = new StringBuilder("# Deterministic Worldline engine artifacts lock\n");
        for (String key : props.stringPropertyNames().stream().sorted().toList()) {
            out.append(key).append('=').append(props.getProperty(key)).append('\n');
        }
        Files.writeString(path, out.toString(), StandardCharsets.UTF_8);
    }

    private static String required(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException("missing property: " + key);
        return value;
    }

    private static List<CompiledSpec> compiledSpecs() {
        return List.of(
                new CompiledSpec("api", "worldline-api", null,
                        PublishGraphCheck.ARTIFACT_MODULES.get("worldline-api"), null, null),
                new CompiledSpec("engine", "worldline-engine", null,
                        PublishGraphCheck.ARTIFACT_MODULES.get("worldline-engine"), null, null),
                new CompiledSpec("spec", "worldline-spec", null,
                        PublishGraphCheck.ARTIFACT_MODULES.get("worldline-spec"), null, null),
                new CompiledSpec("runner", "worldline-runner", null,
                        PublishGraphCheck.ARTIFACT_MODULES.get("worldline-runner"), null, null),
                new CompiledSpec("cli", "worldline-cli", "worldline.cli.WorldlineCli",
                        PublishGraphCheck.ARTIFACT_MODULES.get("worldline-cli"), null, null),
                new CompiledSpec("provider_b173_server", "worldline-provider-b173-server-lifecycle", null, null,
                        List.of("b173-server", "b173-server-testkit"),
                        List.of("games/b1.7.3/adapters/server/src/main/java",
                                "games/b1.7.3/adapters/server/src/testkit/java",
                                "games/b1.7.3/adapters/server/src/testkit/resources")));
    }

    private static List<SourceProviderSpec> sourceProviderSpecs() {
        return List.of(
                new SourceProviderSpec("provider_b173_client", "worldline-provider-b173-client", List.of(
                        "games/b1.7.3/adapters/client/src/main/java",
                        "games/b1.7.3/adapters/client/contract-src",
                        "games/b1.7.3/adapters/client/headless-src",
                        "games/b1.7.3/adapters/client/semantics")),
                new SourceProviderSpec("provider_stationapi", "worldline-provider-stationapi", List.of(
                        "loaders/stationapi/adapter/src/main/java",
                        "loaders/stationapi/adapter/runtime-src",
                        "loaders/stationapi/adapter/semantics")),
                new SourceProviderSpec("provider_modloader_forge", "worldline-provider-modloader-forge", List.of(
                        "loaders/modloader-forge/adapter/src/main/java",
                        "loaders/modloader-forge/adapter/src/main/resources",
                        "loaders/modloader-forge/adapter/runtime-src",
                        "loaders/modloader-forge/adapter/qualification-src",
                        "loaders/modloader-forge/adapter/testkit-src",
                        "loaders/modloader-forge/adapter/semantics",
                        "loaders/modloader-forge/adapter/README.md",
                        "loaders/modloader-forge/adapter/runtime-sources.properties",
                        "loaders/modloader-forge/adapter/qualification.properties")));
    }

    private record CompiledSpec(
            String lockKey, String id, String mainClass, List<String> modules,
            List<String> adapterDirs, List<String> extraSourceRoots) { }

    private record SourceProviderSpec(String lockKey, String id, List<String> dirs) { }
}
