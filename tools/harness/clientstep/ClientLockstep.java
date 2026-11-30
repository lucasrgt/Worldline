import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Client lockstep oracle: runs a {@code client-script 1} through the mapped twin (RetroMCP
 * recompiled client) and the official twin (the same driver remapped onto the untouched client
 * JAR), each twice in fresh headless JVMs, and requires four byte-identical
 * {@code client-trace 1} files. See docs/CLIENT_LOCKSTEP.md.
 *
 * <pre>
 * java tools/harness/clientstep/ClientLockstep.java verify              # frozen evidence
 * java tools/harness/clientstep/ClientLockstep.java freeze              # rewrite frozen hashes
 * java tools/harness/clientstep/ClientLockstep.java verify:NAME         # one evidence script
 * java tools/harness/clientstep/ClientLockstep.java freeze:NAME         # refreeze one script
 * java tools/harness/clientstep/ClientLockstep.java NAME                # one evidence script, unchecked
 * java tools/harness/clientstep/ClientLockstep.java generate-SEED[-TICKS] # generated inputs
 * CLIENTSTEP_SCRIPT=PATH java tools/harness/clientstep/ClientLockstep.java run
 * CLIENTSTEP_COVERAGE=1 ...                                             # plus JaCoCo of the client JAR
 * </pre>
 */
