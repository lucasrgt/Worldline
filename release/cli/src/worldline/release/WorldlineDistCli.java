package worldline.release;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import worldline.cli.WorldlineCli;

/**
 * Distribution entrypoint inside worldline-cli-&lt;version&gt;.zip. Adds --version, --help,
 * and `runtime prepare &lt;provider&gt;` cleanly above the existing WorldlineCli router.
 */
public final class WorldlineDistCli {
    private static final String B173_CLIENT_SHA256 =
            "af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c";
    private static final String B173_SERVER_SHA256 =
            "033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d";

    private WorldlineDistCli() { }

    public static void main(String[] arguments) {
        int code = run(arguments, System.out, System.err);
        if (code != 0) System.exit(code);
    }

    public static int run(String[] arguments, PrintStream out, PrintStream err) {
        String version = readVersion();
        if (arguments == null || arguments.length == 0
                || "--help".equals(arguments[0]) || "-h".equals(arguments[0]) || "help".equals(arguments[0])) {
            printHelp(version, out);
            return 0;
        }
        if ("--version".equals(arguments[0]) || "-v".equals(arguments[0])) {
            out.println("worldline " + version);
            return 0;
        }
        if (arguments.length >= 2 && "runtime".equals(arguments[0]) && "prepare".equals(arguments[1])) {
            String provider = arguments.length >= 3 ? arguments[2] : "";
            return prepareRuntime(provider, version, out, err);
        }
        return WorldlineCli.run(arguments, out, err);
    }

    private static int prepareRuntime(String provider, String version, PrintStream out, PrintStream err) {
        if ("b173-server-lifecycle".equals(provider)) {
            out.println("Provider b173-server-lifecycle is precompiled in lib/worldline-provider-b173-server-lifecycle-"
                    + version + ".jar.");
            out.println("To execute server runs, supply minecraft_server.jar (SHA-256 " + B173_SERVER_SHA256
                    + ") via WORLDLINE_SERVER_JAR or 'java toolchains/acquire/Acquire.java b1.7.3 server'.");
            return 0;
        }
        if (!List.of("b173-client", "stationapi", "modloader-forge").contains(provider)) {
            err.println("Unknown provider '" + provider
                    + "'. Expected one of: b173-client, stationapi, modloader-forge, b173-server-lifecycle.");
            return 2;
        }
        try {
            Path distRoot = detectDistRoot();
            Path sourcesJar = distRoot.resolve("providers/worldline-provider-" + provider + "-" + version
                    + "-sources.jar");
            if (!Files.isRegularFile(sourcesJar)) {
                err.println("Missing provider source bundle: " + sourcesJar);
                return 2;
            }
            Path clientJar = findVerifiedClientJar();
            if (clientJar == null) {
                err.println("Cannot prepare provider '" + provider + "': local game JAR not found.");
                err.println("Fetch your JAR (Minecraft Beta 1.7.3 client, expected SHA-256 " + B173_CLIENT_SHA256
                        + ") via 'java toolchains/acquire/Acquire.java b1.7.3 all' or set WORLDLINE_CLIENT_JAR.");
                err.println("Worldline never redistributes Mojang game binaries or third-party mod JARs.");
                return 1;
            }
            Path runtimeOut = defaultRuntimeDir(provider);
            Path mappedBin = findMappedClientClasses();
            if ("b173-client".equals(provider) && mappedBin == null) {
                err.println("Verified client JAR at " + clientJar + ", but mapped classes are missing.");
                err.println("Run 'java toolchains/WorkspaceBootstrap.java' or set WORLDLINE_HOME "
                        + "to a prepared checkout.");
                return 1;
            }
            compileProviderSources(sourcesJar, distRoot.resolve("lib"), clientJar, mappedBin, runtimeOut);
            out.println("Prepared provider '" + provider + "' classes into " + runtimeOut);
            return 0;
        } catch (Exception error) {
            err.println("runtime prepare failed: " + error.getMessage());
            return 1;
        }
    }

