import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.PrintStream;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.Timer;
import java.util.TimerTask;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs Java specs inside the official b1.7.3 client with one loader and its mods. It adds the b1.7.3
 * adapter and the host of {@code playtest/official-client/host} to the classes of the client-simulation
 * harness, in a tree of their own, and starts the client as that harness does.
 *
 * <p>DIRECTORY, under {@code local/pack-doctor}, holds {@code archives.properties} (the mods),
 * {@code playtest.arguments} (the command line of the test runner), {@code playtest.classpath} (the test
 * runner, one path a line), {@code playtest.specs} (the specs, likewise) and optionally
 * {@code jvm.options}.
 */
final class SpecClientRun {
  private static final String HOST = "playtest/official-client/host";
  private static final String ADAPTER = "games/b1.7.3/adapters/client";
  /** The exit code of the test runner for a stop before any test. */
  private static final int NO_TESTS = 101;
  /** A client that reaches no test in five minutes is stuck; StationAPI, the slowest, needs half a minute. */
  private static final long START_MILLIS = 300_000L;
  private static final String VANILLA = "vanilla";
  /** A mod may do what the frozen cases do not allow, such as walk a hash map: the agent notes it and goes on. */
  private static final String COLLECT = "-Dclientstep.collect=true";
  /** How the agent notes such a thing in the output; loader.log keeps the notes. */
  private static final String NOTE = "CLIENTSTEP_AGENT_LISTED_HAZARD ";
  private final ClientstepWorkspace w;
  private final Path directory;
  private final List<Path> classpath = new ArrayList<>();
  private final List<String> options;
  /** Held while the client runs, so that a run with other sources does not delete these classes. */
  private FileChannel inUse;

  private SpecClientRun(ClientstepWorkspace workspace, Path directory) throws Exception {
    w = workspace;
    this.directory = directory;
    for (String line : lines("playtest.classpath"))
      classpath.add(Path.of(line).toRealPath());
    options = lines("jvm.options");
  }

  public static void main(String[] args) throws Exception {
    if (args.length != 2 || Runtime.version().feature() != 21)
      throw new IllegalArgumentException("expected JDK 21 and LOADER DIRECTORY");
    Path root = Path.of("").toAbsolutePath().normalize();
    Path directory = Path.of(args[1]).toRealPath();
    if (!directory.startsWith(root.resolve("local/pack-doctor").toRealPath()))
      throw new IllegalArgumentException("a private trial directory under local/pack-doctor is required");
    ClientstepWorkspace w = new ClientstepWorkspace(ClientstepGame.of("b1.7.3"));
    w.resolveTwin();
    SpecClientRun run = new SpecClientRun(w, directory);
    Process process = GameSlots.start(run.prepare(args[0]), "specs in the official client");
    Runtime.getRuntime().addShutdownHook(new Thread(process::destroyForcibly));
    boolean ran = run.report(process);
    int status = process.waitFor();
    System.exit(ran ? status : NO_TESTS);
  }

  /** Prints what the test runner says, whose lines start with a mark, and keeps the rest in loader.log. */
  private boolean report(Process process) throws Exception {
    Path log = directory.resolve("loader.log");
    PrintStream console = new PrintStream(System.out, true, StandardCharsets.UTF_8);
    AtomicBoolean said = new AtomicBoolean();
    Timer timer = new Timer("client start", true);
    timer.schedule(new TimerTask() {
      @Override
      public void run() {
        if (!said.get())
          process.destroyForcibly();
      }
    }, START_MILLIS);
    try (BufferedReader reader = process.inputReader(StandardCharsets.UTF_8);
        BufferedWriter writer = Files.newBufferedWriter(log)) {
      for (String line = reader.readLine(); line != null; line = reader.readLine())
        if (line.indexOf(1) == 0) {
          said.set(true);
          console.println(line.substring(1));
        } else {
          writer.write(line + "\n");
        }
    }
    timer.cancel();
    if (said.get())
      return true;
    List<String> lines = Files.readAllLines(log).stream().filter(line -> !line.startsWith(NOTE)).toList();
    console.println("the client did not reach the tests:");
    lines.subList(Math.max(0, lines.size() - 40), lines.size()).forEach(console::println);
    return false;
  }

