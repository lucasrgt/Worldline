import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * {@code verify-VARIANT} and {@code freeze-VARIANT} for client-simulation mod variants. A
 * {@code loader-neutral} variant runs the vanilla client-simulation cases and requires each agreed
 * trace to match vanilla unless the PIN documents {@code neutral.divergence.CASE} and {@code .tick}.
 * A {@code native-era} variant runs the {@code client-script 2} scripts in the variant directory.
 */
final class ClientstepVariants {
  private ClientstepVariants() {
  }

  static void run(ClientstepWorkspace w, ClientstepBuild build, ClientstepTwins twins,
      Path classes, String id, boolean freeze) throws Exception {
    ClientstepVariant variant = ClientstepVariant.load(w.root, w.game.id, id);
    String entryKey = entry(w.game.id, id);
    require(!w.twin.isCustom(), "client variant " + id + " launches on the harness JDK (ClientstepVariantTwins),"
        + " never on WORLDLINE_TWIN_JAVA; it stays on the secondary JDK (jdk.secondary in its PIN)");
    Path agentJar = build.buildAgent(classes);
    ClientstepVariantTwins variantTwins = new ClientstepVariantTwins(w, classes);
    if (variant.launch.equals("knot"))
      ClientstepKnot.prepare(w, classes, variant);
    Path traces = variant.pin.resolveSibling("traces.sha256");
    Map<String, Path> cases = cases(w.root, variant);
    String only = System.getenv("CLIENTSTEP_CASE");
    require(only == null || (!freeze && cases.containsKey(only)),
        "CLIENTSTEP_CASE names no case: " + only);
    require(System.getenv("CLIENTSTEP_COLLECT") == null || only != null,
        "CLIENTSTEP_COLLECT requires CLIENTSTEP_CASE and is never verified or frozen");
    VerifyMode.require(System.getenv("CLIENTSTEP_COLLECT") == null, "CLIENTSTEP_COLLECT");
    if (only != null)
      cases.keySet().retainAll(Collections.singleton(only));
    if (System.getenv("WORLDLINE_CASE_ONLY") != null && !ClientstepLedger.applies(w)) { // a fast subset
      require(!freeze, "a freeze refuses WORLDLINE_CASE_ONLY");
      cases.keySet().retainAll(CaseSuiteRun.selected(new ArrayList<String>(cases.keySet())));
    }
    boolean check = !freeze && (only == null || VerifyMode.fast());
    Map<String, String> expected = check ? readHashes(traces)
        : Collections.<String, String>emptyMap();
    require(!check || (only == null && System.getenv("WORLDLINE_CASE_ONLY") == null
        ? expected.keySet().equals(cases.keySet())
        : expected.keySet().containsAll(cases.keySet())),
        w.root.relativize(traces) + " does not list the cases " + cases.keySet());
    Map<String, String> produced = new TreeMap<String, String>();
    List<String> failures = new ArrayList<String>();
    List<String> completed = new ArrayList<String>();
    if (w.coverage) {
      Path dump = w.out.resolve("coverage/classes-" + variant.id);
      if (Files.exists(dump))
        w.delete(dump);
    }
    Map<String, String> observed = new TreeMap<String, String>(), differ = new TreeMap<String, String>();
    ClientstepVariant nativeVariant = variant.bridge == null ? null
        : ClientstepVariant.load(w.root, w.game.id, variant.bridge.nativeVariant);
    Map<String, String> names = nativeVariant == null ? null
        : ServerLockstepBridge.calamusToBabric(variant.mappings(), variant.archive(variant.bridge.mappings));
    ClientstepLedger.Check one = (name, script) -> { // one case: null when it passed, else why it failed
      if (variant.claim.equals("native-era")) {
        List<String> scriptLines = Files.readAllLines(script, StandardCharsets.UTF_8);
        require(scriptLines.contains("mod-config " + variant.configHash()),
            w.root.relativize(script) + " does not name mod-config " + variant.configHash());
      }
      String sha = variantTwins.agree(script, variant, agentJar);
      observed.put(name, sha);
      if (!completed.contains(name))
        completed.add(name);
      String failure = null;
      if (nativeVariant != null) { // the bridged run must be the native run, read in Babric names
        Path nativeScript = nativeVariant.claim.equals("loader-neutral") ? script
            : nativeVariant.scriptsDir.resolve(script.getFileName());
        String translated = ServerLockstepBridge.nativeHash(w.out.resolve(variant.id + "-"
            + ClientstepWorkspace.stem(script) + ".trace"), script, nativeScript, names);
        String frozen = readHashes(nativeVariant.pin.resolveSibling("traces.sha256")).get(name);
        System.out.println("  " + id + " " + name + ": " + (translated.equals(frozen) ? "equals " : "DIFFERS from ")
            + nativeVariant.id + " " + frozen + " in Babric names");
        if (!translated.equals(frozen))
          failure = id + " " + name + " differs from " + nativeVariant.id + " in Babric names: " + translated;
      }
      if (check && !expected.get(name).equals(sha))
        differ.put(name, expected.get(name));
      else
        differ.remove(name);
      if (variant.claim.equals("loader-neutral") && only == null) {
        try {
          checkNeutral(w, twins, variant, name, script, sha);
        } catch (IllegalStateException error) {
          System.out.println("  " + id + " " + name + ": " + error.getMessage());
          return error.getMessage();
        }
      } else if (variant.claim.equals("loader-neutral") && only != null) {
        reportNeutralSingle(w, twins, variant, name, script, sha);
      }
      if (check && !expected.get(name).equals(sha)) { // every case still runs; the run fails after the last
        String diverged = id + " " + name + " diverged from its frozen sha256 " + expected.get(name) + ": " + sha;
        System.out.println("  " + diverged);
        return diverged;
      }
      if (ClientstepEquivalence.applies(variant) && only == null)
        ClientstepEquivalence.check(w, classes, variantTwins, agentJar, variant, name, script, sha, freeze);
      produced.put(name, sha);
      System.out.println("  " + id + " " + name + ": "
          + VerifyMode.agreement("2 " + variant.twin() + " processes, MATCH")
          + ", sha256 " + sha);
      return failure;
    };
    boolean ledger = check && only == null && ClientstepLedger.applies(w) && !variant.local;
    boolean sealed = true;
    if (ledger) { // verify: case by case through the entry's ledger
      CaseSuiteRun.Outcome outcome = ClientstepLedger.verify(w, entryKey, "", cases, expected, true, one);
      String failed = ClientstepLedger.failures(id, outcome);
      if (failed != null)
        failures.add(failed);
      sealed = outcome.seal().sealed();
      if (sealed)
        for (String name : cases.keySet())
          produced.putIfAbsent(name, expected.get(name));
    } else {
      for (Map.Entry<String, Path> item : cases.entrySet()) {
        String failure = one.run(item.getKey(), item.getValue());
        if (failure != null)
          failures.add(failure);
      }
    }
    ObservedHashes.write(w.root, entryKey, freeze ? "freeze" : "verify", w.twin.version(),
        observed, differ);
    if (!failures.isEmpty()) {
      StringBuilder joined = new StringBuilder();
      for (int i = 0; i < failures.size(); i++) {
        if (i > 0)
          joined.append("; ");
        joined.append(failures.get(i));
      }
      throw new IllegalStateException(joined.toString());
    }
    if (w.coverage && only == null)
      ClientstepModCoverage.aggregate(w, variant, completed);
    if (freeze) {
      StringBuilder text = new StringBuilder();
      for (Map.Entry<String, String> entry : produced.entrySet())
        text.append(entry.getKey()).append(' ').append(entry.getValue()).append('\n');
      Files.write(traces, text.toString().getBytes(StandardCharsets.UTF_8));
      System.out.println("  froze " + w.root.relativize(traces));
      if (variant.local)
        ClientstepLocalFiles.sealLocalPin(w.root, variant, traces, cases.values());
    }
    if (!variant.local && only == null && !w.twin.isCustom() && sealed)
      VerifyReceipt.write(w.root, entryKey, freeze ? "freeze" : "verify",
          "2/2 " + variant.twin() + " MATCH", produced);
  }

