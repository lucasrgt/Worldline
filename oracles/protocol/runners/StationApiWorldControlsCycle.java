import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Qualifies the SPI-discovered TestKit provider against two fresh headless local StationAPI runs. */
public final class StationApiWorldControlsCycle {
    private static final String ID = "b173-stationapi-world-controls-cycle";
    private static final String SIGNAL = "provider=stationapi-b1.7.3,profile=local-world,sessions=2,"
            + "testkit=2-pass,atoms=3,isolation=fresh-client+world,profiler=2-sealed-wlpr";
    private static final String GRADLE_REL =
            "local/toolchains/gradle-9.5.1/gradle-9.5.1/bin/gradle";
    private final Path root = Paths.get("").toAbsolutePath().normalize();
    private final Path smoke = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(ID);
    private final Path scenario = root.resolve("oracles/protocol/scenarios").resolve(ID);
    private final Path build = root.resolve(".worldline/smokes").resolve(ID);
    private final Properties descriptor = new Properties(), serverArtifact = new Properties();
    private final Properties clientArtifact = new Properties(), probeArtifact = new Properties();

    public static void main(String[] arguments) {
        if (!Arrays.equals(arguments, new String[] {ID})) {
            System.err.println("usage: StationApiWorldControlsCycle " + ID);
            System.exit(2);
        }
        try { new StationApiWorldControlsCycle().execute(); }
        catch (Exception error) {
            System.err.println("StationAPI world controls TestKit driver failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private void execute() throws Exception {
        SmokeSupport.load(smoke.resolve("smoke.properties"), descriptor);
        SmokeSupport.load(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"), serverArtifact);
        SmokeSupport.load(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties"), clientArtifact);
        SmokeSupport.require(ID.equals(SmokeSupport.value(descriptor, "id")), "descriptor id drift");
        Path server = root.resolve(SmokeSupport.value(serverArtifact, "local.path")).normalize();
        SmokeSupport.verifyArtifact(server, serverArtifact);
        Path client = root.resolve(SmokeSupport.value(clientArtifact, "local.path")).normalize();
        SmokeSupport.verifyArtifact(client, clientArtifact);
        SmokeSupport.require(SmokeSupport.value(descriptor, "server.jar.sha256")
                .equals(SmokeSupport.value(serverArtifact, "expected.sha256")), "server pin drift");
        SmokeSupport.require(SmokeSupport.value(descriptor, "client.jar.sha256")
                .equals(SmokeSupport.value(clientArtifact, "expected.sha256")), "client pin drift");
        Path project = root.resolve(SmokeSupport.value(descriptor, "stationapi.path")).normalize();
        verifyProbeProject(project);
        String agentInfo = buildHeadlessAgent();
        SmokeSupport.recreate(root, build);
        Path classes = SmokeSupport.product(root, "api").getParent();
        Path adapter = build.resolve("adapter-classes"), specs = build.resolve("spec-classes");
        Files.createDirectories(adapter);
        Files.createDirectories(specs);
        List<Path> testApi = Arrays.asList(classes.resolve("api"), classes.resolve("testmodel"),
                classes.resolve("testapi"));
        compile(adapter, "21", testApi,
                root.resolve("loaders/stationapi/adapter/src/main/java"));
        Path service = adapter.resolve("META-INF/services/org.lazuria.playtest.TestRuntimeProvider");
        Files.createDirectories(service.getParent());
        Files.writeString(service, "worldline.stationapi.StationApiTestRuntimeProvider\n",
                StandardCharsets.UTF_8);
        List<Path> specApi = new ArrayList<Path>(testApi);
        specApi.add(adapter);
        specApi.add(classes.resolve("testkit"));
        compile(specs, "8", specApi, root.resolve("loaders/stationapi/adapter/src/test/java"));
        specApi.add(specs);
        compile(specs, "8", specApi, scenario.resolve("spec-src"));
        String output = runTestKit(project, agentInfo, server, client, classes, adapter, specs);
        verifyOutput(output);
        verifyProfilerArtifacts();
        verifyProbeProject(project);
        List<String> observations = output.lines()
                .filter(line -> line.startsWith("WORLDLINE_STATIONAPI_CONTROLS="))
                .map(line -> line.substring("WORLDLINE_STATIONAPI_CONTROLS=".length())).toList();
        SmokeSupport.require(observations.size() == 2 && observations.get(0).equals(observations.get(1)),
                "StationAPI control replicas differ");
        Files.writeString(build.resolve("evidence.txt"), observations.get(0) + "\n",
                StandardCharsets.UTF_8);
        String signature = SmokeSupport.digest(build.resolve("evidence.txt"), "SHA-256");
        SmokeSupport.require(SIGNAL.equals(SmokeSupport.value(descriptor, "expected.signal")),
                "control signal drift");
        SmokeSupport.require(signature.equals(SmokeSupport.value(descriptor, "expected.signature")),
                "control signature drift: " + signature);
        System.out.println("StationAPI world controls TestKit driver passed");
        System.out.println("  signal: " + SIGNAL);
        System.out.println("  signature: " + signature);
    }

    private String runTestKit(Path project, String agentInfo, Path server, Path client,
            Path classes, Path adapter, Path specs) throws Exception {
        Path gradle = root.resolve(GRADLE_REL).normalize();
        SmokeSupport.require(Files.isExecutable(gradle), "missing pinned Gradle 9.5.1");
        List<Path> runtime = new ArrayList<Path>();
        runtime.add(specs);
        runtime.add(adapter);
        runtime.add(classes.resolve("optimization"));
        runtime.add(classes.resolve("api"));
        runtime.add(classes.resolve("invariants"));
        runtime.add(classes.resolve("semantics"));
        runtime.add(classes.resolve("trace"));
        runtime.add(classes.resolve("kernel"));
        runtime.add(classes.resolve("reproduction"));
        runtime.add(classes.resolve("mods"));
        runtime.add(classes.resolve("analysis"));
        runtime.add(classes.resolve("modtest"));
        runtime.add(classes.resolve("minimization"));
        runtime.add(classes.resolve("testmodel"));
        runtime.add(classes.resolve("testapi"));
        runtime.add(classes.resolve("testkit"));
        runtime.add(classes.resolve("cli"));
        List<String> command = new ArrayList<String>(Arrays.asList(javaTool(), "-Xmx1g",
                "-Dworldline.stationapi.localWorld=true",
                "-Dworldline.stationapi.project=" + project,
                "-Dworldline.stationapi.gradle=" + gradle,
                "-Dworldline.stationapi.gradleCache="
                        + root.resolve(".worldline/probes/stationapi-gradle-cache"),
                "-Dworldline.stationapi.gradleBuild=" + build.resolve("gradle-build"),
                "-Dworldline.stationapi.init=" + scenario.resolve("stationapi-driver.init.gradle"),
                "-Dworldline.stationapi.serverJar=" + server,
                "-Dworldline.stationapi.clientJar=" + client,
                "-Dworldline.stationapi.clientSha256="
                        + SmokeSupport.value(descriptor, "client.jar.sha256"),
                "-Dworldline.stationapi.glLib=" + field(agentInfo, "nativeLib"),
                "-Dworldline.stationapi.bootstrapJar=" + field(agentInfo, "bootstrapJar"),
                "-Dworldline.stationapi.agentJar=" + field(agentInfo, "agentJar"),
                "-Dworldline.stationapi.glClasses=" + field(agentInfo, "glClassesDir"),
                "-Dworldline.stationapi.timeoutSeconds="
                        + SmokeSupport.value(descriptor, "session.timeout.seconds"),
                "-classpath", join(runtime), "worldline.cli.WorldlineCli", "test", "run",
                specs.toString(), "worldline.stationapi.test.StationApiWorldControlSpec",
                "--provider=stationapi-b1.7.3", "--world=" + build.resolve("worlds"),
                "--artifacts=" + build.resolve("results"), "--snapshots=" + build.resolve("snapshots"),
                "--runtime-lock=" + build.resolve("testkit-runtime.lock"), "--reporter=agent",
                "--timeout=600000"));
        return capture(command, Integer.parseInt(SmokeSupport.value(descriptor, "timeout.seconds")));
    }

    private void verifyOutput(String output) {
        SmokeSupport.require(output.contains("WORLDLINE_TEST=PASS") && output.contains("tests=2"),
                "StationAPI TestKit cases did not pass\n" + output);
        for (String id : Arrays.asList("s01", "s02")) {
            SmokeSupport.require(count(output, "WORLDLINE_STATIONAPI_SESSION_OPEN=" + id) == 1,
                    "missing fresh StationAPI session " + id);
            SmokeSupport.require(count(output, "WORLDLINE_STATIONAPI_HEADLESS_PROOF session=" + id
                    + " display_created=0 env_display=unset env_wayland=unset awt_headless=1"
                    + " x11_wayland_sockets=0 inline_reload=PASS probe=worldline@1.0.0") == 1,
                    "missing headless inline-reload proof for session " + id);
        }
        SmokeSupport.require(count(output, "WORLDLINE_STATIONAPI_SESSION_CLOSE=CLOSED") == 2,
                "StationAPI sessions were not both closed");
    }

    private void verifyProfilerArtifacts() throws Exception {
        for (String id : Arrays.asList("s01", "s02")) {
            Path artifact = build.resolve("profiler-" + id + ".wlpr");
            SmokeSupport.require(Files.isRegularFile(artifact) && Files.size(artifact) > 64L,
                    "missing StationAPI profiler artifact: " + artifact);
            String inspection = SmokeSupport.capture(root, Arrays.asList(javaTool(),
                    root.resolve("oracles/harness/replay/Replay.java").toString(), "profiler", "inspect",
                    artifact.toString()));
            SmokeSupport.require(inspection.contains("WORLDLINE_PROFILER_INSPECT=PASS"),
                    "invalid StationAPI profiler artifact: " + artifact);
        }
    }

    private void verifyProbeProject(Path project) throws Exception {
        SmokeSupport.require(Files.isRegularFile(project.resolve("build.gradle")),
                "first-party StationAPI probe build.gradle absent");
        SmokeSupport.require(Files.isRegularFile(project.resolve("settings.gradle")),
                "first-party StationAPI probe settings.gradle absent");
        SmokeSupport.require(Files.notExists(project.resolve("run")),
                "unexpected untracked run directory inside probe project");
        Path probeDesc = root.resolve(SmokeSupport.value(descriptor, "stationapi.probe.descriptor"));
        SmokeSupport.load(probeDesc, probeArtifact);
        String expectedSha = SmokeSupport.value(descriptor, "stationapi.probe.sha256");
        SmokeSupport.require(expectedSha.equals(SmokeSupport.value(probeArtifact, "expected.sha256")),
                "StationAPI probe descriptor SHA-256 drift");
        Path bucket = root.resolve("local/mods").resolve(expectedSha);
        Path probeJar = bucket.resolve("worldline-probe-stationapi-1.0.0.jar");
        SmokeSupport.require(Files.isRegularFile(probeJar), "missing probe JAR: " + probeJar);
        long expectedBytes = Long.parseLong(SmokeSupport.value(probeArtifact, "expected.bytes"));
        SmokeSupport.require(Files.size(probeJar) == expectedBytes, "probe JAR byte size drift");
        SmokeSupport.require(expectedSha.equals(SmokeSupport.digest(probeJar, "SHA-256")),
                "probe JAR SHA-256 drift");
    }

    private String buildHeadlessAgent() throws Exception {
        return SmokeSupport.capture(root, Arrays.asList(javaTool(), "-Xmx512m",
                root.resolve("loaders/stationapi/headless/StationApiAgentBuilder.java").toString(),
                root.toString()));
    }

    private static String field(String text, String key) {
        String prefix = key + "=";
        for (String line : text.split("\\R")) {
            if (line.startsWith(prefix)) return line.substring(prefix.length()).trim();
        }
        throw new IllegalStateException("missing StationApiAgentBuilder field " + key);
    }

    private void compile(Path output, String release, List<Path> classpath, Path source)
            throws Exception {
        List<String> command = new ArrayList<String>(Arrays.asList("javac", "-encoding", "UTF-8",
                "--release", release, "-Xlint:all,-options", "-Werror", "-classpath", join(classpath),
                "-d", output.toString()));
        List<String> sources = SmokeSupport.javaFiles(source);
        SmokeSupport.require(!sources.isEmpty(), "no Java sources under " + source);
        command.addAll(sources);
        SmokeSupport.capture(root, command);
    }

    private String capture(List<String> command, int seconds) throws Exception {
        Path log = build.resolve("testkit.log");
        ProcessBuilder pb = new ProcessBuilder(command).directory(root.toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile());
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process process = pb.start();
        if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
            process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
                    .forEach(ProcessHandle::destroyForcibly);
            process.destroyForcibly();
            throw new IllegalStateException("TestKit command timed out; log=" + log);
        }
        String output = Files.readString(log, StandardCharsets.UTF_8);
        System.out.print(output);
        SmokeSupport.require(process.exitValue() == 0, "TestKit command failed; log=" + log);
        return output;
    }

    private String join(List<Path> paths) {
        List<String> values = new ArrayList<String>();
        for (Path path : paths) {
            SmokeSupport.require(Files.exists(path), "missing " + path);
            values.add(path.toString());
        }
        return String.join(File.pathSeparator, values);
    }
    private static int count(String text, String needle) {
        int count = 0, offset = 0;
        while ((offset = text.indexOf(needle, offset)) >= 0) {
            count++;
            offset += needle.length();
        }
        return count;
    }
    private static String javaTool() {
        return Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name", "").startsWith("Windows") ? "java.exe" : "java").toString();
    }
}