  private ProcessBuilder prepare(String loader) throws Exception {
    ClientstepVariant variant = loader.equals(VANILLA) ? null : variant(loader);
    Path classes;
    try (FileChannel channel = FileChannel.open(Files.createDirectories(w.out).resolve("trial.lock"),
        StandardOpenOption.CREATE, StandardOpenOption.WRITE); var lock = channel.lock()) {
      classes = build(new ClientstepBuild(w).build());
      inUse = FileChannel.open(uses(classes), StandardOpenOption.CREATE, StandardOpenOption.READ,
          StandardOpenOption.WRITE);
      inUse.lock(0, Long.MAX_VALUE, true);
      if (variant != null && variant.launch.equals("knot"))
        ClientstepKnot.prepare(w, classes, variant);
    }
    List<String> command = variant == null ? command(classes, List.of(), "-", null)
        : modded(classes, variant, new ClientstepBuild(w).buildAgent(w.out.resolve("classes")));
    command.addAll(1, options);
    ProcessBuilder builder = new ProcessBuilder(JvmThroughput.command(command)).directory(directory.toFile())
        .redirectErrorStream(true);
    TwinJava.stripDisplay(builder);
    return builder;
  }

  /** The loader's binding, with the mods of this run after its own archives. */
  private ClientstepVariant variant(String loader) throws Exception {
    ClientstepVariant variant = ClientstepVariant.load(w.root, "b1.7.3", loader);
    Properties files = new Properties();
    try (var input = Files.newInputStream(directory.resolve("archives.properties"))) {
      files.load(input);
    }
    int count = Integer.parseInt(files.getProperty("count"));
    for (int index = 0; index < count; index++) {
      Path archive = Path.of(files.getProperty(index + ".path")).toRealPath();
      variant.archives.add(new ClientstepVariant.Archive("mod", files.getProperty(index + ".id"),
          files.getProperty(index + ".sha256"), variant.hooks,
          "true".equals(files.getProperty(index + ".overlay")), archive));
    }
    if (variant.launch.equals("knot"))
      variant.properties.setProperty("loader.main",
          variant.value("loader.main").replace("ClientstepMain", "ClientstepSpecs"));
    return variant;
  }

  private List<String> modded(Path classes, ClientstepVariant variant, Path agent) throws Exception {
    boolean knot = variant.launch.equals("knot");
    List<String> policy = new ArrayList<>(List.of("clientstep-policy 1",
        "own " + (knot ? ClientstepKnot.preparedTwin(variant) : classes.resolve("official")),
        "own " + classes.resolve("headless")));
    for (Path own : classpath)
      policy.add("own " + own);
    for (String own : lines("playtest.specs")) // the test runner loads them in a class loader of its own
      policy.add("own " + own);
    if (!knot)
      policy.add("game " + w.officialJar());
    policy.addAll(ClientstepKnot.policy(w.game, variant));
    policy.addAll(variant.prepare(directory));
    Path file = Files.write(directory.resolve("clientstep.policy"), policy);
    if (!knot)
      return command(classes, variant.overlays(directory), "@agent", "-javaagent:" + agent + "=" + file);
    List<String> command = new ArrayList<>(ClientstepKnot.command(w, classes, variant, agent, file,
        directory.resolve("playtest.arguments"), directory.resolve("unused.trace"), directory));
    int at = command.indexOf("-cp") + 1;
    command.set(at, command.get(at) + joined(classpath));
    command.add(1, COLLECT);
    return command;
  }

