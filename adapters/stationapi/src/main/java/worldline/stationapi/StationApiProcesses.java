package worldline.stationapi;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Owns one fresh official server and one fresh headless StationAPI client process tree. */
final class StationApiProcesses implements AutoCloseable {
    private static final String NO_WINDOW_PROOF =
            "WORLDLINE_STATIONAPI_NO_WINDOW display_created=0 env_display=unset"
            + " env_wayland=unset awt_headless=1 x11_wayland_sockets=0";
    private final StationApiSettings settings;
    private final StationApiProcess server, client;
    private final String session;
    private boolean closed;

    private StationApiProcesses(StationApiSettings settings, StationApiProcess server,
            StationApiProcess client, String session) {
        this.settings = settings; this.server = server; this.client = client; this.session = session;
    }

    static StationApiProcesses start(StationApiSettings settings, Path root, long seed,
            String session, String username, int controlPort) throws Exception {
        require(Files.notExists(root) || empty(root), "StationAPI session directory is not fresh");
        Files.createDirectories(root);
        Files.createDirectories(settings.gradleCache);
        Files.createDirectories(settings.gradleBuild);
        int serverPort = freePort(); Path serverRoot = root.resolve("server");
        Files.createDirectories(serverRoot);
        Files.copy(settings.serverJar, serverRoot.resolve("server.jar"),
                StandardCopyOption.REPLACE_EXISTING);
        String properties = "server-port=" + serverPort + "\nserver-ip=127.0.0.1\n"
                + "online-mode=false\nlevel-seed=" + seed + "\nlevel-name=world\n"
                + "spawn-monsters=false\nspawn-animals=false\npvp=false\nview-distance=3\n";
        Files.writeString(serverRoot.resolve("server.properties"), properties,
                StandardCharsets.ISO_8859_1);
        StationApiProcess server = null, client = null;
        try {
            if (!settings.localWorld) {
                server = StationApiProcess.start(serverRoot, root.resolve("server.log"),
                        Arrays.asList(javaTool(), "-Xms64m", "-Xmx256m", "-jar", "server.jar", "nogui"));
                server.awaitText("Done (", settings.timeoutSeconds);
            }
            Path clientRun = root.resolve("client-run");
            Files.createDirectories(clientRun);
            List<String> command = new ArrayList<String>(Arrays.asList(
                    settings.gradle.toString(), "--no-daemon", "--max-workers=1",
                    "--project-dir", settings.project.toString(),
                    "--project-cache-dir", settings.gradleCache.toString(),
                    "--init-script", settings.initScript.toString(),
                    "-PworldlineBuildDir=" + settings.gradleBuild,
                    "-PworldlineRunDir=" + clientRun,
                    "-PworldlineGlLib=" + settings.glLib,
                    "-PworldlineBootstrapJar=" + settings.bootstrapJar,
                    "-PworldlineAgentJar=" + settings.agentJar,
                    "-PworldlineGlClasses=" + settings.glClasses,
                    "-PworldlineDriverRoot=" + settings.initScript.getParent(),
                    "-PworldlineClientJar=" + settings.clientJar,
                    "-PworldlineClientSha256=" + settings.clientSha256,
                    "-PworldlineControlPort=" + controlPort,
                    "-PworldlineServerPort=" + serverPort,
                    "-PworldlineUsername=" + username,
                    "-PworldlineSession=" + session,
                    "-PworldlineWorldPath=" + root.resolve("client-world"),
                    "-PworldlineSeed=" + seed,
                    "runClient"));
            client = StationApiProcess.start(clientRun, root.resolve("client.log"), command);
            return new StationApiProcesses(settings, server, client, session);
        } catch (Exception error) {
            if (client != null) client.close(); if (server != null) server.close(); throw error;
        }
    }

    void verifyClientAlive() throws IOException { client.requireAlive(); }

    void verifyClientStarted() throws Exception {
        client.awaitText("[WorldlineStationAPI] connect", settings.timeoutSeconds);
        String log = client.text();
        require(log.contains(NO_WINDOW_PROOF), "missing headless no-window proof in client log");
        require(log.contains("WORLDLINE_STATIONAPI_INLINE_RELOAD status=PASS")
                && log.contains("off_thread_tasks=0") && log.contains("worker_threads=0"),
                "missing inline reload proof in client log");
        require(log.contains("WORLDLINE_STATIONAPI_PROBE_REGISTERED mod=worldline version=1.0.0"),
                "missing first-party StationAPI probe registration in client log");
        System.out.println("WORLDLINE_STATIONAPI_HEADLESS_PROOF session=" + session
                + " display_created=0 env_display=unset env_wayland=unset awt_headless=1"
                + " x11_wayland_sockets=0 inline_reload=PASS probe=worldline@1.0.0");
    }

    @Override public void close() {
        if (closed) return; closed = true; Throwable failure = null;
        try { client.awaitExit(60, "StationAPI client"); }
        catch (Throwable error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            failure = error; client.close();
        }
        try { if (server != null) { server.write("save-all\nstop"); server.awaitExit(45, "official server"); } }
        catch (Throwable error) {
            if (error instanceof InterruptedException) Thread.currentThread().interrupt();
            if (failure == null) failure = error; else failure.addSuppressed(error); server.close();
        }
        if (failure instanceof Error) throw (Error) failure;
        if (failure != null) throw new IllegalStateException("StationAPI process cleanup failed", failure);
    }

    private static boolean empty(Path root) throws IOException {
        try (java.util.stream.Stream<Path> paths = Files.list(root)) { return !paths.findAny().isPresent(); }
    }
    private static int freePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) { return socket.getLocalPort(); }
    }
    private static String javaTool() {
        return Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java").toString();
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
