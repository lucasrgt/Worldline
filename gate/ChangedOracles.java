import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * The incremental gate's dependency map and runner ({@code Gate.java --changed [BASE]}).
 *
 * <p>A target is one verify command. Every evidence entry of {@code evidence/manifest.properties}
 * gives one through its {@code qualify} command; {@link #EXTRA} adds the verify modes and oracles the
 * manifest has no entry for. A target's inputs are derived, never listed: the oracle's source tree
 * ({@link OracleInputs}) and, for a manifest entry, its {@code producers}, {@code evidence}, case
 * paths and PIN directory. An extra target attached to an entry inherits that entry's inputs.
 *
 * <p>{@code run [BASE]} lists the files changed since BASE (default: the merge base with
 * claude/worldline-2; tracked changes, deletions and untracked files) and runs verify-fast for every
 * target with a changed input. {@code WORLDLINE_CHANGED_PLAN=1} prints the plan only. Targets whose
 * command cannot run fast ({@code --qualify}) are reported and left to {@code --qualify-changed}.
 */
public final class ChangedOracles {
  static final String DEFAULT_BASE = "claude/worldline-2";
  /** {target id, entry it inherits inputs from or "-", verify command}. */
  static final String[][] EXTRA = {
      {"vanilla/client-simulation#connect", "vanilla/client-simulation",
          "java oracles/client-simulation/ClientLockstep.java connect-verify"},
      {"vanilla/client-simulation#window", "vanilla/client-simulation",
          "java oracles/client-simulation/ClientLockstep.java window-verify"},
      {"1.2.5/vanilla/client-simulation#connect", "1.2.5/vanilla/client-simulation",
          "java oracles/client-simulation/ClientLockstep.java connect-verify --game 1.2.5"},
      {"vanilla/wire#multi", "vanilla/wire", "java oracles/wire/WireOracle.java verify --multi"},
      {"vanilla/wire#replay", "vanilla/wire", "java oracles/wire/WireOracle.java replay-verify"},
      {"1.2.5/vanilla/wire#multi", "1.2.5/vanilla/wire",
          "java oracles/wire/WireOracle.java verify --game 1.2.5 --multi"},
      {"render", "-", "java oracles/rendering/RenderOracle.java verify"},
      {"render#options", "-", "java oracles/rendering/RenderOracle.java options-verify"},
      {"census", "-", "java census/functional/recorder/EntityItemCensus.java verify"}};

  /** One verify command, its derived input prefixes, and whether it can run in fast mode. */
  record Target(String id, List<String> command, Set<String> inputs, boolean fast) {
    String trigger(List<String> changed) {
      for (String file : changed)
        for (String input : inputs)
          if (file.startsWith(input))
            return file;
      return null;
    }
  }

  private final Path root;

  ChangedOracles(Path root) {
    this.root = root;
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length < 1 || arguments.length > 2
        || (!arguments[0].equals("run") && !arguments[0].equals("plan")))
      throw new IllegalArgumentException("usage: ChangedOracles run|plan [BASE-REF]");
    Path root = Path.of("").toAbsolutePath().normalize();
    ChangedOracles oracles = new ChangedOracles(root);
    String base = arguments.length == 2 ? arguments[1] : oracles.mergeBase();
    boolean execute = arguments[0].equals("run") && !"1".equals(System.getenv("WORLDLINE_CHANGED_PLAN"));
    System.exit(oracles.run(base, execute));
  }

  /** Every target, manifest entries first, in manifest order. */
  List<Target> targets() throws Exception {
    Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
    OracleInputs sources = new OracleInputs(root);
    Map<String, Target> targets = new LinkedHashMap<>();
    String defaultGame = manifest.getProperty("game");
    for (String game : EvidencePin.list(manifest, "games"))
      for (String entry : EvidencePin.list(manifest, game.equals(defaultGame) ? "entries" : game + ".entries")) {
        String key = game.equals(defaultGame) ? entry : game + "/" + entry;
        String qualify = manifest.getProperty(key + ".qualify", "").trim();
        require(!qualify.isEmpty(), key + " has no qualify command");
        List<String> command = List.of(qualify.split("\\s+"));
        Set<String> inputs = new TreeSet<>(sources.of(entrySource(command)));
        inputs.addAll(EvidencePin.list(manifest, key + ".producers"));
        inputs.addAll(EvidencePin.list(manifest, key + ".evidence"));
        inputs.addAll(EvidencePin.list(manifest, key + ".scoped"));
        for (String name : EvidencePin.list(manifest, key + ".cases"))
          inputs.add(manifest.getProperty(key + ".case." + name, "").trim() + ".");
        String pin = manifest.getProperty(key + ".pin", "").trim();
        require(!pin.isEmpty(), key + " has no pin");
        inputs.add(pin.substring(0, pin.lastIndexOf('/') + 1));
        inputs.remove(".");
        targets.put(key, new Target(key, command, inputs, !command.contains("--qualify")));
      }
    for (String[] extra : EXTRA) {
      List<String> command = List.of(extra[2].split("\\s+"));
      Set<String> inputs = new TreeSet<>(sources.of(entrySource(command)));
      if (!extra[1].equals("-")) {
        Target parent = targets.get(extra[1]);
        require(parent != null, extra[0] + " inherits from the unknown entry " + extra[1]);
        inputs.addAll(parent.inputs());
      }
      targets.put(extra[0], new Target(extra[0], command, inputs, true));
    }
    return new ArrayList<>(targets.values());
  }

  /** The Java source a command starts: the oracle entry point, or the gate tool it dispatches to. */
  static String entrySource(List<String> command) {
    String file = command.stream().filter(word -> word.endsWith(".java")).findFirst()
        .orElseThrow(() -> new IllegalStateException("no Java entry point in " + command));
    if (!file.equals("gate/Gate.java"))
      return file;
    if (command.contains("--server-lockstep"))
      return "oracles/server-simulation/ServerLockstep.java";
    if (command.contains("--qualify"))
      return "oracles/protocol/ExternalConformance.java";
    throw new IllegalStateException("no oracle behind " + command);
  }

  /** The targets with a changed input, each with the first changed file that selects it. */
  Map<Target, String> select(List<Target> targets, List<String> changed) {
    Map<Target, String> selected = new LinkedHashMap<>();
    for (Target target : targets) {
      String trigger = target.trigger(changed);
      if (trigger != null)
        selected.put(target, trigger);
    }
    return selected;
  }

  private int run(String base, boolean execute) throws Exception {
    List<String> changed = changedSince(base);
    List<Target> targets = targets();
    Map<Target, String> selected = select(targets, changed);
    System.out.println("changed oracles: " + changed.size() + " changed files since " + base + "; "
        + selected.size() + " of " + targets.size() + " targets selected, " + VerifyMode.MARK);
    for (Target target : targets)
      System.out.println("  " + target.id() + ": " + (!selected.containsKey(target) ? "unchanged"
          : (target.fast() ? "verify-fast" : "full only, run --qualify-changed") + " (" + selected.get(target)
              + ")"));
    if (!execute)
      return 0;
    List<String> failed = new ArrayList<>();
    long started = System.nanoTime();
    if (selected.keySet().stream().anyMatch(Target::fast))
      VerifyFastCanary.run(root);
    for (Map.Entry<Target, String> item : selected.entrySet())
      if (item.getKey().fast() && execute(item.getKey(), cases(item.getKey(), base)) != 0)
        failed.add(item.getKey().id());
    long seconds = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started);
    System.out.println("changed oracles: " + VerifyMode.MARK + " " + (failed.isEmpty() ? "all selected targets MATCH"
        : "FAILED " + failed) + " in " + seconds + "s");
    return failed.isEmpty() ? 0 : 1;
  }

  /** The manifest entry whose PIN names the game JDK of {@code id}'s evidence, or "-" for unpinned evidence. */
  static String evidenceKey(String id) {
    for (String[] extra : EXTRA)
      if (extra[0].equals(id))
        return extra[1];
    return id;
  }

  /**
   * For a ledger-backed lockstep target, the {@code WORLDLINE_CASE_ONLY} regex of the cases whose input key
   * changed since {@code base}; null to run the whole target (a shared input changed, or no case list).
   */
  String cases(Target target, String base) {
    String entry = evidenceKey(target.id());
    if (!CaseSelection.ledgered(entry) || target.id().contains("#window"))
      return null;
    try {
      String prefix = target.id().endsWith("#connect") ? "connect/" : "";
      List<String> all = new ArrayList<>(), changed = new ArrayList<>();
      for (ManifestCaseKeys.Case item : CaseSelection.cases(root, entry))
        if (prefix.isEmpty() ? !item.id().startsWith("connect/") : item.id().startsWith(prefix))
          all.add(item.id());
      for (String id : CaseSelection.changed(root, entry, base))
        if (all.contains(id))
          changed.add(id);
      System.out.println("changed oracles: " + target.id() + ": " + changed.size() + " of " + all.size()
          + " cases changed");
      return changed.size() == all.size() ? null : CaseSelection.regex(changed);
    } catch (Exception error) {
      System.out.println("changed oracles: " + target.id() + ": whole target (" + error.getMessage() + ")");
      return null;
    }
  }

  private int execute(Target target, String only) throws Exception {
    List<String> command = new ArrayList<>(target.command());
    command.set(0, Path.of(System.getProperty("java.home"), "bin", "java").toString());
    if (!command.get(1).startsWith("-Xmx"))
      command.add(1, "-Xmx1g");
    command.add("--fast");
    System.out.println("changed oracles: " + target.id() + ": " + String.join(" ", command.subList(1,
        command.size())));
    ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
    builder.environment().put(VerifyMode.ENV, "fast");
    if (only != null && only.equals("()"))
      return 0; // a selected target none of whose cases changed: a shared file such as its ledger moved
    if (only != null)
      builder.environment().put("WORLDLINE_CASE_ONLY", only);
    String evidence = evidenceKey(target.id());
    GameJdk.load(root).selectTwin(root, evidence, builder.environment()); // the JDK the frozen hashes are on
    System.out.println("changed oracles: " + target.id() + " game JDK "
        + GameJdk.pinValue(GameJdk.load(root).evidenceJdk(root, evidence)));
    if (target.command().contains("--server-lockstep")) // one process per case: two cases at once, longest first
      builder.environment().putIfAbsent("WORLDLINE_LOCKSTEP_PARALLEL", "2");
    builder.environment().remove("DISPLAY");
    builder.environment().remove("WAYLAND_DISPLAY");
    long started = System.nanoTime();
    int exit = builder.start().waitFor();
    System.out.println("changed oracles: " + target.id() + " exit " + exit + " in "
        + TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - started) + "s");
    return exit;
  }

  String mergeBase() throws Exception {
    List<String> base = git("merge-base", "HEAD", DEFAULT_BASE);
    require(base != null && base.size() == 1, "no merge base with " + DEFAULT_BASE + "; pass a base ref");
    return base.get(0);
  }

  /** Tracked files that differ from {@code base} (both sides of a rename) plus untracked files. */
  List<String> changedSince(String base) throws Exception {
    require(git("rev-parse", "--verify", "--quiet", base + "^{commit}") != null, "unknown base ref " + base);
    List<String> diff = git("diff", "--name-only", "--no-renames", base);
    List<String> untracked = git("ls-files", "--others", "--exclude-standard");
    require(diff != null && untracked != null, "git could not list the changes since " + base);
    Set<String> all = new TreeSet<>(diff);
    all.addAll(untracked);
    all.removeIf(file -> file.contains("/receipts/") || file.endsWith("/ledger.tsv")
        || file.endsWith("/dependencies.tsv")); // receipts and case ledgers record verifies, they feed none
    return new ArrayList<>(all);
  }

  private List<String> git(String... arguments) throws IOException, InterruptedException {
    List<String> command = new ArrayList<>(List.of("git"));
    command.addAll(List.of(arguments));
    Process process = new ProcessBuilder(command).directory(root.toFile())
        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0)
      return null;
    return output.lines().filter(line -> !line.isBlank()).toList();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
