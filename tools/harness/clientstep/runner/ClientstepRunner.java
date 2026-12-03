import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Client lockstep runner, started by ClientLockstep.java: checks the pinned inputs, builds the
 * twins, then verifies, freezes or runs the selected scripts. {@code --game b1.7.3} (the default)
 * or {@code --game 1.2.5} picks the client, its workspace, driver and evidence directory; window
 * and generate modes are b1.7.3 only. See docs/reference/client-simulation.md.
 */
public final class ClientstepRunner {
  private final ClientstepWorkspace w;
  private final java.util.Map<String, String> checked = new java.util.TreeMap<>(); // the receipt's cases
  private final List<String> customDiffs = new ArrayList<>(); // cases that differ: reported, then failed
  private final java.util.Map<String, String> differ = new java.util.TreeMap<>(); // case -> frozen hash
  private final java.util.Map<String, String> confirmed = new java.util.TreeMap<>(); // case -> its 4/4 commit
  private final java.util.Map<String, FreezeProof> proofs = new java.util.HashMap<>();

  private ClientstepRunner(ClientstepGame game) {
    w = new ClientstepWorkspace(game);
  }

  public static void main(String[] arguments) {
    try {
      List<String> rest = new ArrayList<>(List.of(arguments));
      String game = "b1.7.3";
      int flag = rest.indexOf("--game");
      if (flag >= 0 && flag + 1 < rest.size()) {
        game = rest.remove(flag + 1);
        rest.remove(flag);
      }
      if (rest.size() != 1)
        throw new IllegalArgumentException("usage: ClientLockstep [--game b1.7.3|1.2.5] "
            + "verify|freeze|run|NAME|generate-SEED[-TICKS]|connect...|window...");
      String selector = rest.get(0);
      ClientstepGame client = ClientstepGame.of(game);
      require(!client.is125() || !selector.startsWith("window") && !selector.startsWith("generate-"),
          "window and generate modes are b1.7.3 only");
      if (selector.startsWith("window"))
        ClientstepWindowDisplay.snapshot(); // the X sockets that exist before any private display starts
      new ClientstepRunner(client).execute(selector);
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(Runtime.version().feature() == 21, "the client lockstep is pinned to JDK 21 (HashMap order)");
    VerifyMode.require(selector.matches("(connect-|window-)?verify(:.+)?") && !w.coverage, selector);
    require(Files.isDirectory(w.root.resolve(ClientstepWorkspace.HOME)), "run from the Worldline repository root");
    Files.createDirectories(w.out);
    w.resolveTwin();
    if (!w.twin.recordsEvidence() && selector.contains("freeze"))
      throw new IllegalStateException(GameJdk.FREEZE);
    inputs();
    Path classes = new ClientstepBuild(w).build();
    if (selector.startsWith("window")) {
      new ClientstepWindowRunner(w, classes).execute(selector);
      return;
    }
    ClientstepTwins twins = new ClientstepTwins(w, classes);
    Path evidence = w.game.evidence(w.root);
    if (selector.startsWith("sensitivity-") && !w.game.is125()) {
      Path script = evidence.resolve(SensitivityRun.caseName(selector) + ".script");
      SensitivityRun.pair(w.workspace.resolve("minecraft/bin"), (directory, options) -> {
        Path trace = directory.resolve("observation");
        Path world = Files.createDirectory(directory.resolve("world"));
        Process child = twins.launch("mapped", script, trace, world, null, options, List.of());
        if (!child.waitFor(3600, java.util.concurrent.TimeUnit.SECONDS)) {
          child.destroyForcibly();
          throw new IOException("client sensitivity timed out: " + trace);
        }
        require(child.exitValue() == 0, "client sensitivity failed: " + trace + ".log");
      });
      return;
    }
    Path connect = evidence.resolve("connect");
    if (selector.startsWith("connect-candidate:") && !w.game.is125()) {
      String name = selector.substring("connect-candidate:".length());
      require(name.matches("[a-z0-9-]+"), "invalid connect case");
      String binary = System.getenv("WORLDLINE_CONNECT_CANDIDATE");
      require(binary != null && Files.isExecutable(Path.of(binary)),
          "set WORLDLINE_CONNECT_CANDIDATE to a server executable");
      twins.candidate(connect.resolve(name + ".script"), Path.of(binary).toRealPath());
      return;
    }
    if (selector.equals("coverage-report")) {
      new ClientstepCoverage(w).report();
      return;
    }
    if (selector.equals("coverage-run")) {
      String path = System.getenv("CLIENTSTEP_SCRIPT");
      require(path != null && !path.isBlank(), "coverage-run needs CLIENTSTEP_SCRIPT=PATH");
      Path script = w.root.resolve(path).normalize();
      require(Files.isRegularFile(script), "script not found: " + script);
      String sha = twins.officialCoverageOnce(script);
      System.out.println("  " + ClientstepWorkspace.stem(script) + ": official coverage sha256 " + sha);
      new ClientstepCoverage(w).report();
      return;
    }
    if (selector.equals("coverage-official") || selector.startsWith("coverage-official:")
        || selector.equals("connect-coverage-official") || selector.startsWith("connect-coverage-official:")) {
      boolean isConnect = selector.startsWith("connect-");
      runOfficialCoverage(twins, isConnect ? connect : evidence, selector);
      return;
    }
    if (selector.equals("verify") || selector.equals("freeze")) {
      for (Path script : evidenceScripts(evidence))
        evidence(twins, script, selector.equals("freeze"));
    } else if (selector.equals("coverage-official") || selector.startsWith("coverage-official:")) {
      runOfficialCoverage(twins, evidence, selector);
      return;
    } else if (selector.equals("connect-verify") || selector.equals("connect-freeze")) {
      for (Path script : evidenceScripts(connect)) // connect mode: each run is a server and client pair
        evidence(twins, script, selector.equals("connect-freeze"));
    } else if (selector.startsWith("connect-verify:") || selector.startsWith("connect-freeze:")) {
      Path script = connect.resolve(selector.substring(selector.indexOf(':') + 1) + ".script");
      require(Files.isRegularFile(script), "connect evidence script not found: " + script);
      evidence(twins, script, selector.startsWith("connect-freeze:"));
    } else if (selector.startsWith("verify:") || selector.startsWith("freeze:")) {
      Path script = evidence.resolve(selector.substring(7) + ".script");
      require(Files.isRegularFile(script), "evidence script not found: " + script);
      evidence(twins, script, selector.startsWith("freeze:"));
    } else if (selector.startsWith("verify-") || selector.startsWith("freeze-")) {
      boolean freeze = selector.startsWith("freeze-");
      String variantId = selector.substring(7);
      ClientstepVariants.run(w, new ClientstepBuild(w), twins, classes, variantId, freeze);
    } else {
      Path script;
      if (selector.startsWith("generate-")) {
        String[] parts = selector.split("-");
        require(parts.length == 2 || parts.length == 3, "use generate-SEED or generate-SEED-TICKS");
        String ticks = parts.length == 3 ? parts[2] : "1500";
        script = w.out.resolve("generated-" + parts[1] + ".script");
        w.run(List.of(ClientstepWorkspace.java("java"), "-Xmx1g", "-cp", classes.resolve("launcher").toString(),
            "ClientstepScripts", parts[1], ticks, script.toString(), "mixed", "frames"), 60);
        System.out.println("  generated script: " + w.root.relativize(script));
      } else if (selector.equals("run")) {
        String path = System.getenv("CLIENTSTEP_SCRIPT");
        require(path != null && !path.isBlank(), "run needs CLIENTSTEP_SCRIPT=PATH");
        script = w.root.resolve(path).normalize();
      } else if (selector.startsWith("connect:")) {
        script = connect.resolve(selector.substring(8) + ".script");
      } else {
        script = evidence.resolve(selector + ".script");
      }
      require(Files.isRegularFile(script), "script not found: " + script);
      String sha = twins.agree(script);
      System.out.println("client lockstep (" + w.game.id + "): 4 processes (2 mapped, 2 official), twins MATCH,"
          + " trace sha256 " + sha);
    }
    if (!checked.isEmpty())
      ObservedHashes.write(w.root, entry() + (selector.startsWith("connect") ? "#connect" : ""), selector,
          w.twin.version(), checked, differ);
    if (!customDiffs.isEmpty())
      throw new IllegalStateException("client lockstep (" + w.game.id + ") jdk" + w.twin.major()
          + ": " + customDiffs.size() + " script(s) diverged from their frozen hashes: " + customDiffs);
    if (w.twin.recordsEvidence()
        && List.of("verify", "freeze", "connect-verify", "connect-freeze").contains(selector))
      VerifyReceipt.write(w.root, entry(), selector, "4/4 MATCH" + (confirmed.isEmpty() ? "" : " ("
          + (checked.size() - confirmed.size()) + " run 4/4, " + confirmed.size() + " confirmed against their 4/4"
          + " run)"), checked, confirmed);
    if (w.coverage)
      new ClientstepCoverage(w).report();
  }

  /**
   * Pinned inputs: the official client JAR and the RetroMCP mappings the remap is built from. For
   * 1.2.5 the JAR is the SHA-256-checked artifact of artifacts/minecraft-1.2.5-client.properties.
   */
  private void inputs() throws Exception {
    if (w.game.is125()) {
      w.officialJar();
      require(Files.isRegularFile(w.workspace.resolve("conf/mappings.tiny")), "missing 1.2.5 RetroMCP mappings");
      require(Files.isRegularFile(w.workspace.resolve("minecraft/bin/net/minecraft/client/Minecraft.class")),
          "mapped 1.2.5 client classes are missing under " + w.workspace);
      return;
    }
    Properties pins = new Properties();
    try (InputStream in = Files.newInputStream(w.root.resolve("smokes/controlled-client-tick/smoke.properties"))) {
      pins.load(in);
    }
    pin(w.workspace.resolve("jars/minecraft.jar"), pins.getProperty("client.jar.sha256"));
    pin(w.workspace.resolve("conf/mappings.tiny"), pins.getProperty("mappings.tiny.sha256"));
    require(Files.isRegularFile(w.workspace.resolve("minecraft/bin/net/minecraft/client/Minecraft.class")),
        "mapped client classes are missing; run the controlled-client-tick smoke once so RetroMCP recompiles them");
  }

  private String entry() {
    return (w.game.is125() ? "1.2.5/" : "") + "vanilla/client-simulation";
  }

  /**
   * The 4/4 proofs a freeze may reuse (FreezeProof): headless and connect cases read their own receipts.
   * The toolchain is the pinned artifacts and the b1.7.3 client and mappings pins.
   */
  private FreezeProof proof(Path script) throws Exception {
    String prefix = ClientstepConnectRun.connect(script) ? "connect-" : "";
    FreezeProof proof = proofs.get(prefix);
    if (proof == null) {
      proof = w.coverage || !w.twin.recordsEvidence() ? FreezeProof.NONE
          : FreezeProof.load(w.root, VerifyReceipt.receipts(w.root, entry()),
              List.of("artifacts", "smokes/controlled-client-tick/smoke.properties"), prefix, "4/4 MATCH",
              w.twin.version());
      proofs.put(prefix, proof);
    }
    return proof;
  }

  private void runOfficialCoverage(ClientstepTwins twins, Path directory, String selector) throws Exception {
    Path covDir = w.out.resolve("coverage");
    int colon = selector.indexOf(':');
    if (colon < 0 && !"1".equals(System.getenv("CLIENTSTEP_COVERAGE_KEEP")) && Files.exists(covDir))
      w.delete(covDir);
    List<Path> scripts = colon >= 0
        ? List.of(directory.resolve(selector.substring(colon + 1) + ".script"))
        : evidenceScripts(directory);
    for (Path script : scripts) {
      require(Files.isRegularFile(script), "evidence script not found: " + script);
      String name = ClientstepWorkspace.stem(script);
      String sha = twins.officialCoverageOnce(script);
      verifyFrozen(script, name, sha, "official coverage MATCH");
    }
    new ClientstepCoverage(w).report();
    if (!customDiffs.isEmpty())
      throw new IllegalStateException("client lockstep (" + w.game.id + ") official coverage: "
          + customDiffs.size() + " script(s) diverged from their frozen hashes: " + customDiffs);
  }

  private boolean verifyFrozen(Path script, String name, String sha, String label) throws IOException {
    Path produced = w.out.resolve(name + ".trace");
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
    boolean net = Files.readAllLines(script).contains("# clientstep: publish-net");
    Path packets = script.resolveSibling(name + ".net");
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + w.root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    if (!expected.equals(sha)) { // every case still runs; the run fails after the last one
      System.out.println("  [DIFF jdk" + w.twin.major() + "] " + name + ": 4 processes, twins MATCH, jdk"
          + w.twin.major() + " sha256 " + sha + ", frozen " + expected + " ("
          + Files.readAllLines(produced).size() + " lines)");
      customDiffs.add(name);
      differ.put(name, expected);
      return false;
    }
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + w.root.relativize(trace) + " differs from the run");
    require(!net || Files.isRegularFile(packets) && Files.readString(packets, StandardCharsets.UTF_8)
        .equals(packets(produced)), "published " + w.root.relativize(packets) + " differs from the run");
    System.out.println("  " + name + ": " + label + ", frozen sha256 " + sha + " ("
        + Files.readAllLines(produced).size() + " lines)");
    return true;
  }