  private static void checkNeutral(ClientstepWorkspace w, ClientstepTwins twins,
      ClientstepVariant variant, String name, Path script, String sha) throws Exception {
    String vanilla = vanilla(w, twins, script);
    String divergence = variant.properties.getProperty("neutral.divergence." + name, "").trim();
    String label = variant.id + " " + name;
    if (sha.equals(vanilla)) {
      require(divergence.isEmpty(),
          label + " equals vanilla but the PIN still lists a neutral divergence");
      return;
    }
    Diff diff = diffWithVanilla(w, twins, variant, script, vanilla);
    require(!divergence.isEmpty(), label + " differs from vanilla " + vanilla + " (" + sha
        + ") at tick " + diff.tick + " line " + diff.line + " [" + diff.left + " | "
        + diff.right + "] and the PIN lists no divergence");
    require(!diff.equal && Integer.toString(diff.tick).equals(
        variant.value("neutral.divergence." + name + ".tick")),
        label + " first diverges from vanilla in tick " + diff.tick + " (line " + diff.line
            + "): " + diff.left + " | " + diff.right);
  }

  private static void reportNeutralSingle(ClientstepWorkspace w, ClientstepTwins twins,
      ClientstepVariant variant, String name, Path script, String sha) throws Exception {
    String vanilla = vanilla(w, twins, script);
    if (sha.equals(vanilla)) {
      System.out.println("  " + variant.id + " " + name + ": EXACT VANILLA MATCH");
      return;
    }
    Diff diff = diffWithVanilla(w, twins, variant, script, vanilla);
    System.out.println("  " + variant.id + " " + name + ": differs from vanilla at tick "
        + diff.tick + " line " + diff.line + "\n    vanilla: " + diff.left
        + "\n    variant: " + diff.right);
  }

