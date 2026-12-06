import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** Runs headless real-loader load checks for the b1.7.3 ModLoaderMP probe JARs. */
public final class SmokeModLoaderProbe {
    private static final String MODLOADER_SHA =
            "78bc1107a2ae78334d1086c7f372601c141b53345f23ce73931ef318df5cf83e";
    private static final String MLMP_CLIENT_SHA =
            "69dc20ce6cb578e0101471ea9a4e270a45f7f771cc46fcbab993bef7e9da4e23";
    private static final String MLMP_SERVER_SHA =
            "238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8";
    private static final String LWJGL_REL = "local/workspaces/b1.7.3/libraries/org/lwjgl/lwjgl/"
            + "lwjgl/2.9.4-nightly-20150209/lwjgl-2.9.4-nightly-20150209.jar";

    private final Path root;
    private final Path jre8Java;

    private SmokeModLoaderProbe(Path root) {
        this.root = root;
        this.jre8Java = root.resolve("local/toolchains/jre8/bin/java");
    }

    public static void main(String[] args) throws Exception {
        String side = "all";
        Path probeDir = null;
        for (int index = 0; index < args.length; index++) {
            if ("--side".equals(args[index]) && index + 1 < args.length) {
                side = args[++index];
            } else if ("--probes-dir".equals(args[index]) && index + 1 < args.length) {
                probeDir = Paths.get(args[++index]).toAbsolutePath().normalize();
            } else {
                System.err.println("usage: java loaders/probes/modloader/SmokeModLoaderProbe.java "
                        + "[--side server|client|all] [--probes-dir DIR]");
                System.exit(2);
            }
        }
        Path root = Paths.get("").toAbsolutePath().normalize();
        if (probeDir == null) {
            probeDir = root.resolve(".worldline/probes/build1");
        }
        SmokeModLoaderProbe smoke = new SmokeModLoaderProbe(root);
        require(Files.isExecutable(smoke.jre8Java),
                "missing Java 8 runtime for legacy ModLoader execution: " + smoke.jre8Java);
        if ("all".equals(side) || "server".equals(side)) {
            smoke.smokeServer(probeDir.resolve("worldline-probe-modloader-server.jar"));
        }
        if ("all".equals(side) || "client".equals(side)) {
            smoke.smokeClient(probeDir.resolve("worldline-probe-modloader-client.jar"));
        }
    }

    private void smokeServer(Path probeJar) throws Exception {
        require(Files.isRegularFile(probeJar), "missing built server probe: " + probeJar);
        Path runDir = root.resolve(".worldline/probes/smoke-modloader-server");
        deleteTree(runDir);
        Files.createDirectories(runDir.resolve("mods"));
        Files.createDirectories(runDir.resolve("config"));
        Path patched = runDir.resolve("patched-server.jar");
        overlayZips(patched, List.of(
                root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"),
                singleArchive(root.resolve("local/mods").resolve(MLMP_SERVER_SHA))));
        Files.copy(root.resolve("loaders/probes/modloader/config/mod_WorldlineProbe.cfg"),
                runDir.resolve("config/mod_WorldlineProbe.cfg"), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(probeJar, runDir.resolve("mods").resolve(probeJar.getFileName()),
                StandardCopyOption.REPLACE_EXISTING);
        String props = "server-ip=127.0.0.1\nserver-port=" + freePort() + "\nonline-mode=false\n"
                + "level-name=world\nlevel-seed=42\nallow-nether=false\nspawn-monsters=false\n"
                + "spawn-animals=false\npvp=false\nview-distance=3\n";
        Files.writeString(runDir.resolve("server.properties"), props, StandardCharsets.ISO_8859_1);
        ProcessBuilder pb = new ProcessBuilder(
                jre8Java.toString(), "-Xms256m", "-Xmx512m", "-cp", patched.toString(),
                "net.minecraft.server.MinecraftServer", "nogui")
                .directory(runDir.toFile()).redirectErrorStream(true);
        unsetDisplay(pb);
        Process process = pb.start();
        StringBuilder log = new StringBuilder();
        boolean done = false;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(120);
            for (String line; (line = reader.readLine()) != null;) {
                log.append(line).append('\n');
                if (!done && line.contains("Done (")) {
                    done = true;
                    OutputStream stdin = process.getOutputStream();
                    stdin.write("stop\n".getBytes(StandardCharsets.UTF_8));
                    stdin.flush();
                }
                if (System.nanoTime() > deadline) {
                    process.destroyForcibly();
                    throw new IllegalStateException("ModLoaderMP server smoke timed out:\n" + log);
                }
            }
        }
        require(process.waitFor(30, TimeUnit.SECONDS), "server failed to exit after stop");
        String output = log.toString();
        System.out.println("=== MODLOADERMP SERVER HEADLESS SMOKE ===");
        System.out.print(output);
        require(done && process.exitValue() == 0, "server smoke failed; exit=" + process.exitValue());
        require(output.contains("WORLDLINE_MODLOADER_PROBE_REGISTERED side=server"),
                "missing server probe registration marker");
        require(output.contains("Mod Loaded: mod_WorldlineProbe"), "missing Mod Loaded line");
        System.out.println("SMOKE_MODLOADER_SERVER=PASS");
    }

