import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * {@code java gate/Gate.java --fleet COMMAND ...}: the command line of {@link CaseFleet} and
 * {@link CaseFleetCloud}. {@code enqueue}, {@code work} and {@code collect} take {@code --game-jdk VERSION},
 * the game JDK the workers' twins run on, so every host computes the same case keys.
 */
final class CaseFleetCommand {
  private CaseFleetCommand() {
  }

  public static void main(String[] arguments) {
    try {
      List<String> rest = new ArrayList<>(List.of(arguments));
      String gameJdk = option(rest, "--game-jdk");
      if (rest.size() < 2) throw new IllegalArgumentException("usage: --fleet enqueue|work|status|collect RUN"
          + " [ENTRY...] [--game-jdk VERSION] | --fleet vm-plan|vm-start|vm-stop RUN ...");
      Path root = CaseFleet.root();
      if (rest.get(0).startsWith("vm-")) {
        CaseFleetCloud.main(root, rest, gameJdk);
        return;
      }
      CaseStore store = CaseStore.configured(root);
      if (store == null) throw new IllegalStateException("set " + CaseStore.ENV + " to a directory or gs:// prefix");
      CaseQueue queue = new CaseQueue(store, rest.get(1));
      switch (rest.get(0)) {
        case "enqueue" -> enqueue(root, queue, new CaseCache(store), rest.subList(2, rest.size()), need(gameJdk));
        case "work" -> {
          int batch = Integer.parseInt(System.getenv().getOrDefault("WORLDLINE_FLEET_BATCH", "4"));
          int done = new CaseFleet(queue, CaseFleet.hostName(), System::currentTimeMillis, 600_000).work(
              (entry, ids) -> execute(root, entry, ids), (entry, id) -> ledger(root, entry).get(id),
              batch, 30_000, CaseLedger.head(root), need(gameJdk));
          System.out.println("fleet: this worker finished " + done + " tasks; the queue is done");
        }
        case "status" -> status(queue);
        case "collect" -> collect(root, queue, need(gameJdk));
        default -> throw new IllegalArgumentException("unknown fleet command " + rest.get(0));
      }
    } catch (Exception error) {
      System.err.println("fleet failed: " + error.getMessage());
      System.exit(1);
    }
  }

  /** An entry's current case keys and its ledger. */
  record Keyed(Map<String, String> keys, CaseLedger ledger) { }

  /** An entry's ledger as it is on disk now. */
  static CaseLedger ledger(Path root, String entry) throws Exception {
    return entry.equals(CaseFleet.PROTOCOL) ? ProtocolLedger.load(root.resolve(ProtocolLedger.PATH))
        : new ManifestCaseKeys(root, entry).ledger();
  }

  static Keyed keyed(Path root, String entry, String gameJdk) throws Exception {
    if (entry.equals(CaseFleet.PROTOCOL)) {
      ExternalConformance host = new ExternalConformance();
      List<String> rows = new ArrayList<>();
      host.qualifyRunner.collectQualifyIds(root.resolve(ProtocolRowKeys.SUITE), ".*", rows);
      return new Keyed(new ProtocolRowKeys(root, null).keys(rows, gameJdk),
          ProtocolLedger.load(root.resolve(ProtocolLedger.PATH)));
    }
    if (!CaseSelection.ledgered(entry)) throw new IllegalArgumentException(entry + " keeps no case ledger");
    ManifestCaseKeys manifest = new ManifestCaseKeys(root, entry);
    CaseLedger ledger = manifest.ledger();
    return new Keyed(manifest.keys(CaseSelection.cases(root, entry), CaseSelection.closure(root, entry), gameJdk,
        CaseDependencies.load(ledger.file())), ledger);
  }