    private static void compileProviderSources(
            Path sourcesJar, Path libDir, Path clientJar, Path mappedBin, Path outDir)
            throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK javac tool is required on the active runtime");
        Files.createDirectories(outDir);
        Path extractDir = Files.createTempDirectory(outDir.getParent(), "src-");
        try {
            List<Path> sources = new ArrayList<>();
            try (JarFile jar = new JarFile(sourcesJar.toFile())) {
                var entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    if (entry.isDirectory() || !entry.getName().endsWith(".java")) continue;
                    Path dst = extractDir.resolve(entry.getName()).normalize();
                    if (!dst.startsWith(extractDir)) throw new IllegalStateException("unsafe zip path");
                    Files.createDirectories(dst.getParent());
                    try (InputStream in = jar.getInputStream(entry)) {
                        Files.write(dst, in.readAllBytes());
                    }
                    sources.add(dst);
                }
            }
            List<String> cp = new ArrayList<>();
            try (var jars = Files.list(libDir)) {
                jars.filter(p -> p.getFileName().toString().endsWith(".jar")).sorted()
                        .forEach(p -> cp.add(p.toString()));
            }
            if (mappedBin != null) {
                cp.add(mappedBin.toString());
                Path libs = mappedBin.getParent().getParent().resolve("libraries");
                if (Files.isDirectory(libs)) addJarsRecursively(libs, cp);
            }
            cp.add(clientJar.toString());
            Files.createDirectories(outDir);
            List<String> args = new ArrayList<>(List.of(
                    "--release", "8", "-classpath", String.join(System.getProperty("path.separator"), cp),
                    "-d", outDir.toString()));
            for (Path src : sources) args.add(src.toString());
            int rc = compiler.run(null, null, System.err, args.toArray(String[]::new));
            if (rc != 0) throw new IllegalStateException("javac exited with code " + rc);
        } finally {
            deleteTree(extractDir);
        }
    }

    private static void addJarsRecursively(Path dir, List<String> cp) throws IOException {
        try (var s = Files.list(dir)) {
            for (Path c : s.sorted().toList()) {
                if (Files.isDirectory(c)) addJarsRecursively(c, cp);
                else if (c.getFileName().toString().endsWith(".jar")
                        && !c.getFileName().toString().endsWith("-sources.jar")) {
                    cp.add(c.toString());
                }
            }
        }
    }

    private static Path findMappedClientClasses() {
        List<Path> candidates = new ArrayList<>();
        String envMapped = System.getenv("WORLDLINE_MAPPED_CLASSES");
        if (envMapped != null && !envMapped.isBlank()) candidates.add(Path.of(envMapped));
        String wlHome = System.getenv("WORLDLINE_HOME");
        if (wlHome != null && !wlHome.isBlank()) {
            candidates.add(Path.of(wlHome, "local/workspaces/b1.7.3/minecraft/bin"));
        }
        candidates.add(Path.of("local/workspaces/b1.7.3/minecraft/bin"));
        for (Path p : candidates) {
            if (Files.isRegularFile(p.resolve("net/minecraft/src/AxisAlignedBB.class"))) {
                return p.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    private static Path findVerifiedClientJar() throws Exception {
        List<Path> candidates = new ArrayList<>();
        String envJar = System.getenv("WORLDLINE_CLIENT_JAR");
        if (envJar != null && !envJar.isBlank()) candidates.add(Path.of(envJar));
        String home = userHome();
        if (home != null && !home.isBlank()) {
            candidates.add(Path.of(home, ".worldline/local/artifacts/minecraft-b1.7.3-client.jar"));
        }
        String wlHome = System.getenv("WORLDLINE_HOME");
        if (wlHome != null && !wlHome.isBlank()) {
            candidates.add(Path.of(wlHome, "local/artifacts/minecraft-b1.7.3-client.jar"));
        }
        candidates.add(Path.of("local/artifacts/minecraft-b1.7.3-client.jar"));
        for (Path p : candidates) {
            if (Files.isRegularFile(p) && B173_CLIENT_SHA256.equals(sha256Hex(Files.readAllBytes(p)))) {
                return p.toAbsolutePath().normalize();
            }
        }
        return null;
    }

    private static Path detectDistRoot() throws Exception {
        Path jar = Path.of(WorldlineDistCli.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        Path lib = jar.getParent();
        return lib != null && lib.getParent() != null ? lib.getParent() : Path.of(".").toAbsolutePath().normalize();
    }

    private static Path defaultRuntimeDir(String provider) {
        return Path.of(userHome(), ".worldline", "runtime", provider, "classes").toAbsolutePath().normalize();
    }

    private static String userHome() {
        String envHome = System.getenv("HOME");
        if (envHome != null && !envHome.isBlank()) return envHome;
        return System.getProperty("user.home", ".");
    }

    private static String readVersion() {
        try (InputStream in = WorldlineDistCli.class.getResourceAsStream("/worldline-release.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String v = props.getProperty("version");
                if (v != null && !v.isBlank()) return v.trim();
            }
        } catch (IOException ignored) { }
        return "dev";
    }

    private static void printHelp(String version, PrintStream out) {
        out.println("Worldline " + version + " -- deterministic Minecraft verification oracle");
        out.println();
        out.println("Usage:");
        out.println("  worldline --version");
        out.println("  worldline --help");
        out.println("  worldline runtime prepare <b173-client|stationapi|modloader-forge|b173-server-lifecycle>");
        out.println("  worldline test run <args...>");
        out.println("  worldline playtest <args...>");
        out.println("  worldline verify-install <args...>");
        out.println("  worldline replay <args...> | trace <args...> | mapping <args...>");
    }

    private static String sha256Hex(byte[] bytes) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) return;
        try (var s = Files.list(dir)) {
            for (Path c : s.toList()) {
                if (Files.isDirectory(c)) deleteTree(c);
                else Files.delete(c);
            }
        }
        Files.delete(dir);
    }
}
