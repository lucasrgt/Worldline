import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Re-decompiles and recompiles local/workspaces/b1.7.3 using the hash-pinned patched decompiler. */
public final class WorkspaceBootstrap {
    private static final String WORKSPACE = "local/workspaces/b1.7.3";
    private final Path root = Paths.get("").toAbsolutePath().normalize();

    public static void main(String[] arguments) {
        String target = arguments.length == 0 ? "all" : arguments.length == 1 ? arguments[0] : "";
        if (!List.of("all", "client", "server").contains(target)) {
            System.err.println("usage: java toolchains/WorkspaceBootstrap.java [all|client|server]");
            System.exit(2);
        }
        try {
            new WorkspaceBootstrap().execute(target);
        } catch (Exception error) {
            System.err.println("workspace bootstrap failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private void execute(String target) throws Exception {
        Path fernflowerJar = verifyPatchedFernflower();
        Path retroMcpJar = verifyRetroMcp();
        Path clientOfficial = verifyOfficialArtifact("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties");
        Path serverOfficial = verifyOfficialArtifact("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties");
        Path workspace = root.resolve(WORKSPACE).normalize();
        Path localWorkspaces = root.resolve("local/workspaces").normalize();
        require(workspace.startsWith(localWorkspaces) && Files.isDirectory(workspace),
                "RetroMCP workspace directory is absent: " + workspace);
        require(Files.isRegularFile(workspace.resolve("conf/mappings.tiny"))
                && Files.isRegularFile(workspace.resolve("conf/version.json")),
                "RetroMCP workspace lacks conf/mappings.tiny or conf/version.json");
        syncJar(clientOfficial, workspace.resolve("jars/minecraft.jar"),
                load("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties"));
        syncJar(serverOfficial, workspace.resolve("jars/minecraft_server.jar"),
                load("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"));
        pinWorkingDirectory(workspace.resolve("options.cfg"), workspace);
        List<String> sides = "all".equals(target) ? List.of("client", "server") : List.of(target);
        String classpath = fernflowerJar + File.pathSeparator + retroMcpJar;
        for (String side : sides) {
            runDecompile(workspace, classpath, side);
            Path checkClass = workspace.resolve("client".equals(side)
                    ? "minecraft/bin/net/minecraft/src/AxisAlignedBB.class"
                    : "minecraft_server/bin/net/minecraft/src/AxisAlignedBB.class");
            require(Files.isRegularFile(checkClass), "missing recompiled class after " + side + ": " + checkClass);
        }
        System.out.println("RetroMCP workspace ready: " + root.relativize(workspace)
                + " (" + String.join(", ", sides) + ")");
        System.out.println("  decompiler: " + root.relativize(fernflowerJar)
                + " (sha256=" + digestFile(fernflowerJar, "SHA-256") + ")");
    }

    private Path verifyPatchedFernflower() throws Exception {
        Properties ff = load("toolchains/artifacts/fernflower.properties");
        String[] paths = required(ff, "patch.path").split(","), hashes = required(ff, "patch.sha256").split(",");
        require(paths.length == hashes.length, "patch.path and patch.sha256 differ in length");
        for (int i = 0; i < paths.length; i++) {
            Path patch = root.resolve(paths[i].trim()).normalize();
            require(patch.startsWith(root) && Files.isRegularFile(patch), "missing patch: " + patch);
            require(digestFile(patch, "SHA-256").equals(hashes[i].trim()),
                    "Fernflower patch SHA-256 mismatch: " + paths[i].trim());
        }
        Path base = localPath(ff, "local.path");
        Path jar = base.resolve(required(ff, "artifact.path")).normalize();
        require(jar.startsWith(base) && Files.isRegularFile(jar),
                "patched Fernflower JAR is absent; run java toolchains/FernflowerBuild.java");
        long expectedBytes = Long.parseLong(required(ff, "expected.bytes"));
        String expectedSha = required(ff, "expected.sha256");
        long actualBytes = Files.size(jar);
        String actualSha = digestFile(jar, "SHA-256");
        require(actualBytes == expectedBytes && actualSha.equals(expectedSha),
                "patched Fernflower JAR hash mismatch: bytes=" + actualBytes + " sha256=" + actualSha
                + " (expected bytes=" + expectedBytes + " sha256=" + expectedSha + ")");
        return jar;
    }

    private Path verifyRetroMcp() throws Exception {
        Properties mcp = load("toolchains/artifacts/retromcp.properties");
        Path checkout = localPath(mcp, "local.path");
        require(Files.isDirectory(checkout.resolve(".git")), "RetroMCP checkout is absent: " + checkout);
        String origin = capture(root, "git", "-C", checkout.toString(), "remote", "get-url", "origin").trim();
        String head = capture(root, "git", "-C", checkout.toString(), "rev-parse", "HEAD").trim();
        String status = capture(root, "git", "-C", checkout.toString(), "status", "--porcelain").trim();
        require(required(mcp, "repository").equals(origin) && required(mcp, "revision").equals(head)
                && status.isEmpty(), "RetroMCP checkout does not match its pinned clean revision");
        Path jar = checkout.resolve(required(mcp, "artifact.path")).normalize();
        require(jar.startsWith(checkout) && Files.isRegularFile(jar) && Files.size(jar) > 0,
                "RetroMCP CLI JAR is absent; run java toolchains/Bootstrap.java retromcp");
        return jar;
    }

    private Path verifyOfficialArtifact(String descriptorPath) throws Exception {
        Properties props = load(descriptorPath);
        Path jar = localPath(props, "local.path");
        require(Files.isRegularFile(jar), "official artifact absent: " + jar);
        require(Files.size(jar) == Long.parseLong(required(props, "expected.bytes"))
                && digestFile(jar, "SHA-1").equals(required(props, "expected.sha1"))
                && digestFile(jar, "SHA-256").equals(required(props, "expected.sha256")),
                "official artifact hash mismatch: " + required(props, "id"));
        return jar;
    }

    private void syncJar(Path official, Path target, Properties props) throws Exception {
        Files.createDirectories(target.getParent());
        if (!Files.isRegularFile(target)) Files.copy(official, target, StandardCopyOption.REPLACE_EXISTING);
        require(Files.size(target) == Long.parseLong(required(props, "expected.bytes"))
                && digestFile(target, "SHA-256").equals(required(props, "expected.sha256")),
                "workspace JAR does not match official descriptor: " + target);
    }

    private void pinWorkingDirectory(Path optionsCfg, Path workspace) throws IOException {
        require(Files.isRegularFile(optionsCfg), "missing RetroMCP options.cfg: " + optionsCfg);
        List<String> lines = new ArrayList<>(Files.readAllLines(optionsCfg, StandardCharsets.UTF_8));
        String expected = "workingDir=" + workspace.toAbsolutePath().normalize().toString().replace('\\', '/') + "/.";
        int found = 0;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("workingDir=")) { lines.set(i, expected); found++; }
        }
        require(found == 1, "expected exactly one workingDir= entry in " + optionsCfg);
        Files.write(optionsCfg, (String.join("\n", lines) + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private void runDecompile(Path workspace, String classpath, String side) throws Exception {
        Path logs = root.resolve(".worldline/reports/workspace-bootstrap");
        Files.createDirectories(logs);
        Path log = logs.resolve(side + "-decompile.log");
        ProcessBuilder builder = new ProcessBuilder(
                javaTool("java"), "-Djava.awt.headless=true", "-Xmx1g",
                "-cp", classpath, "org.mcphackers.mcp.main.MainCLI", "decompile", side)
                .directory(workspace.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile());
        builder.environment().remove("DISPLAY");
        builder.environment().remove("WAYLAND_DISPLAY");
        builder.environment().remove("XAUTHORITY");
        Process process = builder.start();
        process.getOutputStream().close();
        require(process.waitFor(300, TimeUnit.SECONDS), "RetroMCP decompile timed out for " + side);
        String output = Files.readString(log, StandardCharsets.ISO_8859_1);
        require(process.exitValue() == 0 && !output.contains("[ERROR]")
                && (output.contains("Finished successfully!") || output.contains("Finished with warnings!")),
                "RetroMCP decompile failed for " + side + "; see " + log);
        System.out.println("  re-decompiled and recompiled " + side + " (log: " + root.relativize(log) + ")");
    }

    private Properties load(String relative) throws IOException {
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(root.resolve(relative), StandardCharsets.UTF_8)) {
            props.load(reader);
        }
        return props;
    }

    private Path localPath(Properties props, String key) {
        Path local = root.resolve("local").normalize(), path = root.resolve(required(props, key)).normalize();
        require(path.startsWith(local) && !path.equals(local), key + " must be inside local/");
        return path;
    }

    private static String required(Properties props, String key) {
        String value = props.getProperty(key);
        require(value != null && !value.trim().isEmpty(), "missing property: " + key);
        return value.trim();
    }

    private static String digestFile(Path path, String algorithm) throws Exception {
        MessageDigest digest = MessageDigest.getInstance(algorithm);
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[8192];
            for (int count; (count = in.read(buffer)) >= 0; ) digest.update(buffer, 0, count);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static String capture(Path directory, String... command) throws Exception {
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true);
        builder.environment().keySet().removeIf(key -> key.startsWith("GIT_"));
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor() == 0, command[0] + " failed\n" + output);
        return output;
    }

    private static String javaTool(String name) {
        boolean win = System.getProperty("os.name", "").toLowerCase().contains("win");
        return Path.of(System.getProperty("java.home"), "bin", name + (win ? ".exe" : "")).toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
