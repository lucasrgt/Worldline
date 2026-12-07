import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * {@code --server-lockstep verify-VARIANT} and {@code freeze-VARIANT}: runs every case of a mod
 * variant on the official twin (two processes per case) and checks or rewrites
 * {@code traces.sha256} next to the variant's PIN. A {@code loader-neutral} variant runs the
 * game's vanilla server-simulation cases unchanged, and each trace must equal the frozen vanilla
 * trace unless the PIN lists {@code neutral.difference.CASE} or {@code neutral.divergence.CASE}.
 * A {@code native-era} variant runs the modded scripts in {@code variant.scriptsDir}.
 */
final class ServerLockstepVariants {
  private ServerLockstepVariants() {
  }

  static void run(ServerLockstep lockstep, Path root, Path classes, ServerLockstepGame game,
      String id, boolean freeze) throws Exception {
    ServerLockstepVariant variant = ServerLockstepVariant.load(root, game, id);
    boolean java17 = variant.hooks.equals("stationapi") || variant.hooks.equals("lazuli")
        || id.equals("ornithe+probe") || id.equals("lazuli-loader+probe");
    int minJdk = java17 ? 17 : 8;
    if (lockstep.twin().declareIfBelow("server-simulation/" + id, minJdk, freeze,
        id + "_ships_java17_bytecode"))
      return;
    Path traces = variant.pin.resolveSibling("traces.sha256");
    Map<String, Path> cases = cases(root, game, variant);
    String only = System.getenv("WORLDLINE_LOCKSTEP_CASE"); // one unchecked case while developing
    require(only == null || !freeze && cases.containsKey(only), "WORLDLINE_LOCKSTEP_CASE names no case: " + only);
    require(System.getenv("WORLDLINE_LOCKSTEP_COLLECT") == null || only != null, "WORLDLINE_LOCKSTEP_COLLECT needs"
        + " WORLDLINE_LOCKSTEP_CASE: a run that lists hazards is never checked or frozen");
    if (only != null)
      cases.keySet().retainAll(java.util.Set.of(only));
    if (System.getenv("WORLDLINE_CASE_ONLY") != null && !ServerLockstepLedger.applies()) { // a fast subset
      require(!freeze, "a freeze refuses WORLDLINE_CASE_ONLY");
      cases.keySet().retainAll(CaseSuiteRun.selected(new java.util.ArrayList<>(cases.keySet())));
    }
    VerifyMode.require(System.getenv("WORLDLINE_LOCKSTEP_COLLECT") == null, "WORLDLINE_LOCKSTEP_COLLECT");
    boolean check = !freeze && (only == null || VerifyMode.fast()); // fast checks even one case
    Map<String, String> expected = check ? read(traces) : Map.of(), produced = new TreeMap<>();
    require(!check || (only == null && System.getenv("WORLDLINE_CASE_ONLY") == null
        ? expected.keySet().equals(cases.keySet())
        : expected.keySet().containsAll(cases.keySet())), root.relativize(traces)
        + " does not list the cases " + cases.keySet());
    List<String> failures = new java.util.ArrayList<>();
    List<String> completed = new java.util.ArrayList<>();
    Map<String, String> observed = new TreeMap<>(), differ = new TreeMap<>(); // ObservedHashes, even on failure
    String key = (game.id.equals("b1.7.3") ? "" : game.id + "/") + id + "/server-simulation";
    ServerLockstepVariant nativeVariant = variant.bridge == null ? null
        : ServerLockstepVariant.load(root, game, variant.bridge.nativeVariant);
    Map<String, String> names = nativeVariant == null ? null : ServerLockstepBridge.calamusToBabric(
        variant.mappings(), variant.archive(variant.bridge.mappings));
    Map<String, String> nativeHashes = nativeVariant == null ? null
        : read(nativeVariant.pin.resolveSibling("traces.sha256"));
    ServerLockstepLedger.Check one = (name, script) -> { // one case: null when it passed, else why it failed
      require(!variant.claim.equals("native-era")
          || Files.readAllLines(script).contains("mod-config " + variant.configHash()),
          root.relativize(script) + " does not name mod-config " + variant.configHash());
      String sha = lockstep.agree(classes, script, variant, check ? expected.get(name) : null);
      if (!completed.contains(id + "-" + stem(script)))
        completed.add(id + "-" + stem(script));
      observed.put(name, sha);
      String failure = null;
      if (nativeVariant != null) { // the bridged run must be the native run, read in Babric names
        Path nativeScript = nativeVariant.claim.equals("loader-neutral") ? script
            : nativeVariant.scriptsDir.resolve(script.getFileName());
        String translated = ServerLockstepBridge.nativeHash(game.out(root).resolve(id + "-" + stem(script)
            + ".trace"), script, nativeScript, names);
        System.out.println("  " + id + " " + name + ": " + (translated.equals(nativeHashes.get(name))
            ? "equals " : "DIFFERS from ") + nativeVariant.id + " " + nativeHashes.get(name) + " in Babric names");
        if (!translated.equals(nativeHashes.get(name)))
          failure = id + " " + name + " differs from " + nativeVariant.id + " in Babric names: " + translated;
      }
      if (check && !expected.get(name).equals(sha))
        differ.put(name, expected.get(name));
      else
        differ.remove(name);
      if (variant.claim.equals("loader-neutral") && lockstep.twin().recordsEvidence())
        try {
          neutral(lockstep, root, classes, game, variant, name, script, sha);
        } catch (IllegalStateException error) { // report every case before failing
          System.out.println("  " + id + " " + name + ": " + error.getMessage());
          return error.getMessage();
        }
      if (check && !expected.get(name).equals(sha)) {
        String msg = id + " " + name + " diverged from its frozen sha256 " + expected.get(name) + ": " + sha;
        System.out.println("  [DIFF jdk" + lockstep.twin().major() + "] " + id + " " + name
            + ": 2 " + variant.twin() + " processes MATCH, jdk" + lockstep.twin().major()
            + " sha256 " + sha + ", frozen jdk21 " + expected.get(name));
        return msg;
      }
      if (ServerLockstepEquivalence.applies(variant) && only == null)
        ServerLockstepEquivalence.check(lockstep, root, classes, game, variant, name, script, sha, freeze);
      produced.put(name, sha);
      Path published = script.resolveSibling(stem(script) + ".trace");
      boolean publish = Files.readAllLines(script).contains("# lockstep: publish-trace");
      if (variant.claim.equals("native-era") && publish) {
        Path trace = game.out(root).resolve(id + "-" + stem(script) + ".trace");
        if (freeze)
          Files.copy(trace, published, StandardCopyOption.REPLACE_EXISTING);
        require(!check && !freeze || Files.mismatch(trace, published) == -1,
            "published " + root.relativize(published) + " differs from the run");
      }
      System.out.println("  " + id + " " + name + ": " + VerifyMode.agreement("2 " + variant.twin()
          + " processes, MATCH") + ", sha256 " + sha);
      return failure;
    };
    boolean sealed = true;
    if (check && only == null && ServerLockstepLedger.applies() && !variant.local) { // verify: case by case
      ServerLockstepLedger.Outcome outcome = ServerLockstepLedger.verify(root, key, cases, expected, true,
          lockstep.twin(), 1, one);
      if (outcome.failure() != null)
        failures.add(outcome.failure());
      sealed = outcome.sealed();
      if (sealed)
        expected.forEach(produced::putIfAbsent);
    } else {
      for (Map.Entry<String, Path> item : cases.entrySet()) {
        String failure = one.run(item.getKey(), item.getValue());
        if (failure != null)
          failures.add(failure);
      }
    }
    ObservedHashes.write(root, key, freeze ? "freeze" : "verify", lockstep.twin().version(), observed, differ);
    require(failures.isEmpty(), String.join("; ", failures));
    if (ServerLockstepCoverage.enabled())
      ServerLockstepModCoverage.aggregate(root, game.out(root), completed, game, variant);
    if (freeze) {
      StringBuilder text = new StringBuilder();
      produced.forEach((name, sha) -> text.append(name).append(' ').append(sha).append('\n'));
      Files.writeString(traces, text.toString(), StandardCharsets.UTF_8);
      System.out.println("  froze " + root.relativize(traces));
      if (variant.local)
        ServerLockstepBaseline.sealLocalPin(root, variant, traces, cases.values());
    }
    if (only == null && !variant.local && lockstep.twin().recordsEvidence() && sealed) // after a freeze wrote it
      VerifyReceipt.write(root, key, freeze ? "freeze" : "verify", "2/2 " + variant.twin() + " MATCH", produced);
  }