  private static void enqueue(Path root, CaseQueue queue, CaseCache cache, List<String> entries, String gameJdk)
      throws Exception {
    List<CaseQueue.Task> tasks = new ArrayList<>();
    Map<String, Boolean> failed = new LinkedHashMap<>();
    for (String entry : entries) {
      Keyed keyed = keyed(root, entry, gameJdk);
      List<CaseQueue.Task> open = CaseFleet.tasks(entry, keyed.keys(), keyed.ledger(), cache,
          CaseRun.durations(root, CaseFleet.suite(entry)));
      for (CaseQueue.Task task : open) {
        CaseLedger.Entry last = keyed.ledger().get(task.caseId());
        failed.put(task.id(), last != null && !last.result().equals(CaseLedger.PASS));
      }
      System.out.println("fleet: " + entry + ": " + open.size() + " of " + keyed.keys().size() + " cases to run");
      tasks.addAll(open);
    }
    tasks.sort(Comparator.comparing((CaseQueue.Task task) -> !failed.get(task.id()))
        .thenComparing(Comparator.comparingLong(CaseQueue.Task::estimate).reversed()));
    queue.publish(tasks);
    System.out.println("fleet: published " + tasks.size() + " tasks, last failures first, then longest first");
  }

  private static void status(CaseQueue queue) throws Exception {
    List<CaseQueue.Task> tasks = queue.tasks();
    Map<String, Integer> results = new LinkedHashMap<>();
    for (String line : queue.done().values()) results.merge(line.split("\t", 3)[1], 1, Integer::sum);
    int done = results.values().stream().mapToInt(Integer::intValue).sum();
    System.out.println("fleet: " + tasks.size() + " tasks, " + done + " done " + results + ", "
        + (tasks.size() - done) + " open");
  }

  private static void collect(Path root, CaseQueue queue, String gameJdk) throws Exception {
    for (String entry : new LinkedHashSet<>(queue.tasks().stream().map(CaseQueue.Task::entry).toList())) {
      Keyed keyed = keyed(root, entry, gameJdk);
      int recorded = CaseFleet.collect(entry, CaseFleet.doneOf(queue, entry), keyed.keys(), keyed.ledger());
      CaseLedger.Seal seal = CaseLedger.seal(new ArrayList<>(keyed.keys().keySet()), keyed.keys(),
          keyed.ledger().entries());
      System.out.println("fleet: " + entry + ": recorded " + recorded + "; " + seal.summary());
    }
  }

  /** Runs a batch through the entry's qualify command; connect cases through connect-verify. */
  private static int execute(Path root, String entry, List<String> ids) throws Exception {
    Properties manifest = new Properties();
    try (var in = java.nio.file.Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
      manifest.load(in);
    }
    List<String> plain = ids.stream().filter(id -> !id.startsWith("connect/")).toList();
    List<String> connect = ids.stream().filter(id -> id.startsWith("connect/")).toList();
    int exit = 0;
    for (List<String> group : List.of(plain, connect)) {
      if (group.isEmpty()) continue;
      List<String> command = new ArrayList<>(List.of(manifest.getProperty(entry + ".qualify").trim()
          .split("\\s+")));
      command.set(0, Path.of(System.getProperty("java.home"), "bin", "java").toString());
      command.add(1, "-Xmx1g");
      if (group == connect) command.replaceAll(word -> word.equals("verify") ? "connect-verify" : word);
      ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
      String only = entry.equals(CaseFleet.PROTOCOL) ? "WORLDLINE_QUALIFY_ONLY" : "WORLDLINE_CASE_ONLY";
      builder.environment().put(only, CaseSelection.regex(group));
      builder.environment().putIfAbsent(CaseEvents.ENV, "stdout");
      if (!entry.equals(CaseFleet.PROTOCOL)) GameJdk.load(root).selectTwin(root, entry, builder.environment());
      System.out.println("fleet: " + entry + " " + group.size() + " cases: " + String.join(" ", command));
      exit = Math.max(exit, builder.start().waitFor());
    }
    return exit;
  }

  private static String option(List<String> rest, String name) {
    int index = rest.indexOf(name);
    if (index < 0 || index + 1 >= rest.size()) return null;
    String value = rest.remove(index + 1);
    rest.remove(index);
    return value;
  }

  private static String need(String gameJdk) {
    if (gameJdk == null) throw new IllegalArgumentException("pass --game-jdk VERSION (the workers' twin JDK)");
    return gameJdk;
  }
}
