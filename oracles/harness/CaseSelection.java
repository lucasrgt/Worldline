import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;

/**
 * Per-case selection for {@code --changed} and {@code --qualify-changed}: the case list of a ledger-backed
 * manifest entry (the client and server lockstep, vanilla and variants), the cases whose input key differs
 * between a base commit and the working tree, and the cases its ledger does not hold as a current pass.
 * Case ids are the ones the oracle's ledger uses: the script name, {@code connect/NAME} for client connect
 * scripts, and the manifest case name for a loader-neutral variant.
 */
final class CaseSelection {
  private CaseSelection() {
  }

  /** Whether {@code entry} ({@code [game/]variant/domain}) keeps a case ledger. */
  static boolean ledgered(String entry) {
    return entry.endsWith("/client-simulation") || entry.endsWith("/server-simulation");
  }

  /** The cases of a ledger-backed entry, with a variant's frozen line as an own value. */
  static List<ManifestCaseKeys.Case> cases(Path root, String entry) throws IOException {
    Properties manifest = load(root.resolve("evidence/manifest.properties"));
    Path pin = root.resolve(manifest.getProperty(entry + ".pin", "").trim());
    Path directory = pin.getParent();
    String[] parts = entry.split("/");
    String game = parts.length == 3 ? parts[0] + "/" : "", variant = parts[parts.length - 2];
    String domain = parts[parts.length - 1];
    if (variant.equals("vanilla")) {
      List<ManifestCaseKeys.Case> cases = new ArrayList<>(ManifestCaseKeys.scripts(root, directory, ""));
      if (domain.equals("client-simulation") && Files.isDirectory(directory.resolve("connect")))
        cases.addAll(ManifestCaseKeys.scripts(root, directory.resolve("connect"), "connect/"));
      return cases;
    }
    Properties properties = load(pin);
    Map<String, String> frozen = traces(directory.resolve("traces.sha256"));
    List<ManifestCaseKeys.Case> cases = new ArrayList<>();
    if (properties.getProperty("claim", "").trim().equals("loader-neutral")) {
      String vanilla = game + "vanilla/" + domain;
      String list = manifest.getProperty(entry + ".cases", manifest.getProperty(variant + "/" + domain + ".cases",
          manifest.getProperty(vanilla + ".cases", "")));
      for (String name : list.split(","))
        if (!name.isBlank()) cases.add(new ManifestCaseKeys.Case(name.trim(), List.of(manifest.getProperty(
            vanilla + ".case." + name.trim()).trim()), value(frozen, name.trim())));
    } else {
      String scripts = properties.getProperty("mod.scripts.dir", "").trim();
      for (ManifestCaseKeys.Case item : ManifestCaseKeys.scripts(root, scripts.isEmpty() ? directory
          : root.resolve(scripts), ""))
        cases.add(new ManifestCaseKeys.Case(item.id(), item.stems(), value(frozen, item.id())));
    }
    return cases;
  }

  /** The runner closure of a ledger-backed entry. */
  static List<String> closure(Path root, String entry) throws Exception {
    return entry.endsWith("/client-simulation") ? clientClosure(root) : ManifestCaseKeys.serverClosure(root);
  }

  /** The client lockstep runner, the top-level harness sources it reaches, and its entry point. */
  static List<String> clientClosure(Path root) throws Exception {
    List<String> closure = new ArrayList<>(ManifestCaseKeys.runnerClosure(root,
        List.of("oracles/client-simulation/runner"), HarnessLayout.TOP_LEVEL));
    closure.add("oracles/client-simulation/ClientLockstep.java");
    return closure;
  }

  /** The ids of the cases whose key at {@code base} differs from their key now (or that are new). */
  static List<String> changed(Path root, String entry, String base) throws Exception {
    List<ManifestCaseKeys.Case> cases = cases(root, entry);
    List<String> closure = closure(root, entry);
    Map<String, String> now = new ManifestCaseKeys(root, entry).keys(cases, closure, "changed", null);
    Map<String, String> then = new ManifestCaseKeys(root, entry, base).keys(cases, closure, "changed", null, false);
    List<String> changed = new ArrayList<>();
    now.forEach((id, key) -> { if (!key.equals(then.get(id))) changed.add(id); });
    return changed;
  }

  /** The ids of the cases the entry's ledger does not hold as a PASS under their current key. */
  static List<String> pending(Path root, String entry, String gameJdk) throws Exception {
    ManifestCaseKeys manifest = new ManifestCaseKeys(root, entry);
    CaseLedger ledger = manifest.ledger();
    Map<String, String> keys = manifest.keys(cases(root, entry), closure(root, entry), gameJdk,
        CaseDependencies.load(ledger.file()));
    List<String> pending = new ArrayList<>();
    keys.forEach((id, key) -> { if (CaseLedger.needsRun(ledger.get(id), key, false)) pending.add(id); });
    return pending;
  }

  /** A {@code WORLDLINE_CASE_ONLY} regex that selects exactly {@code ids}. */
  static String regex(List<String> ids) {
    List<String> quoted = new ArrayList<>();
    for (String id : ids) quoted.add(java.util.regex.Pattern.quote(id));
    return "(" + String.join("|", quoted) + ")";
  }

  private static Map<String, String> value(Map<String, String> frozen, String name) {
    return frozen.containsKey(name) ? Map.of("frozen", frozen.get(name)) : Map.of();
  }

  private static Map<String, String> traces(Path file) throws IOException {
    Map<String, String> hashes = new TreeMap<>();
    if (!Files.isRegularFile(file)) return hashes;
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      String[] part = line.split(" ");
      if (part.length == 2) hashes.put(part[0], part[1]);
    }
    return hashes;
  }

  private static Properties load(Path file) throws IOException {
    Properties properties = new Properties();
    try (InputStream in = Files.newInputStream(file)) {
      properties.load(in);
    }
    return properties;
  }
}