  /** Checks (or with freeze, rewrites) NAME.sha256; "# clientstep: publish-trace" also publishes NAME.trace. */
  private void evidence(ClientstepTwins twins, Path script, boolean freeze) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    Path frozenFile = script.resolveSibling(name + ".sha256");
    String before = Files.isRegularFile(frozenFile) ? Files.readString(frozenFile, StandardCharsets.UTF_8).trim()
        : null;
    String base = freeze ? proof(script).base(name, before, script) : null;
    String sha = twins.agree(script, base != null);
    checked.put(name, sha);
    if (base != null) {
      if (!sha.equals(before))
        differ.put(name, before);
      require(sha.equals(before), name + " diverged from its frozen sha256 " + before + ": " + sha);
      confirmed.put(name, base);
      System.out.println("  confirmed " + name + ": 1 official process, MATCH, 4/4 at " + base.substring(0, 9));
      return;
    }
    Path produced = w.out.resolve(name + ".trace");
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
    boolean net = Files.readAllLines(script).contains("# clientstep: publish-net");
    Path packets = script.resolveSibling(name + ".net");
    if (freeze) {
      if (publish)
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      if (net)
        Files.writeString(packets, packets(produced), StandardCharsets.UTF_8);
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      System.out.println("  froze " + name + ": " + sha);
      return;
    }
    verifyFrozen(script, name, sha, VerifyMode.agreement("4 processes, twins MATCH"));
  }

  private void runOfficialCoverage(ClientstepTwins twins, Path evidence, String selector)
      throws Exception {
    Path covDir = w.out.resolve("coverage");
    if (Files.exists(covDir)) {
      w.delete(covDir);
    }
    List<Path> scripts;
    if (selector.startsWith("coverage-official:")) {
      Path one = evidence.resolve(selector.substring("coverage-official:".length()) + ".script");
      require(Files.isRegularFile(one), "evidence script not found: " + one);
      scripts = java.util.Collections.singletonList(one);
    } else {
      scripts = evidenceScripts(evidence);
    }
    for (Path script : scripts) {
      String name = ClientstepWorkspace.stem(script);
      String sha = twins.officialCoverageOnce(script);
      Path produced = w.out.resolve(name + ".trace");
      Path trace = script.resolveSibling(name + ".trace");
      Path frozen = script.resolveSibling(name + ".sha256");
      boolean publish = Files.readAllLines(script, StandardCharsets.UTF_8)
          .contains("# clientstep: publish-trace");
      require(Files.isRegularFile(frozen), "frozen hash is missing: " + w.root.relativize(frozen));
      String expected = ClientstepWorkspace.readUtf8(frozen).trim();
      require(expected.equals(sha), name + " diverged from frozen sha256 " + expected + ": " + sha);
      require(!publish || Files.isRegularFile(trace) && ClientstepWorkspace.sameBytes(trace, produced),
          "published " + w.root.relativize(trace) + " differs from the run");
      System.out.println("  " + name + ": official coverage MATCH, frozen sha256 " + sha);
    }
    new ClientstepCoverage(w).report();
  }

  /**
   * "# clientstep: publish-net": the packet sequence of a connect-mode trace, one {@code TICK DIR ID
   * SIZE} line per {@code net} line (DIR {@code <} server to client, {@code >} client to server).
   */
  private static String packets(Path trace) throws IOException {
    StringBuilder text = new StringBuilder("client-net 1\n");
    String tick = "0";
    for (String line : Files.readAllLines(trace, StandardCharsets.UTF_8)) {
      if (line.startsWith("t "))
        tick = line.substring(2, line.indexOf(' ', 2));
      else if (line.startsWith("net "))
        text.append(tick).append(' ').append(line.substring(4)).append('\n');
    }
    return text.toString();
  }

  private void pin(Path file, String expected) throws Exception {
    require(Files.isRegularFile(file), "missing pinned input " + file);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(file));
    require(sha.equals(expected), "pinned input drifted: " + file + " " + sha);
  }

  private List<Path> evidenceScripts(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      List<Path> scripts = new ArrayList<>(files.filter(path -> path.toString().endsWith(".script"))
          .sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + w.root.relativize(directory));
      return scripts;
    }
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
