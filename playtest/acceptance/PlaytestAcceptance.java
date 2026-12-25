import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Playtest 1.0 acceptance tests on the controlled b1.7.3 client, one game JVM at a time.
 *
 * <p>The furnace case runs furnace/FurnaceSpec.java twice, once unmodified and once with the Atlas
 * defect srv-b173-furnace-tick, and requires a pass and then a failure at tick 101. The defect exists
 * only in this runner: it attaches the sensitivity agent to that run's JVM, which no other command does.
 *
 * <p>The client case runs input/InputSpec.java, which plays with the keyboard and mouse,
 * saves/SaveSpec.java, which saves worlds and opens them again, and world/WorldSpec.java, which checks sounds,
 * particles and generated terrain, actions/ActionSpec.java, which clicks, ticks and spawns, and
 * fixtures/FixtureSpec.java, which builds structures, sets the weather and shares a world between tests,
 * and machines/MachineSpec.java, which names the ports of a furnace and reads them through an extension.
 *
 * <p>The ruby case runs ruby/RubyBlockSpec.java with the examplemod probe built from
 * loaders/probes/examplemod and requires its three tests to pass.
 */
public final class PlaytestAcceptance {
  static final String DEFECT = "srv-b173-furnace-tick";
  static final String SPEC = "playtest/acceptance/furnace/FurnaceSpec.java";
  static final String RUBY = "playtest/acceptance/ruby/RubyBlockSpec.java";
  static final List<String> CLIENT = List.of("playtest/acceptance/input/InputSpec.java",
      "playtest/acceptance/saves/SaveSpec.java", "playtest/acceptance/world/WorldSpec.java",
      "playtest/acceptance/actions/ActionSpec.java", "playtest/acceptance/fixtures/FixtureSpec.java",
      "playtest/acceptance/machines/FurnacePorts.java", "playtest/acceptance/machines/MachineSpec.java");
  static final List<String> FIXTURES = List.of("--sources=playtest/acceptance/fixtures/project");
  static final int CLIENT_TESTS = 93;
  final Path root = Path.of("").toAbsolutePath().normalize();
  final Path build = root.resolve(".worldline/acceptance");
  final Path classes = root.resolve(".worldline/build/classes");
  final Path client = root.resolve(".worldline/smokes/controlled-client-tick");
  final Path workspace = root.resolve("local/workspaces/b1.7.3");

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 0) {
      System.err.println("usage: java -Xmx1g playtest/acceptance/PlaytestAcceptance.java");
      System.exit(2);
    }
    try {
      new PlaytestAcceptance().execute();
    } catch (IllegalStateException failure) {
      System.err.println("playtest acceptance failed: " + failure.getMessage());
      System.exit(1);
    }
  }

  void execute() throws Exception {
    recreate(build);
    List<Path> libraries = files(workspace.resolve("libraries"), ".jar");
    Path adapter = compile("adapter-classes", "8", files(root.resolve("games/b1.7.3/adapters/client/src/main/java"),
            ".java"),
        plus(libraries, client.resolve("headless-classes"), workspace.resolve("minecraft/bin"),
            module("api"), module("kernel"), module("reproduction"), module("trace"), module("mods"),
            module("modtest"), module("minimization"), module("fuzz"), module("profiling"),
            module("analysis"), module("testapi")));
    Path spec = compile("spec-classes", "8", List.of(root.resolve(SPEC)),
        List.of(module("api"), module("testmodel"), module("testapi")));
    List<String> agent = defectAgent();
    String control = runSpec("control", spec, adapter, libraries, List.of(), 0, List.of());
    require(control.contains("Tests  0 failed | 1 passed"), "the unmodified game did not pass");
    String defect = runSpec("defect", spec, adapter, libraries, agent, 1, List.of());
    require(defect.contains("SENSITIVITY_EXERCISED " + DEFECT + " 99 -> 100"), "the defect did not fire");
    int line = Files.readAllLines(root.resolve(SPEC)).indexOf(
        "            expect(furnace).toBe(Blocks.FURNACE);") + 1;
    for (String part : List.of("is not b1.7.3:furnace at tick 101", "Expected  b1.7.3:furnace",
        "Received  b1.7.3:lit_furnace [62:", "tick  101", "Source  FurnaceSpec.java:" + line,
        "Tests  1 failed | 0 passed"))
      require(defect.contains(part), "the defect run does not show: " + part);
    String played = runSpec("client", compile("client-spec-classes", "8", CLIENT.stream().map(root::resolve).toList(),
        List.of(module("api"), module("testmodel"), module("testapi"))), adapter, libraries, List.of(), 0, FIXTURES);
    require(played.contains("Tests  0 failed | " + CLIENT_TESTS + " passed"), "the client run did not pass");
    String ruby = runSpec("ruby", compile("ruby-spec-classes", "8", List.of(root.resolve(RUBY)),
        List.of(module("api"), module("testmodel"), module("testapi"))), adapter, libraries, List.of(), 0,
        List.of("--mod=" + exampleMod()));
    for (String part : List.of("places a ruby block", "drops a ruby when broken", "the player picks up a ruby",
        "Tests  0 failed | 3 passed"))
      require(ruby.contains(part), "the ruby run does not show: " + part);
    System.out.println("playtest acceptance passed");
    System.out.println("  furnace control: pass; defect " + DEFECT + ": fails at tick 101");
    System.out.println("  keyboard, mouse, saves, sounds, terrain, actions, fixtures and machines: "
        + CLIENT_TESTS + " passed");
    System.out.println("  ruby block with examplemod: 3 passed");
    System.out.println("  outputs: " + build.resolve("control.txt") + ", " + build.resolve("defect.txt")
        + ", " + build.resolve("ruby.txt"));
  }

  /** Builds the examplemod probe reproducibly and returns the JAR. */
  Path exampleMod() throws Exception {
    String built = run(List.of("java", "-Xmx512m", "loaders/probes/examplemod/BuildExampleModProbe.java",
        "--verify-reproducible"), null);
    Path jar = root.resolve(".worldline/probes/worldline-probe-examplemod.jar");
    String pinned = Files.readAllLines(root.resolve("loaders/mods/worldline-probe-examplemod.properties")).stream()
        .filter(line -> line.startsWith("expected.sha256=")).findFirst().orElseThrow().substring(16);
    String actual = built.lines().filter(line -> line.startsWith("REPRODUCIBLE_OK examplemod sha256="))
        .findFirst().orElseThrow().substring(34);
    require(pinned.equals(actual), "examplemod build " + actual + " does not match its pin " + pinned);
    return jar;
  }

  /** The Atlas agent and hooks of the sensitivity runner, armed with the furnace defect only. */
  List<String> defectAgent() throws Exception {
    Path sensitivity = root.resolve("oracles/harness/sensitivity");
    List<Path> sources = new ArrayList<>(List.of(root.resolve("oracles/harness/HexDigest.java")));
    sources.addAll(files(root.resolve("oracles/server-simulation/agent"), ".java"));
    sources.addAll(files(sensitivity.resolve("agent"), ".java"));
    Path agentClasses = build.resolve("agent-classes");
    Files.createDirectories(agentClasses);
    List<String> javac = new ArrayList<>(List.of("javac", "-J-Xmx512m", "-nowarn", "-d", agentClasses.toString()));
    javac.addAll(EXPORTS);
    sources.forEach(source -> javac.add(source.toString()));
    run(javac, null);
    Path manifest = build.resolve("agent.manifest");
    Files.writeString(manifest, "Premain-Class: AtlasAgent\n");
    run(List.of("jar", "cfm", build.resolve("agent.jar").toString(), manifest.toString(), "-C",
        agentClasses.toString(), "."), null);
    Path hookClasses = build.resolve("hook-classes");
    Files.createDirectories(hookClasses);
    List<String> hooks = new ArrayList<>(List.of("javac", "-J-Xmx512m", "-nowarn", "-d", hookClasses.toString()));
    for (Path source : files(sensitivity, "Hooks.java")) hooks.add(source.toString());
    run(hooks, null);
    run(List.of("jar", "cf", build.resolve("hooks.jar").toString(), "-C", hookClasses.toString(), "."), null);
    List<String> options = new ArrayList<>(EXPORTS);
    options.addAll(List.of("-Dsensitivity.mapped=" + workspace.resolve("minecraft/bin").toRealPath(),
        "-Xbootclasspath/a:" + build.resolve("hooks.jar"),
        "-javaagent:" + build.resolve("agent.jar") + "=sensitivity:" + DEFECT));
    return options;
  }

  static final List<String> EXPORTS = List.of(
      "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
      "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED");

  String runSpec(String name, Path spec, Path adapter, List<Path> libraries, List<String> jvm, int status,
      List<String> options) throws Exception {
    List<Path> path = plus(libraries, spec, module("optimization"), module("api"), module("invariants"),
        module("semantics"), module("trace"), module("kernel"), module("reproduction"), module("mods"),
        module("analysis"), module("modtest"), module("minimization"), module("testmodel"),
        module("testapi"), module("testkit"), module("cli"), adapter, client.resolve("instrumented-client"),
        client.resolve("headless-classes"), workspace.resolve("minecraft/bin"),
        workspace.resolve("jars/minecraft.jar"));
    List<String> command = new ArrayList<>(List.of("java", "-Xmx1g"));
    command.addAll(jvm);
    command.addAll(List.of("-classpath", join(path), "worldline.cli.WorldlineCli", "test", "run",
        spec.toString(), "--provider=worldline.b173.B173TestRuntimeProvider",
        "--world=" + build.resolve(name + "-world"), "--artifacts=" + build.resolve(name + "-results"),
        "--reporter=default"));
    command.addAll(options);
    String output = run(command, status);
    Files.writeString(build.resolve(name + ".txt"), output);
    return output;
  }

  Path compile(String name, String release, List<Path> sources, List<Path> path) throws Exception {
    Path output = build.resolve(name);
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of("javac", "-J-Xmx512m", "-encoding", "UTF-8", "--release",
        release, "-Xlint:all,-options", "-Werror", "-classpath", join(path), "-d", output.toString()));
    sources.forEach(source -> command.add(source.toString()));
    run(command, null);
    return output;
  }

  String run(List<String> command, Integer status) throws Exception {
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true);
    for (String display : List.of("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")) builder.environment().remove(display);
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    int exit = process.waitFor();
    System.out.print(output);
    require(status == null ? exit == 0 : exit == status, "exit " + exit + " from " + command.get(0)
        + (status == null ? "" : ", expected " + status));
    return output;
  }

  Path module(String name) {
    Path value = classes.resolve(name);
    require(Files.isDirectory(value), "missing " + value + "; run java gate/Gate.java first");
    return value;
  }

  static List<Path> files(Path directory, String suffix) throws Exception {
    require(Files.isDirectory(directory), "missing " + directory);
    try (Stream<Path> stream = Files.walk(directory)) {
      return stream.filter(path -> Files.isRegularFile(path) && path.toString().endsWith(suffix)).sorted().toList();
    }
  }

  static List<Path> plus(List<Path> tail, Path... head) {
    List<Path> values = new ArrayList<>(Arrays.asList(head));
    for (Path value : values) require(Files.exists(value), "missing " + value);
    values.addAll(tail);
    return values;
  }

  static void recreate(Path directory) throws Exception {
    if (Files.exists(directory))
      try (Stream<Path> stream = Files.walk(directory)) {
        for (Path path : stream.sorted((a, b) -> b.compareTo(a)).toList()) Files.delete(path);
      }
    Files.createDirectories(directory);
  }

  static String join(List<Path> paths) {
    List<String> values = new ArrayList<>();
    paths.forEach(path -> values.add(path.toString()));
    return String.join(File.pathSeparator, values);
  }

  static void require(boolean condition, String message) {
    if (!condition) throw new IllegalStateException(message);
  }
}