  private static void neutral(ServerLockstep lockstep, Path root, Path classes, ServerLockstepGame game,
      ServerLockstepVariant variant, String name, Path script, String sha) throws Exception {
    String vanilla = Files.readString(script.resolveSibling(stem(script) + ".sha256"),
        StandardCharsets.UTF_8).trim();
    String vanillaKey = (game.id.equals("b1.7.3") ? "" : game.id + "/") + "vanilla/server-simulation";
    if (GameJdk.major(GameJdk.load(root).evidenceJdk(root, vanillaKey)) != lockstep.twin().major())
      vanilla = lockstep.agree(classes, script, null); // vanilla's frozen hashes are on another game JDK: run it here
    String difference = variant.properties.getProperty("neutral.difference." + name, "").trim();
    String divergence = variant.properties.getProperty("neutral.divergence." + name, "").trim();
    String label = variant.id + " " + name;
    require(difference.isEmpty() || divergence.isEmpty(), label + " lists both a difference and a divergence");
    require(sha.equals(vanilla) == (difference.isEmpty() && divergence.isEmpty()), label + (sha.equals(vanilla)
        ? " equals vanilla but the PIN still lists a neutral difference or divergence"
        : " differs from vanilla " + vanilla + " (" + sha + ") and the PIN lists no neutral difference"
            + " or divergence"));
    if (sha.equals(vanilla))
      return;
    require(variant.value("neutral.mask").equals("pk"), "neutral.mask supports pk only");
    Path out = game.out(root), reference = out.resolve(stem(script) + ".trace");
    if (!Files.isRegularFile(reference) || !HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(reference)))
        .equals(vanilla))
      require(lockstep.agree(classes, script, null).equals(vanilla), name + " no longer matches its vanilla hash");
    List<String> left = Files.readAllLines(reference);
    List<String> right = Files.readAllLines(out.resolve(variant.id + "-" + stem(script) + ".trace"));
    int first = 0, tick = 0;
    while (first < Math.min(left.size(), right.size()) && mask(left.get(first)).equals(mask(right.get(first))))
      if (left.get(first++).startsWith("t "))
        tick = Integer.parseInt(left.get(first - 1).split(" ")[1]);
    if (first < left.size() && left.get(first).startsWith("t ")) // the tick's own summary line differs
      tick = Integer.parseInt(left.get(first).split(" ")[1]);
    boolean equal = first == left.size() && left.size() == right.size();
    if (!difference.isEmpty())
      require(equal, label + " line " + (first + 1) + " differs from vanilla beyond neutral.mask");
    else
      require(!equal && Integer.toString(tick).equals(variant.value("neutral.divergence." + name + ".tick")),
          label + " first diverges from vanilla in tick " + tick + " (line " + (first + 1) + ")");
  }

  static String mask(String line) {
    return line.startsWith("p ") ? line.replaceAll(" pk=\\S+", " pk=*") : line;
  }

  static Map<String, Path> cases(Path root, ServerLockstepGame game, ServerLockstepVariant variant)
      throws IOException {
    Map<String, Path> cases = new TreeMap<>();
    if (variant.claim.equals("loader-neutral")) {
      Properties manifest = new Properties();
      try (InputStream in = Files.newInputStream(root.resolve("evidence/manifest.properties"))) {
        manifest.load(in);
      }
      String prefix = game.id.equals("b1.7.3") ? "vanilla/server-simulation"
          : game.id + "/vanilla/server-simulation";
      String variantPrefix = (game.id.equals("b1.7.3") ? "" : game.id + "/")
          + variant.id + "/server-simulation";
      String list = manifest.getProperty(variantPrefix + ".cases",
          manifest.getProperty(variant.id + "/server-simulation.cases",
              manifest.getProperty(prefix + ".cases")));
      for (String name : list.split(","))
        cases.put(name.trim(), root.resolve(manifest.getProperty(prefix + ".case." + name.trim())
            + ".script"));
    } else {
      try (Stream<Path> files = Files.list(variant.scriptsDir)) {
        files.filter(path -> path.toString().endsWith(".script")).forEach(path -> cases.put(stem(path), path));
      }
    }
    require(!cases.isEmpty(), variant.id + " has no cases");
    return cases;
  }

  static Map<String, String> read(Path traces) throws IOException {
    require(Files.isRegularFile(traces), "frozen hashes are missing: " + traces);
    Map<String, String> hashes = new TreeMap<>();
    for (String line : Files.readAllLines(traces, StandardCharsets.UTF_8)) {
      String[] part = line.split(" ");
      require(part.length == 2 && part[1].matches("[0-9a-f]{64}") && hashes.put(part[0], part[1]) == null,
          "malformed line in " + traces + ": " + line);
    }
    return hashes;
  }

  static String stem(Path script) {
    String name = script.getFileName().toString();
    return name.substring(0, name.length() - ".script".length());
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