  /** The client in the harness's class loader, which rewrites the game ({@code -}) or leaves it to the agent. */
  private List<String> command(Path classes, List<Path> overlays, String mode, String agent) throws Exception {
    String asm = ClientstepWorkspace.ASM;
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("java"), "-Xmx1g"));
    for (String name : List.of(asm, asm + ".tree"))
      command.addAll(List.of("--add-exports", name + "=ALL-UNNAMED"));
    for (String name : List.of("java.util", "java.lang", "java.net", "jdk.internal.reflect"))
      command.addAll(List.of("--add-opens", "java.base/" + name + "=ALL-UNNAMED"));
    command.addAll(List.of("-Djava.awt.headless=true", "-Dclientstep.game=" + w.game.id, "-Duser.home=" + directory,
        "-Dclientstep.script=" + directory.resolve("playtest.arguments"), "-Dclientstep.dir=" + directory));
    command.addAll(w.game.jvmOptions());
    if (agent != null)
      command.addAll(List.of(COLLECT, agent));
    command.addAll(List.of("-cp", classes.resolve("launcher").toString(), "ClientstepLauncher", mode,
        classes.resolve("official") + File.pathSeparator + classes.resolve("headless") + joined(overlays)
            + File.pathSeparator + w.officialJar() + joined(classpath), "ClientstepSpecs"));
    return command;
  }

  private static String joined(List<Path> paths) {
    StringBuilder text = new StringBuilder();
    for (Path path : paths)
      text.append(File.pathSeparator).append(path);
    return text.toString();
  }

  /** The harness's trees with the adapter and the host added, kept while their sources do not change. */
  private Path build(Path harness) throws Exception {
    Path runner = classpath.get(0);
    List<Path> inputs = new ArrayList<>(List.of(w.root.resolve(HOST), w.root.resolve(ADAPTER + "/src/main/java"),
        w.root.resolve(ADAPTER + "/headless-src"), harness.resolveSibling(harness.getFileName() + ".stamp"), runner));
    Path home = w.out.resolve("specs");
    Path classes = home.resolve(new CompileStamp(home, inputs).digest());
    if (Files.isRegularFile(stamp(classes)))
      return classes;
    deleteUnused(home);
    String runnerPath = joined(classpath), sep = File.pathSeparator;
    Path game = w.workspace.resolve("minecraft/bin"), mapped = classes.resolve("mapped");
    Path stubs = classes.resolve("stubs");
    javac(stubs, "", sources(w.root.resolve(ADAPTER + "/headless-src")));
    javac(mapped, stubs + sep + game + libraries() + runnerPath, sources(w.root.resolve(ADAPTER + "/src/main/java")));
    javac(mapped, mapped + sep + harness.resolve("mapped") + sep + harness.resolve("headless") + sep + game
        + runnerPath, sources(w.root.resolve(HOST)));
    for (String tree : List.of("official", "headless", "launcher"))
      copy(harness.resolve(tree), classes.resolve(tree));
    String asm = ClientstepWorkspace.ASM;
    w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED", "-cp", classes.resolve("launcher").toString(),
        "ClientstepRemap", w.workspace.resolve("conf/mappings.tiny").toString(), game.toString(),
        mapped.toString(), classes.resolve("official").toString()), 120);
    Files.writeString(stamp(classes), classes.getFileName().toString());
    return classes;
  }

  private static Path stamp(Path classes) {
    return classes.resolveSibling(classes.getFileName() + ".stamp");
  }

  /** A file nothing else opens: closing any stream of a locked file gives up the lock of the whole process. */
  private static Path uses(Path classes) {
    return classes.resolveSibling(classes.getFileName() + ".lock");
  }

  /** Deletes the trees of older sources that no running client uses, and what an interrupted build left. */
  private void deleteUnused(Path home) throws Exception {
    File[] trees = home.toFile().listFiles(File::isDirectory);
    for (File tree : trees == null ? new File[0] : trees) {
      try (FileChannel channel = FileChannel.open(uses(tree.toPath()), StandardOpenOption.CREATE,
          StandardOpenOption.WRITE)) {
        if (channel.tryLock() == null)
          continue;
        Files.deleteIfExists(stamp(tree.toPath()));
        w.delete(tree.toPath());
      }
      Files.delete(uses(tree.toPath()));
    }
  }

  private String libraries() throws Exception {
    List<Path> jars = new ArrayList<>();
    for (Path path : SafeTreeDelete.paths(w.workspace.resolve("libraries")))
      if (path.toString().endsWith(".jar"))
        jars.add(path);
    return joined(jars);
  }

  private void javac(Path output, String path, List<String> sources) throws Exception {
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(List.of(ClientstepWorkspace.java("javac"), "-J-Xmx1g", "-encoding",
        "UTF-8", "-nowarn", "-Xlint:-options", "-proc:none", "-d", output.toString(), "-cp", path));
    command.addAll(sources);
    w.run(command, 180);
  }

  private static List<String> sources(Path folder) throws Exception {
    List<String> files = new ArrayList<>();
    for (Path path : SafeTreeDelete.paths(folder))
      if (path.toString().endsWith(".java"))
        files.add(path.toString());
    return files;
  }

  private static void copy(Path from, Path to) throws Exception {
    for (Path path : SafeTreeDelete.paths(from))
      if (Files.isRegularFile(path)) {
        Path target = to.resolve(from.relativize(path).toString());
        Files.createDirectories(target.getParent());
        Files.copy(path, target);
      }
  }

  private List<String> lines(String name) throws Exception {
    Path file = directory.resolve(name);
    return Files.isRegularFile(file) ? Files.readAllLines(file).stream().filter(line -> !line.isBlank()).toList()
        : List.of();
  }
}