public final class ClientLockstep {
  static final String HOME = "tools/harness/clientstep";
  static final String EVIDENCE = HOME + "/evidence";
  private static final String[] TWINS = {"mapped", "official"};
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final String HEADLESS = "CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path out = root.resolve(".worldline/clientstep");
  private final Path workspace = root.resolve("local/workspaces/b1.7.3");
  private final boolean coverage = "1".equals(System.getenv("CLIENTSTEP_COVERAGE"));
  private final List<String> covered = new ArrayList<>();

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 1)
        throw new IllegalArgumentException("usage: ClientLockstep verify|freeze|run|NAME|generate-SEED[-TICKS]");
      new ClientLockstep().execute(arguments[0]);
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(Runtime.version().feature() == 21, "the client lockstep is pinned to JDK 21 (HashMap order)");
    require(Files.isDirectory(root.resolve(HOME)), "run from the Worldline repository root");
    Files.createDirectories(out);
    inputs();
    Path classes = build();
    if (selector.equals("verify") || selector.equals("freeze")) {
      for (Path script : evidenceScripts())
        evidence(classes, script, selector.equals("freeze"));
    } else if (selector.startsWith("verify:") || selector.startsWith("freeze:")) {
      Path script = root.resolve(EVIDENCE).resolve(selector.substring(7) + ".script");
      require(Files.isRegularFile(script), "evidence script not found: " + script);
      evidence(classes, script, selector.startsWith("freeze:"));
    } else {
      Path script;
      if (selector.startsWith("generate-")) {
        String[] parts = selector.split("-");
        require(parts.length == 2 || parts.length == 3, "use generate-SEED or generate-SEED-TICKS");
        String ticks = parts.length == 3 ? parts[2] : "1500";
        script = out.resolve("generated-" + parts[1] + ".script");
        run(List.of(java("java"), "-Xmx1g", "-cp", classes.resolve("launcher").toString(), "ClientstepScripts",
            parts[1], ticks, script.toString(), "mixed", "frames"), 60);
        System.out.println("  generated script: " + root.relativize(script));
      } else if (selector.equals("run")) {
        String path = System.getenv("CLIENTSTEP_SCRIPT");
        require(path != null && !path.isBlank(), "run needs CLIENTSTEP_SCRIPT=PATH");
        script = root.resolve(path).normalize();
      } else {
        script = root.resolve(EVIDENCE).resolve(selector + ".script");
      }
      require(Files.isRegularFile(script), "script not found: " + script);
      String sha = agree(classes, script);
      System.out.println("client lockstep: 4 processes (2 mapped, 2 official), twins MATCH, trace sha256 " + sha);
    }
    if (coverage)
      coverageReport(classes);
  }

  /** Pinned inputs: the official client JAR and the RetroMCP mappings the remap is built from. */
  private void inputs() throws Exception {
    Properties pins = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve("smokes/controlled-client-tick/smoke.properties"))) {
      pins.load(in);
    }
    pin(workspace.resolve("jars/minecraft.jar"), pins.getProperty("client.jar.sha256"));
    pin(workspace.resolve("conf/mappings.tiny"), pins.getProperty("mappings.tiny.sha256"));
    require(Files.isRegularFile(workspace.resolve("minecraft/bin/net/minecraft/client/Minecraft.class")),
        "mapped client classes are missing; run the controlled-client-tick smoke once so RetroMCP recompiles them");
  }

  /** Checks (or with freeze, rewrites) NAME.sha256; "# clientstep: publish-trace" also publishes NAME.trace. */
  private void evidence(Path classes, Path script, boolean freeze) throws Exception {
    String name = stem(script);
    String sha = agree(classes, script);
    Path produced = out.resolve(name + ".trace");
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
    if (freeze) {
      if (publish)
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      System.out.println("  froze " + name + ": " + sha);
      return;
    }
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    require(expected.equals(sha), name + " diverged from its frozen sha256 " + expected + ": " + sha);
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + root.relativize(trace) + " differs from the run");
    System.out.println("  " + name + ": 4 processes, twins MATCH, frozen sha256 " + sha + " ("
        + Files.readAllLines(produced).size() + " lines)");
  }

  /**
   * Runs both twins twice and returns the single agreed trace hash. At most two game JVMs run at
   * once (the two runs of one twin), so a host never holds more than two 1 GB heaps for this. The
   * agreed trace is kept as NAME.trace; the per-process traces and run directories are deleted
   * once they have been compared.
   */
  private String agree(Path classes, Path script) throws Exception {
    String name = stem(script);
    List<Path> traces = new ArrayList<>(), directories = new ArrayList<>();
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<>();
      for (int run = 1; run <= 2; run++) {
        Path directory = out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(directory))
          delete(directory);
        Files.createDirectories(directory);
        directories.add(directory);
        Path trace = out.resolve(name + "-" + twin + "-" + run + ".trace");
        Files.deleteIfExists(trace);
        traces.add(trace);
        boolean agent = coverage && twin.equals("official") && run == 1;
        pair.add(launch(classes, twin, script, trace, directory, agent ? name : null));
      }
      for (int index = 0; index < 2; index++) {
        Process process = pair.get(index);
        Path log = log(traces.get(traces.size() - 2 + index));
        if (!process.waitFor(3600, TimeUnit.SECONDS)) {
          pair.forEach(Process::destroyForcibly);
          throw new IllegalStateException("client twin timed out: " + log);
        }
        require(process.exitValue() == 0, "client twin failed: " + tail(log));
        String output = Files.readString(log, StandardCharsets.UTF_8);
        require(output.contains(HEADLESS), "headless proof is absent from " + log);
        String source = twin.equals("mapped") ? "/minecraft/bin/net/minecraft/client/Minecraft.class"
            : "/jars/minecraft.jar!/net/minecraft/client/Minecraft.class";
        require(output.contains("CLIENTSTEP_CLIENT_SOURCE=") && output.replace('\\', '/').contains(source),
            "wrong Minecraft class source in " + log);
      }
    }
    for (Path trace : traces)
      require(Files.mismatch(traces.get(0), trace) == -1, "client traces differ: " + traces.get(0)
          + " vs " + trace + " (first line " + firstDifference(traces.get(0), trace) + ")");
    if (coverage)
      covered.add(name);
    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(traces.get(0))));
    Files.move(traces.get(0), out.resolve(name + ".trace"), StandardCopyOption.REPLACE_EXISTING);
    for (Path trace : traces) {
      Files.deleteIfExists(trace);
      Files.deleteIfExists(log(trace));
    }
    for (Path directory : directories)
      delete(directory);
    return sha;
  }

  /**
   * One headless twin JVM: java.awt.headless, no DISPLAY/WAYLAND_DISPLAY/XAUTHORITY in its
   * environment, and a class path that holds no LWJGL, JInput or audio library, only the
   * driver, the Worldline LWJGL stand-ins and the client classes.
   */
  private Process launch(Path classes, String twin, Path script, Path trace, Path directory, String agent)
      throws IOException {
    String sep = java.io.File.pathSeparator;
    boolean mapped = twin.equals("mapped");
    String game = mapped
        ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
            + workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
        : classes.resolve("official") + sep + classes.resolve("headless") + sep
            + workspace.resolve("jars/minecraft.jar");
    List<String> command = new ArrayList<>(List.of(java("java"), "--add-exports", ASM + "=ALL-UNNAMED",
        "--add-exports", ASM + ".tree=ALL-UNNAMED", "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED", "-Djava.awt.headless=true",
        "-Duser.home=" + directory, "-Xmx1g"));
    if (agent != null) {
      Path dump = out.resolve("coverage/classes");
      Files.createDirectories(dump);
      command.add("-javaagent:" + jacoco("agent") + "=destfile=" + out.resolve("coverage/" + agent + ".exec")
          + ",append=false,inclnolocationclasses=true,includes=*,excludes=Clientstep*:org.lwjgl.*");
      command.add("-Dclientstep.dump=" + dump);
    }
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher",
        mapped ? "net/minecraft/src/" : "-", game,
        mapped ? "net.minecraft.src.ClientstepMain" : "ClientstepMain", script.toString(),
        trace.toString(), directory.toString()));
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    Map<String, String> environment = builder.environment();
    environment.remove("DISPLAY");
    environment.remove("WAYLAND_DISPLAY");
    environment.remove("XAUTHORITY");
    return builder.start();
  }

  private Path build() throws Exception {
    Path classes = out.resolve("classes");
    if (Files.exists(classes))
      delete(classes);
    Path home = root.resolve(HOME);
    javac(classes.resolve("headless"), null, sources(home.resolve("headless")), List.of("--release", "8"));
    javac(classes.resolve("launcher"), null, sources(home.resolve("launcher")), List.of("--add-exports",
        ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED", "--add-exports", ASM + ".commons=ALL-UNNAMED"));
    javac(classes.resolve("mapped"), workspace.resolve("minecraft/bin") + java.io.File.pathSeparator
        + classes.resolve("headless"), sources(home.resolve("driver")), List.of("--release", "21"));
    run(List.of(java("java"), "-Xmx1g", "--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".commons=ALL-UNNAMED",
        "-cp", classes.resolve("launcher").toString(), "ClientstepRemap", workspace.resolve("conf/mappings.tiny").toString(),
        workspace.resolve("minecraft/bin").toString(), classes.resolve("mapped").toString(),
        classes.resolve("official").toString()), 120);
    extractResources(workspace.resolve("jars/minecraft.jar"), classes.resolve("resources"));
    return classes;
  }

  private void javac(Path output, String classpath, List<Path> sources, List<String> options) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(java("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "-Xlint:all,-options,-serial", "-Werror", "-d", output.toString()));
    command.addAll(options);
    if (classpath != null)
      command.addAll(List.of("-cp", classpath));
    sources.forEach(source -> command.add(source.toString()));
    run(command, 180);
  }

  private void run(List<String> command, int seconds) throws Exception {
    Process process = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!process.waitFor(seconds, TimeUnit.SECONDS) || process.exitValue() != 0)
      throw new IllegalStateException(command.get(0) + " failed:\n" + output);
  }

  /** The official JAR's non-class resources (lang, font, achievements) for the mapped twin. */
  private static void extractResources(Path jar, Path output) throws IOException {
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(jar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/") || name.contains(".."))
          continue;
        Path target = output.resolve(name);
        Files.createDirectories(target.getParent());
        Files.write(target, zip.readAllBytes());
      }
    }
  }

  // ---- coverage ------------------------------------------------------------------------------

  /**
   * JaCoCo report over the official client JAR. Classes are analysed exactly as the launcher
   * defined them (dumped after rewriting), plus every JAR class that never loaded, so totals cover
   * the whole JAR. The per-class table names each class by its RetroMCP name and its category
   * (logic or one of the excluded families listed in docs/CLIENT_LOCKSTEP.md).
   */
  private void coverageReport(Path classes) throws Exception {
    Path dir = out.resolve("coverage"), all = dir.resolve("analysed");
    if (Files.exists(all))
      delete(all);
    Files.createDirectories(all);
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(workspace.resolve("jars/minecraft.jar")))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry())
        if (entry.getName().endsWith(".class") && !entry.getName().startsWith("META-INF/")) {
          Path target = all.resolve(entry.getName());
          Files.createDirectories(target.getParent());
          Files.write(target, zip.readAllBytes());
        }
    }
    try (Stream<Path> dumped = Files.walk(dir.resolve("classes"))) {
      for (Path file : dumped.filter(Files::isRegularFile).toList())
        Files.copy(file, all.resolve(dir.resolve("classes").relativize(file).toString()), StandardCopyOption.REPLACE_EXISTING);
    }
    List<String> command = new ArrayList<>(List.of(java("java"), "-Xmx1g", "-jar", jacoco("cli").toString(), "report"));
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted().forEach(path -> command.add(path.toString()));
    }
    command.addAll(List.of("--classfiles", all.toString(), "--xml", dir.resolve("report.xml").toString(),
        "--html", dir.resolve("html").toString(), "--name", "b1.7.3 client lockstep"));
    run(command, 600);
    Map<String, String> names = officialToNamed();
    Map<String, long[]> totals = new TreeMap<>();
    StringBuilder table = new StringBuilder("category\tnamed\tofficial\tinstr_covered\tinstr_total\tbranch_covered\tbranch_total\tmethods_covered\tmethods_total\n");
    String xml = Files.readString(dir.resolve("report.xml"), StandardCharsets.UTF_8);
    int at = 0;
    while ((at = xml.indexOf("<class name=\"", at)) >= 0) {
      int end = xml.indexOf("</class>", at);
      String body = xml.substring(at, end);
      String official = body.substring(13, body.indexOf('"', 13));
      String named = names.getOrDefault(official, official);
      long[] instr = counter(body, "INSTRUCTION"), branch = counter(body, "BRANCH"), method = counter(body, "METHOD");
      String category = ClientstepCategory.of(named);
      table.append(category).append('\t').append(named).append('\t').append(official);
      for (long[] value : new long[][] {instr, branch, method})
        table.append('\t').append(value[1]).append('\t').append(value[0] + value[1]);
      table.append('\n');
      long[] total = totals.computeIfAbsent(category, key -> new long[7]);
      total[0] += instr[1];
      total[1] += instr[0] + instr[1];
      total[2] += branch[1];
      total[3] += branch[0] + branch[1];
      total[4] += method[1];
      total[5] += method[0] + method[1];
      total[6]++;
      at = end;
    }
    Files.writeString(dir.resolve("classes.tsv"), table.toString(), StandardCharsets.UTF_8);
    List<String> merged = new ArrayList<>();
    try (Stream<Path> execs = Files.list(dir)) {
      execs.filter(path -> path.toString().endsWith(".exec")).sorted()
          .forEach(path -> merged.add(stem(path).replace(".exec", "")));
    }
    System.out.println("  coverage of the official client JAR, merged over " + merged.size() + " runs ("
        + String.join(", ", merged) + "):");
    for (Map.Entry<String, long[]> entry : totals.entrySet()) {
      long[] t = entry.getValue();
      System.out.printf("    %-10s %4d classes  instructions %6d/%6d (%4.1f%%)  branches %5d/%5d (%4.1f%%)  methods %4d/%4d%n",
          entry.getKey(), t[6], t[0], t[1], 100.0 * t[0] / Math.max(1, t[1]), t[2], t[3],
          100.0 * t[2] / Math.max(1, t[3]), t[4], t[5]);
    }
    System.out.println("  per-class table: " + root.relativize(dir.resolve("classes.tsv")));
  }

  /** [missed, covered] of the class-level counter (the last one of that type inside the class). */
  private static long[] counter(String body, String type) {
    int at = body.lastIndexOf("<counter type=\"" + type + "\"");
    if (at < 0)
      return new long[2];
    String tag = body.substring(at, body.indexOf("/>", at));
    return new long[] {attribute(tag, "missed"), attribute(tag, "covered")};
  }

  private static long attribute(String tag, String name) {
    int at = tag.indexOf(name + "=\"") + name.length() + 2;
    return Long.parseLong(tag.substring(at, tag.indexOf('"', at)));
  }

  private Map<String, String> officialToNamed() throws IOException {
    Map<String, String> names = new TreeMap<>();
    for (String line : Files.readAllLines(workspace.resolve("conf/mappings.tiny")))
      if (line.startsWith("c\t")) {
        String[] column = line.split("\t", -1);
        if (!column[2].isEmpty())
          names.put(column[2], column[1].substring(column[1].lastIndexOf('/') + 1));
      }
    return names;
  }

  private Path jacoco(String part) {
    Path jar = root.resolve("local/jacoco/" + (part.equals("agent") ? "org.jacoco.agent-0.8.12-runtime.jar"
        : "org.jacoco.cli-0.8.12-nodeps.jar"));
    require(Files.isRegularFile(jar), "JaCoCo 0.8.12 is missing: " + jar + " (see docs/SERVER_LOCKSTEP.md)");
    return jar;
  }

  // ---- helpers -------------------------------------------------------------------------------

  private void pin(Path file, String expected) throws Exception {
    require(Files.isRegularFile(file), "missing pinned input " + file);
    String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file)));
    require(sha.equals(expected), "pinned input drifted: " + file + " " + sha);
  }

  private List<Path> evidenceScripts() throws IOException {
    try (Stream<Path> files = Files.list(root.resolve(EVIDENCE))) {
      List<Path> scripts = new ArrayList<>(files.filter(path -> path.toString().endsWith(".script")).sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + EVIDENCE);
      return scripts;
    }
  }

  private static List<Path> sources(Path directory) throws IOException {
    try (Stream<Path> files = Files.walk(directory)) {
      return new ArrayList<>(files.filter(path -> path.toString().endsWith(".java")).sorted().toList());
    }
  }

  private void delete(Path target) throws IOException {
    require(target.startsWith(out) && !target.equals(out), "refusing to delete " + target);
    try (Stream<Path> paths = Files.walk(target)) {
      for (Path path : paths.sorted(Comparator.reverseOrder()).toList())
        Files.delete(path);
    }
  }

  private static Path log(Path trace) {
    return trace.resolveSibling(trace.getFileName() + ".log");
  }

  private static String tail(Path log) throws IOException {
    List<String> lines = Files.readAllLines(log);
    return log + "\n" + String.join("\n", lines.subList(Math.max(0, lines.size() - 15), lines.size()));
  }

  private static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left), b = Files.readAllLines(right);
    for (int index = 0; index < Math.min(a.size(), b.size()); index++)
      if (!a.get(index).equals(b.get(index)))
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
    return Math.min(a.size(), b.size()) + 1 + ": length";
  }

  private static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.endsWith(".script") ? name.substring(0, name.length() - ".script".length()) : name;
  }

  private static String java(String tool) {
    return Path.of(System.getProperty("java.home")).resolve("bin").resolve(tool).toString();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}

