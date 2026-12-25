import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Acceptance of {@code test run --official}: Java specs inside the official b1.7.3 client.
 *
 * <p>The specs of input, saves, world, actions, fixtures and machines run on the client with no loader, and
 * mods/ProbeBlockSpec.java on each loader with its first-party probe mod. Name some of vanilla,
 * modloadermp, ornithe and stationapi to run only those; stationapi compiles a native renderer, so it
 * needs gcc and the EGL headers. -Dplaytest.classes=DIR names another folder of compiled modules than
 * the one the gate fills.
 */
public final class OfficialClientAcceptance {
  /** The probe each loader runs with, by its descriptor in loaders/mods. */
  private static final Map<String, String> PROBES = new TreeMap<>(Map.of("modloadermp",
      "worldline-probe-modloader-client", "ornithe", "worldline-probe-ornithe-client", "stationapi",
      "worldline-probe-stationapi"));
  private static final String VANILLA = "vanilla";
  private final Path root = Path.of("").toAbsolutePath().normalize();
  private final Path build = root.resolve(".worldline/acceptance-official");

  public static void main(String[] arguments) throws Exception {
    List<String> loaders = new ArrayList<>(List.of(arguments));
    if (loaders.isEmpty()) {
      loaders.add(VANILLA);
      loaders.addAll(PROBES.keySet());
    }
    for (String loader : loaders)
      if (!loader.equals(VANILLA) && !PROBES.containsKey(loader)) {
        System.err.println("usage: java -Xmx1g playtest/acceptance/OfficialClientAcceptance.java [LOADER]...");
        System.exit(2);
      }
    OfficialClientAcceptance acceptance = new OfficialClientAcceptance();
    Files.createDirectories(acceptance.build);
    Map<String, List<String>> commands = new TreeMap<>();
    for (String loader : loaders)
      commands.put(loader, acceptance.command(loader));
    Map<String, Process> runs = new TreeMap<>();
    for (Map.Entry<String, List<String>> run : commands.entrySet()) // the harness limits the clients at once
      runs.put(run.getKey(), acceptance.start(run.getKey(), run.getValue()));
    int failed = 0;
    for (Map.Entry<String, Process> run : runs.entrySet()) {
      int status = run.getValue().waitFor();
      Path log = acceptance.build.resolve(run.getKey() + ".txt");
      String expected = run.getKey().equals(VANILLA) ? "0 failed | 93 passed" : "0 failed | 5 passed";
      boolean passed = status == 0 && Files.readString(log).contains("Tests  " + expected);
      System.out.println((passed ? "passed " : "FAILED ") + run.getKey() + ": " + log);
      if (!passed) {
        failed++;
        System.out.println(Files.readString(log));
      }
    }
    System.exit(failed == 0 ? 0 : 1);
  }

  private Process start(String loader, List<String> command) throws Exception {
    return new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true)
        .redirectOutput(build.resolve(loader + ".txt").toFile()).start();
  }

  private List<String> command(String loader) throws Exception {
    boolean modded = !loader.equals(VANILLA);
    Path output = build.resolve(loader);
    List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin/java").toString(),
        "-Xmx512m", "-cp", modules(), "worldline.cli.WorldlineCli", "test", "run",
        specs(modded ? List.of("mods/ProbeBlockSpec.java") : List.of("input/InputSpec.java", "saves/SaveSpec.java",
            "world/WorldSpec.java", "actions/ActionSpec.java", "fixtures/FixtureSpec.java",
            "machines/FurnacePorts.java", "machines/MachineSpec.java"), loader).toString(),
        "--official",
        "--loader=" + loader, "--world=" + output.resolve("world"), "--artifacts=" + output.resolve("results"),
        "--reporter=default", "--timeout=60000"));
    if (!modded)
      command.add("--sources=" + root.resolve("playtest/acceptance/fixtures/project"));
    if (modded)
      command.add("--mod=" + probe(PROBES.get(loader)));
    return command;
  }

  private Path specs(List<String> sources, String loader) throws Exception {
    Path classes = Files.createDirectories(build.resolve(loader + "-specs"));
    Path log = build.resolve(loader + "-javac.txt");
    List<String> command = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin/javac").toString(),
            "-J-Xmx512m",
        "--release", "8", "-Xlint:all,-options", "-Werror", "-cp", modules(), "-d", classes.toString()));
    for (String source : sources)
      command.add(root.resolve("playtest/acceptance").resolve(source).toString());
    Process javac = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    if (javac.waitFor() != 0)
      throw new IllegalStateException(sources + " do not compile:\n" + Files.readString(log));
    return classes;
  }

  /** The probe archive in local/mods, by the hash its descriptor pins. */
  private Path probe(String id) throws Exception {
    String hash = Files.readAllLines(root.resolve("loaders/mods/" + id + ".properties"), StandardCharsets.UTF_8)
        .stream().filter(line -> line.startsWith("expected.sha256=")).findFirst().orElseThrow().substring(16).trim();
    Path folder = root.resolve("local/mods").resolve(hash);
    if (!Files.isDirectory(folder))
      throw new IllegalStateException("build " + id + " first; see docs/reference/probe-mods.md");
    try (Stream<Path> files = Files.list(folder)) {
      return files.filter(file -> file.toString().endsWith(".jar")).findFirst().orElseThrow();
    }
  }

  private String modules() throws Exception {
    Path classes = root.resolve(System.getProperty("playtest.classes", ".worldline/build/classes"));
    if (!Files.isDirectory(classes))
      throw new IllegalStateException("run `java gate/Gate.java` first: it compiles the test runner");
    try (Stream<Path> modules = Files.list(classes)) {
      return String.join(File.pathSeparator, modules.sorted().map(Path::toString).toList());
    }
  }
}
