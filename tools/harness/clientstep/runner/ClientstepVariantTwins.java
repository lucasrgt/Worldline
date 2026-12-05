import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Runs one script on a client loader variant (ClientstepVariant): two fresh headless JVMs of the
 * variant's twin under the instrumentation agent (ClientstepAgent), which must write byte-identical
 * traces. Jar-mod variants start through ClientstepLauncher in {@code @agent} mode; Knot variants
 * through ClientstepKnot.
 */
final class ClientstepVariantTwins {
  private static final String HEADLESS = "CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false";
  private final ClientstepWorkspace w;
  private final Path classes;

  ClientstepVariantTwins(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  /** Runs fresh headless processes of one mod variant (1 in fast mode, 2 in full) and requires agreement. */
  String agree(Path script, ClientstepVariant variant, Path agentJar) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    String twin = variant.twin();
    int runs = VerifyMode.runs();
    List<Path> traces = new ArrayList<Path>();
    List<Path> directories = new ArrayList<Path>();
    List<Process> pair = new ArrayList<Process>();
    for (int run = 1; run <= runs; run++) {
      Path directory = w.out.resolve("runs/" + variant.id + "-" + name + "-" + twin + "-" + run);
      if (Files.exists(directory))
        w.delete(directory);
      Files.createDirectories(directory);
      directories.add(directory);
      Path trace = w.out.resolve(variant.id + "-" + name + "-" + twin + "-" + run + ".trace");
      Files.deleteIfExists(trace);
      traces.add(trace);
      String covAgent = w.coverage && run == 1 ? variant.id + "-" + name : null;
      pair.add(launch(variant, agentJar, script, trace, directory, covAgent));
    }
    for (int index = 0; index < pair.size(); index++) {
      Process process = pair.get(index);
      Path log = ClientstepTwins.log(traces.get(index));
      if (!process.waitFor(3600, TimeUnit.SECONDS)) {
        for (int j = 0; j < pair.size(); j++)
          pair.get(j).destroyForcibly();
        throw new IllegalStateException("client variant timed out: " + log);
      }
      if ("1".equals(System.getenv("CLIENTSTEP_COLLECT")) && index == 0)
        printUnlisted(log);
      ClientstepWorkspace.require(process.exitValue() == 0,
          "client variant failed: " + ClientstepTwins.tail(log));
      String output = new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
      ClientstepWorkspace.require(output.contains(HEADLESS),
          "headless proof is absent from " + log);
      String expected = ClientstepLocalFiles.expectedClientSource(
          variant, w.game, directories.get(index));
      ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
          && output.replace('\\', '/').contains(expected),
          "wrong Minecraft class source in " + log);
    }
    byte[] first = Files.readAllBytes(traces.get(0));
    for (int index = 1; index < traces.size(); index++) {
      byte[] other = Files.readAllBytes(traces.get(index));
      ClientstepWorkspace.require(java.util.Arrays.equals(first, other),
          "client variant traces differ: " + traces.get(0) + " vs " + traces.get(index)
              + " (first line " + ClientstepTwins.firstDifference(traces.get(0), traces.get(index)) + ")");
    }
    String sha = HexDigest.sha256Hex(first);
    Files.move(traces.get(0), w.out.resolve(variant.id + "-" + name + ".trace"),
        StandardCopyOption.REPLACE_EXISTING);
    for (int i = 0; i < traces.size(); i++) {
      Files.deleteIfExists(traces.get(i));
      Files.deleteIfExists(ClientstepTwins.log(traces.get(i)));
    }
    for (int i = 0; i < directories.size(); i++)
      w.delete(directories.get(i));
    return sha;
  }

  Process launchTrial(ClientstepVariant variant, Path agentJar, Path script, Path trace,
      Path directory) throws Exception {
    return launch(variant, agentJar, script, trace, directory, null, List.of());
  }

  /** A diagnostic trial with extra JVM options (Pack Doctor's profiling agents), placed after the executable. */
  Process launchTrial(ClientstepVariant variant, Path agentJar, Path script, Path trace,
      Path directory, List<String> jvmOptions) throws Exception {
    return launch(variant, agentJar, script, trace, directory, null, jvmOptions);
  }

  private Process launch(ClientstepVariant variant, Path agentJar, Path script, Path trace,
      Path directory, String covAgent) throws Exception {
    return launch(variant, agentJar, script, trace, directory, covAgent, List.of());
  }

  private Process launch(ClientstepVariant variant, Path agentJar, Path script, Path trace,
      Path directory, String covAgent, List<String> jvmOptions) throws Exception {
    Path ownTwin = variant.launch.equals("knot")
        ? ClientstepKnot.preparedTwin(variant) : classes.resolve(variant.twin());
    List<String> policyLines = new ArrayList<String>();
    policyLines.add("clientstep-policy 1");
    policyLines.add("own " + ownTwin);
    policyLines.add("own " + classes.resolve("headless"));
    if (covAgent != null)
      policyLines.add("own " + w.jacoco("agent").toRealPath());
    if (variant.launch.equals("jar-mod"))
      policyLines.add("game " + w.game.officialJar(w.root));
    policyLines.addAll(ClientstepKnot.policy(w.game, variant));
    policyLines.addAll(variant.prepare(directory));
    Path policy = directory.resolve("clientstep.policy");
    StringBuilder policyText = new StringBuilder();
    for (int i = 0; i < policyLines.size(); i++)
      policyText.append(policyLines.get(i)).append('\n');
    Files.write(policy, policyText.toString().getBytes(StandardCharsets.UTF_8));
    List<String> command = variant.launch.equals("knot")
        ? ClientstepKnot.command(w, classes, variant, agentJar, policy, script, trace, directory)
        : jarModCommand(variant, agentJar, policy, script, trace, directory, covAgent);
    command = new ArrayList<String>(command);
    command.addAll(1, jvmOptions);
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command))
        .directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(ClientstepTwins.log(trace).toFile());
    TwinJava.stripDisplay(builder);
    return GameSlots.start(builder, "client variant " + trace.getFileName());
  }

  private List<String> jarModCommand(ClientstepVariant variant, Path agentJar, Path policy,
      Path script, Path trace, Path directory, String covAgent) throws Exception {
    String sep = File.pathSeparator;
    StringBuilder game = new StringBuilder();
    game.append(classes.resolve("official")).append(sep).append(classes.resolve("headless"));
    List<Path> overlays = variant.overlays(directory);
    for (int i = 0; i < overlays.size(); i++)
      game.append(sep).append(overlays.get(i));
    game.append(sep).append(w.game.officialJar(w.root));
    String asm = ClientstepWorkspace.ASM;
    List<String> cmd = new ArrayList<String>();
    cmd.add(ClientstepWorkspace.java("java"));
    cmd.add("--add-exports");
    cmd.add(asm + "=ALL-UNNAMED");
    cmd.add("--add-exports");
    cmd.add(asm + ".tree=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.util=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.lang=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.net=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/jdk.internal.reflect=ALL-UNNAMED");
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-Dclientstep.game=" + w.game.id);
    cmd.add("-Duser.home=" + directory);
    cmd.add("-Xmx1g");
    cmd.addAll(w.game.jvmOptions());
    cmd.addAll(variant.jvmArgs);
    if ("1".equals(System.getenv("CLIENTSTEP_COLLECT")))
      cmd.add("-Dclientstep.collect=true");
    cmd.add("-javaagent:" + agentJar + "=" + policy);
    if (covAgent != null) {
      Path dump = w.out.resolve("coverage/classes-" + variant.id);
      Files.createDirectories(dump);
      Files.createDirectories(w.out.resolve("coverage"));
      cmd.add("-javaagent:" + w.jacoco("agent") + "=destfile="
          + w.out.resolve("coverage/" + covAgent + ".exec")
          + ",append=false,inclnolocationclasses=true,includes=*"
          + ",excludes=Clientstep*:org.lwjgl.*:jdk.internal.*:sun.reflect.*:Wire*:NetworkWriterSchedule*:BoundedSleep"
          + ",exclclassloader=sun.reflect.DelegatingClassLoader:jdk.internal.reflect.DelegatingClassLoader");
      cmd.add("-Dclientstep.dump=" + dump);
    }
    cmd.add("-cp");
    cmd.add(classes.resolve("launcher").toString());
    cmd.add("ClientstepLauncher");
    cmd.add("@agent");
    cmd.add(game.toString());
    cmd.add("ClientstepMain");
    cmd.add(script.toString());
    cmd.add(trace.toString());
    cmd.add(directory.toString());
    return cmd;
  }

  private static void printUnlisted(Path log) throws IOException {
    java.util.Set<String> seen = new java.util.TreeSet<String>();
    List<String> lines = Files.readAllLines(log, StandardCharsets.UTF_8);
    for (int i = 0; i < lines.size(); i++)
      if (lines.get(i).startsWith("CLIENTSTEP_AGENT_UNLISTED "))
        seen.add(lines.get(i));
    for (String line : seen)
      System.out.println("  " + line);
  }
}