/**
 * Coverage category of a client class by its RetroMCP name. Everything not matched is game
 * logic; the excluded families are rendering, GL/windowing, audio, and multiplayer networking
 * (unreachable in a singleplayer world). The list is documented in docs/CLIENT_LOCKSTEP.md.
 */
final class ClientstepCategory {
  private static final String[][] RULES = {
      {"render", "Render"}, {"render", "Model"}, {"render", "Tessellator"}, {"render", "WorldRenderer"},
      {"render", "ItemRenderer"}, {"render", "MapItemRenderer"},
      {"render", "FontRenderer"}, {"render", "Frustrum"}, {"render", "ClippingHelper"},
      {"render", "TileEntitySpecialRenderer"}, {"render", "TileEntityRenderer"}, {"render", "TileEntityChestRenderer"},
      {"render", "TileEntitySignRenderer"}, {"render", "TileEntityMobSpawnerRenderer"}, {"render", "TileEntityPistonRenderer"},
      {"render", "Texture"}, {"render", "ImageBuffer"}, {"render", "ThreadDownloadImage"}, {"render", "EntityFX"},
      {"render", "EntityBubbleFX"}, {"render", "EntitySmokeFX"}, {"render", "EntityNoteFX"}, {"render", "EntityPortalFX"},
      {"render", "EntityExplodeFX"}, {"render", "EntityFlameFX"}, {"render", "EntityLavaFX"}, {"render", "EntityFootStepFX"},
      {"render", "EntitySplashFX"}, {"render", "EntityReddustFX"}, {"render", "EntitySlimeFX"}, {"render", "EntitySnowShovelFX"},
      {"render", "EntityHeartFX"}, {"render", "EntityRainFX"}, {"render", "EntityDiggingFX"}, {"render", "EntityPickupFX"},
      {"render", "EffectRenderer"}, {"render", "ScreenShotHelper"}, {"render", "ScaledResolution"}, {"render", "PlayerControllerTest"},
      {"gl", "GLAllocation"}, {"gl", "OpenGlCapsChecker"}, {"gl", "OpenGlHelper"}, {"gl", "GameWindowListener"},
      {"gl", "CanvasMinecraftApplet"}, {"gl", "CanvasIsomPreview"}, {"gl", "IsoImageBuffer"}, {"gl", "CanvasCrashReport"},
      {"gl", "PanelCrashReport"}, {"gl", "MinecraftApplet"}, {"gl", "MinecraftAppletImpl"}, {"gl", "MinecraftImpl"},
      {"gl", "ThreadSleepForever"}, {"gl", "ThreadDownloadResources"}, {"gl", "ThreadCheckHasPaid"}, {"gl", "ThreadRunIsoClient"},
      {"gl", "MouseHelper"}, {"gl", "GuiParticle"}, {"gl", "Particle"},
      {"sound", "Sound"}, {"sound", "CodecMus"}, {"sound", "MusInputStream"},
      {"network", "Packet"}, {"network", "NetHandler"}, {"network", "NetClientHandler"}, {"network", "NetworkManager"},
      {"network", "NetworkReader"}, {"network", "NetworkWriter"}, {"network", "NetworkMasterThread"}, {"network", "ThreadConnect"},
      {"network", "ThreadCloseConnection"}, {"network", "ThreadMonitorConnection"}, {"network", "WorldClient"},
      {"network", "EntityClientPlayerMP"}, {"network", "EntityOtherPlayerMP"}, {"network", "PlayerControllerMP"},
      {"network", "GuiConnecting"}, {"network", "GuiDownloadTerrain"}, {"network", "GuiMultiplayer"}, {"network", "GuiConnectFailed"},
      {"network", "GuiSleepMP"}, {"network", "NetClientHandlerEntity"}, {"network", "StatsSyncher"}, {"network", "ThreadStatSyncher"}};

  private ClientstepCategory() {
  }

  static String of(String named) {
    if (named.startsWith("com/jcraft/") || named.startsWith("paulscode/"))
      return "sound"; // JOrbis and the paulscode sound system, bundled in the JAR
    if (named.startsWith("J_") || named.startsWith("argo/"))
      return "library"; // the bundled JSON parser
    String simple = named.substring(named.lastIndexOf('/') + 1);
    for (String[] rule : RULES)
      if (simple.startsWith(rule[1]))
        return rule[0];
    return "logic";
  }
}