    private void smokeClient(Path probeJar) throws Exception {
        require(Files.isRegularFile(probeJar), "missing built client probe: " + probeJar);
        Path runDir = root.resolve(".worldline/probes/smoke-modloader-client");
        deleteTree(runDir);
        Path mcDir = runDir.resolve("home/.minecraft");
        Files.createDirectories(mcDir.resolve("mods"));
        Files.createDirectories(mcDir.resolve("config"));
        Path patched = runDir.resolve("patched-client.jar");
        overlayZips(patched, List.of(
                root.resolve("local/artifacts/minecraft-b1.7.3-client.jar"),
                singleArchive(root.resolve("local/mods").resolve(MODLOADER_SHA)),
                singleArchive(root.resolve("local/mods").resolve(MLMP_CLIENT_SHA))));
        Files.copy(root.resolve("loaders/probes/modloader/config/mod_WorldlineProbe.cfg"),
                mcDir.resolve("config/mod_WorldlineProbe.cfg"), StandardCopyOption.REPLACE_EXISTING);
        Files.copy(probeJar, mcDir.resolve("mods").resolve(probeJar.getFileName()),
                StandardCopyOption.REPLACE_EXISTING);
        Path harnessDir = runDir.resolve("harness");
        Files.createDirectories(harnessDir);
        Path lwjgl = root.resolve(LWJGL_REL);
        require(Files.isRegularFile(lwjgl), "missing local LWJGL library: " + lwjgl);
        compileClientHarness(patched, lwjgl, harnessDir);
        String cp = harnessDir + File.pathSeparator + patched + File.pathSeparator + lwjgl;
        ProcessBuilder pb = new ProcessBuilder(
                jre8Java.toString(), "-Xmx512m", "-Duser.home=" + runDir.resolve("home"),
                "-Djava.awt.headless=true", "-cp", cp, "HeadlessClientBootCheck")
                .directory(runDir.toFile()).redirectErrorStream(true);
        unsetDisplay(pb);
        Process process = pb.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor(60, TimeUnit.SECONDS), "client smoke timed out:\n" + output);
        System.out.println("=== MODLOADERMP CLIENT HEADLESS SMOKE ===");
        System.out.print(output);
        require(process.exitValue() == 0, "client smoke failed; exit=" + process.exitValue());
        require(output.contains("WORLDLINE_MODLOADER_PROBE_REGISTERED side=client"),
                "missing client probe registration marker");
        require(output.contains("WORLDLINE_MODLOADER_PROBE_PACKET_RX side=client packetId=0xE6"),
                "missing client 0xE6 packet receipt marker");
        System.out.println("SMOKE_MODLOADER_CLIENT=PASS");
    }

    private void compileClientHarness(Path patchedClient, Path lwjgl, Path outDir) throws Exception {
        Path src = outDir.resolve("HeadlessClientBootCheck.java");
        String code = "import java.awt.image.BufferedImage; import java.io.File;\n"
                + "import java.util.HashMap; import net.minecraft.client.Minecraft;\n"
                + "public final class HeadlessClientBootCheck {\n"
                + "  static final class C extends Minecraft {\n"
                + "    C() { super(null, null, null, 320, 240, false); }\n"
                + "    public void a(mh e) { throw new RuntimeException(e.b); }\n"
                + "  }\n"
                + "  static final class T extends ji {\n"
                + "    T(kv s) { super(null, s); } public int b(String n) { return 0; }\n"
                + "    public int a(BufferedImage i) { return 0; } public void a() {}\n"
                + "  }\n"
                + "  public static void main(String[] a) throws Exception {\n"
                + "    C c = new C(); c.z = new kv(c, new File(System.getProperty(\"user.home\"),\n"
                + "        \".minecraft\")); c.p = new T(c.z);\n"
                + "    ModLoader.AddAllRenderers(new HashMap()); ModLoaderMp.Init();\n"
                + "    boolean ok = ModLoader.isModLoaded(\"mod_WorldlineProbe\");\n"
                + "    Object b = uu.m[210], i = gm.c[12010];\n"
                + "    System.out.println(\"CLIENT_CHECK loaded=\" + ok + \" block=\"\n"
                + "        + (b == null ? \"null\" : b.getClass().getName()) + \" item=\"\n"
                + "        + (i == null ? \"null\" : i.getClass().getName()));\n"
                + "    if (!ok || b == null || i == null) System.exit(1);\n"
                + "    BaseModMp m = ModLoaderMp.GetModInstance(Class.forName(\"mod_WorldlineProbe\"));\n"
                + "    Packet230ModLoader p = new Packet230ModLoader(); p.modId = m.getId();\n"
                + "    p.packetType = 1; p.dataInt = new int[] { 210, 12010, 110, 1 };\n"
                + "    p.dataString = new String[] { \"worldline:probe_event\", \"smoke\" };\n"
                + "    ModLoaderMp.HandleAllPackets(p);\n"
                + "  }\n}\n";
        Files.writeString(src, code, StandardCharsets.UTF_8);
        String javac = Paths.get(System.getProperty("java.home"), "bin", "javac").toString();
        List<String> cmd = new ArrayList<>(List.of(javac, "--release", "8", "-cp",
                patchedClient + File.pathSeparator + lwjgl, "-d", outDir.toString(), src.toString()));
        try (Stream<Path> s = Files.walk(root.resolve("games/b1.7.3/adapters/client/headless-src"))) {
            s.filter(p -> p.toString().endsWith(".java")).sorted().forEach(p -> cmd.add(p.toString()));
        }
        Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        String log = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(proc.waitFor(60, TimeUnit.SECONDS) && proc.exitValue() == 0,
                "failed to compile client harness:\n" + log);
    }

    private static void overlayZips(Path output, List<Path> inputs) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        for (Path input : inputs) {
            try (InputStream in = Files.newInputStream(input); ZipInputStream zip = new ZipInputStream(in)) {
                for (ZipEntry entry; (entry = zip.getNextEntry()) != null;) {
                    String name = entry.getName().replace('\\', '/');
                    if (!entry.isDirectory() && !name.toUpperCase().startsWith("META-INF/")) {
                        entries.put(name, zip.readAllBytes());
                    }
                }
            }
        }
        try (OutputStream out = Files.newOutputStream(output); ZipOutputStream zip = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> item : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(item.getKey()));
                zip.write(item.getValue());
                zip.closeEntry();
            }
        }
    }

    private static Path singleArchive(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> files = stream.filter(Files::isRegularFile).sorted().toList();
            require(files.size() == 1, "expected 1 archive in " + dir);
            return files.get(0);
        }
    }

    private static void unsetDisplay(ProcessBuilder pb) {
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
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