  /**
   * The vanilla hash a variant is compared with: the frozen one, or, when the vanilla evidence is on another
   * game JDK than this run (a variant on the secondary JDK after the canonical reseal), a vanilla run here.
   */
  private static String vanilla(ClientstepWorkspace w, ClientstepTwins twins, Path script) throws Exception {
    String frozen = new String(Files.readAllBytes(script.resolveSibling(ClientstepWorkspace.stem(script)
        + ".sha256")), StandardCharsets.UTF_8).trim();
    String vanillaEntry = entry(w.game.id, "vanilla");
    if (GameJdk.major(GameJdk.load(w.root).evidenceJdk(w.root, vanillaEntry)) == w.twin.major())
      return frozen;
    return HexDigest.sha256Hex(Files.readAllBytes(twins.referenceVanilla(script, null)));
  }

  private static Diff diffWithVanilla(ClientstepWorkspace w, ClientstepTwins twins,
      ClientstepVariant variant, Path script, String vanilla) throws Exception {
    String stem = ClientstepWorkspace.stem(script);
    Path reference = twins.referenceVanilla(script, vanilla);
    List<String> left = Files.readAllLines(reference, StandardCharsets.UTF_8);
    List<String> right = Files.readAllLines(
        w.out.resolve(variant.id + "-" + stem + ".trace"), StandardCharsets.UTF_8);
    int limit = Math.min(left.size(), right.size());
    int first = 0;
    int tick = 0;
    while (first < limit && left.get(first).equals(right.get(first))) {
      String line = left.get(first++);
      if (line.startsWith("t "))
        tick = Integer.parseInt(line.split(" ")[1]);
    }
    if (first < left.size() && left.get(first).startsWith("t "))
      tick = Integer.parseInt(left.get(first).split(" ")[1]);
    boolean equal = first == left.size() && left.size() == right.size();
    String l = first < left.size() ? left.get(first) : "<EOF>";
    String r = first < right.size() ? right.get(first) : "<EOF>";
    return new Diff(equal, tick, first + 1, l, r);
  }

  private static final class Diff {
    final boolean equal;
    final int tick;
    final int line;
    final String left;
    final String right;

    Diff(boolean equal, int tick, int line, String left, String right) {
      this.equal = equal;
      this.tick = tick;
      this.line = line;
      this.left = left;
      this.right = right;
    }
  }

  private static Map<String, Path> cases(Path root, ClientstepVariant variant) throws IOException {
    Map<String, Path> cases = new TreeMap<String, Path>();
    if (variant.claim.equals("loader-neutral")) {
      Properties manifest = new Properties();
      InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"));
      try {
        manifest.load(in);
      } finally {
        in.close();
      }
      String prefix = entry(variant.game, "vanilla");
      String variantEntry = entry(variant.game, variant.id);
      String list = manifest.getProperty(variantEntry + ".cases",
          manifest.getProperty(prefix + ".cases"));
      String[] names = list.split(",");
      for (int i = 0; i < names.length; i++) {
        String name = names[i].trim();
        if (!name.isEmpty()) {
          String base = manifest.getProperty(prefix + ".case." + name);
          require(base != null, "manifest lacks case path for " + name);
          cases.put(name, root.resolve(base + ".script"));
        }
      }
    } else {
      Stream<Path> files = Files.list(variant.scriptsDir);
      try {
        for (Object item : files.toArray()) {
          Path path = (Path) item;
          if (path.toString().endsWith(".script"))
            cases.put(ClientstepWorkspace.stem(path), path);
        }
      } finally {
        files.close();
      }
    }
    require(!cases.isEmpty(), variant.id + " has no cases");
    return cases;
  }

  static Map<String, String> readHashes(Path traces) throws IOException {
    require(Files.isRegularFile(traces), "frozen hashes are missing: " + traces);
    Map<String, String> hashes = new TreeMap<String, String>();
    List<String> lines = Files.readAllLines(traces, StandardCharsets.UTF_8);
    for (int i = 0; i < lines.size(); i++) {
      String line = lines.get(i);
      String[] part = line.split(" ");
      require(part.length == 2 && part[1].matches("[0-9a-f]{64}")
          && hashes.put(part[0], part[1]) == null,
          "malformed line in " + traces + ": " + line);
    }
    return hashes;
  }

  private static String entry(String game, String variant) {
    return ("b1.7.3".equals(game) ? "" : game + "/") + variant + "/client-simulation";
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
