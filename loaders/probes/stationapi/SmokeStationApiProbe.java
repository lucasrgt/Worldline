import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/** Runs a headless Babric/Fabric + StationAPI dedicated server load smoke check. */
public final class SmokeStationApiProbe {
    private static final String GRADLE_VERSION = "9.5.1";
    private final Path root;

    private SmokeStationApiProbe(Path root) {
        this.root = root;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 0) {
            System.err.println("usage: java loaders/probes/stationapi/SmokeStationApiProbe.java");
            System.exit(2);
        }
        new SmokeStationApiProbe(Paths.get("").toAbsolutePath().normalize()).execute();
    }

    private void execute() throws Exception {
        Path gradleBin = root.resolve("local/toolchains/gradle-" + GRADLE_VERSION
                + "/gradle-" + GRADLE_VERSION + "/bin/gradle");
        require(Files.isExecutable(gradleBin),
                "missing pinned Gradle " + GRADLE_VERSION + "; run BuildStationApiProbe first");
        Path runDir = root.resolve(".worldline/probes/smoke-stationapi-server");
        Path buildDir = root.resolve(".worldline/probes/stationapi-smoke-build");
        Path cacheDir = root.resolve(".worldline/probes/stationapi-gradle-cache");
        deleteTree(runDir);
        Files.createDirectories(runDir);
        Files.createDirectories(buildDir);
        Files.createDirectories(cacheDir);
        int port = freePort();
        String props = "server-ip=127.0.0.1\nserver-port=" + port + "\nonline-mode=false\n"
                + "level-name=world\nlevel-seed=42\nallow-nether=false\nspawn-monsters=false\n"
                + "spawn-animals=false\npvp=false\nview-distance=3\n";
        Files.writeString(runDir.resolve("server.properties"), props, StandardCharsets.ISO_8859_1);
        List<String> command = new ArrayList<>();
        command.add(gradleBin.toString());
        command.add("--no-daemon");
        command.add("--max-workers=1");
        command.add("--project-dir");
        command.add(root.resolve("loaders/probes/stationapi").toString());
        command.add("--project-cache-dir");
        command.add(cacheDir.toString());
        command.add("-PworldlineBuildDir=" + buildDir);
        command.add("-PworldlineRunDir=" + runDir);
        command.add("runServer");
        ProcessBuilder pb = new ProcessBuilder(command)
                .directory(root.toFile()).redirectErrorStream(true);
        pb.environment().put("JAVA_HOME", System.getProperty("java.home"));
        pb.environment().put("GRADLE_OPTS", "-Xmx1g");
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        Process process = pb.start();
        StringBuilder log = new StringBuilder();
        boolean done = false;
        boolean registered = false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(180);
            String line;
            while ((line = reader.readLine()) != null) {
                log.append(line).append('\n');
                if (line.contains("WORLDLINE_STATIONAPI_PROBE_REGISTERED")) {
                    registered = true;
                }
                if (!done && line.contains("Done (")) {
                    done = true;
                    OutputStream stdin = process.getOutputStream();
                    stdin.write("stop\n".getBytes(StandardCharsets.UTF_8));
                    stdin.flush();
                }
                if (System.nanoTime() > deadline) {
                    destroyTree(process);
                    throw new IllegalStateException("StationAPI server smoke timed out:\n" + log);
                }
            }
        }
        boolean exited = process.waitFor(45, TimeUnit.SECONDS);
        if (!exited) {
            destroyTree(process);
            throw new IllegalStateException("StationAPI server failed to exit after stop:\n" + log);
        }
        String output = log.toString();
        System.out.println("=== STATIONAPI SERVER HEADLESS SMOKE ===");
        System.out.print(output);
        require(registered, "missing StationAPI probe registration marker");
        require(done, "missing StationAPI server Done marker");
        require(process.exitValue() == 0, "StationAPI server exited with " + process.exitValue());
        System.out.println("SMOKE_STATIONAPI_SERVER=PASS");
    }

    private static void destroyTree(Process process) {
        process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
                .forEach(ProcessHandle::destroyForcibly);
        process.destroyForcibly();
    }

    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static void deleteTree(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> stream = Files.walk(dir)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }
}
