import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Real-window selectors of the client lockstep (docs/reference/client-simulation.md, section Real window):
 * <pre>
 * window:NAME           one script (evidence/window/NAME or evidence/NAME), four processes
 * window-run            CLIENTSTEP_SCRIPT=PATH
 * window-verify[:NAME]  frozen real-window evidence (evidence/window/*.sha256)
 * window-freeze[:NAME]  rewrite it (NAME.script in evidence/window, else the headless evidence script)
 * window-audit:A,B,...  each headless evidence script in both modes, then ClientstepWindowAudit
 * window-compare:A,B,...  the audit report again from the traces both modes left
 * window-scene:gui-main-menu  the title screen framebuffer against the render oracle's evidence
 * </pre>
 */
final class ClientstepWindowRunner {
  static final String EVIDENCE = ClientstepWorkspace.EVIDENCE + "/window";
  private final ClientstepWorkspace w;
  private final Path classes;
  private final List<String> customDiffs = new ArrayList<>(); // cases that differ: reported, then failed
  private final java.util.Map<String, String> differ = new java.util.TreeMap<>(); // case -> frozen hash
  private final java.util.Map<String, String> confirmed = new java.util.TreeMap<>(); // case -> its 4/4 commit
  private FreezeProof proof = FreezeProof.NONE;

  ClientstepWindowRunner(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  void execute(String selector) throws Exception {
    if (selector.startsWith("window-compare:")) { // the audit report again, from the traces both modes left
      for (String name : selector.substring(15).split(","))
        report(name, w.out.resolve("window"), "-", "-");
      return;
    }
    ClientstepWindowTwins twins = new ClientstepWindowTwins(w, classes);
    System.out.println("  sound resources " + twins.resources.source + " manifest sha256 "
        + twins.resources.manifest);
    if (selector.equals("window-click-latency")) {
      ClientstepClickRunner.run(twins);
      return;
    }
    Path evidence = w.root.resolve(EVIDENCE);
    if (selector.equals("window-coverage-official") || selector.startsWith("window-coverage-official:")) {
      resources(twins, evidence, false);
      List<String> list = selector.contains(":")
          ? java.util.Collections.singletonList(selector.substring(selector.indexOf(':') + 1)) : names(evidence);
      for (String name : list) {
        Path script = evidence.resolve(name + ".script");
        if (!Files.isRegularFile(script))
          script = w.root.resolve(ClientstepWorkspace.EVIDENCE).resolve(name + ".script");
        ClientstepWorkspace.require(Files.isRegularFile(script), "window evidence script not found: " + name);
        String sha = twins.officialCoverageOnce(script);
        // JaCoCo's shutdown hook shifts anonymous paulscode Thread-N numbers by 1 in the threads line.
        System.out.println("  window " + name + ": official coverage collected, trace sha256 " + sha);
      }
      new ClientstepCoverage(w).report();
    } else if (selector.equals("window-verify") || selector.equals("window-freeze")) {
      resources(twins, evidence, selector.endsWith("freeze"));
      java.util.Map<String, String> checked = new java.util.TreeMap<>();
      // a freeze reuses a case's 4/4 proof while the toolchain and the sound resource manifest are unchanged
      proof = !selector.endsWith("freeze") || !w.twin.recordsEvidence() ? FreezeProof.NONE
          : FreezeProof.load(w.root, VerifyReceipt.receipts(w.root, "vanilla/client-simulation"),
              List.of("artifacts", "evidence/b1.7.3/vanilla/protocol/smokes/controlled-client-tick/smoke.properties",
                      EVIDENCE + "/resources.sha256"),
              "window-", "4/4 MATCH", w.twin.version());
      for (String name : names(evidence))
        checked.put(name, evidence(twins, evidence, name, selector.endsWith("freeze")));
      ObservedHashes.write(w.root, "vanilla/client-simulation#window", selector, w.twin.version(), checked, differ);
      if (!customDiffs.isEmpty())
        throw new IllegalStateException("window lockstep jdk" + w.twin.major() + ": "
            + customDiffs.size() + " script(s) diverged from their frozen hashes: " + customDiffs);
      String proofs = confirmed.isEmpty() ? "" : " (" + (checked.size() - confirmed.size()) + " run 4/4, "
          + confirmed.size() + " confirmed against their 4/4 run)";
      if (w.twin.recordsEvidence())
        VerifyReceipt.write(w.root, "vanilla/client-simulation", selector, "4/4 MATCH" + proofs, checked,
            confirmed);
    } else if (selector.startsWith("window-verify:") || selector.startsWith("window-freeze:")) {
      resources(twins, evidence, selector.startsWith("window-freeze:"));
      evidence(twins, evidence, selector.substring(14), selector.startsWith("window-freeze:"));
    } else if (selector.startsWith("window-scene:")) {
      String name = selector.substring(13);
      ClientstepWorkspace.require(name.equals("gui-main-menu"), "the real-window scene is gui-main-menu");
      Path script = twins.out.resolve(name + ".script");
      Files.writeString(script, "client-script 1\nseed 0\nworld flat\nrender frames\nrand-seed 0\ndist-seed 0\n"
          + "math-seed 0\nentity-seed 0\ncontainer-seed 0\ndisplay-seed 0\ndifficulty 1\nticks 2\n"
          + "digest-every 1\nentity-radius 1\n", StandardCharsets.UTF_8);
      String sha = twins.agree(script, true);
      Path frozen = w.root.resolve("evidence/b1.7.3/vanilla/rendering/" + name + ".evidence");
      List<String> lines = ClientstepWindowPixels.compare(Files.readAllBytes(twins.out.resolve(name + ".trace")),
          Files.readAllLines(frozen));
      lines.add(0, "scene " + name + " window-raw-sha256 " + sha);
      Files.writeString(twins.out.resolve(name + ".scene-audit"), String.join("\n", lines) + "\n",
          StandardCharsets.UTF_8);
      lines.forEach(line -> System.out.println("  " + line));
    } else if (selector.startsWith("window-audit:")) {
      ClientstepTwins headless = new ClientstepTwins(w, classes);
      for (String name : selector.substring(13).split(",")) {
        Path script = w.root.resolve(ClientstepWorkspace.EVIDENCE).resolve(name + ".script");
        ClientstepWorkspace.require(Files.isRegularFile(script), "evidence script not found: " + script);
        String window = twins.agree(script);
        report(name, twins.out, headless.agree(script), window);
      }
    } else {
      Path script;
      if (selector.equals("window-run")) {
        String path = System.getenv("CLIENTSTEP_SCRIPT");
        ClientstepWorkspace.require(path != null && !path.isBlank(), "window-run needs CLIENTSTEP_SCRIPT=PATH");
        script = w.root.resolve(path).normalize();
      } else {
        ClientstepWorkspace.require(selector.startsWith("window:"), "unknown window selector " + selector);
        script = evidence.resolve(selector.substring(7) + ".script");
        if (!Files.isRegularFile(script))
          script = w.root.resolve(ClientstepWorkspace.EVIDENCE).resolve(selector.substring(7) + ".script");
      }
      ClientstepWorkspace.require(Files.isRegularFile(script), "script not found: " + script);
      String sha = twins.agree(script);
      System.out.println("window lockstep: 4 processes (2 mapped, 2 official), twins MATCH, trace sha256 " + sha);
      System.out.print(Files.readString(twins.out.resolve(ClientstepWorkspace.stem(script) + ".audio")));
    }
  }

  private void report(String name, Path out, String plain, String window) throws IOException {
    Path report = out.resolve(name + ".audit");
    List<String> lines = ClientstepWindowAudit.compare(w.out.resolve(name + ".trace"), out.resolve(name + ".trace"));
    lines.add(0, "audit " + name + " headless=" + plain + " window=" + window);
    Files.writeString(report, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    System.out.println("  " + name + ": window twins MATCH " + window + ", headless " + plain + ", "
        + (lines.size() - 1) + " audit lines in " + w.root.relativize(report));
  }

  /**
   * Real-window traces name the sound files, so they hold only for one resource set: the frozen
   * manifest hash must equal the local one (freeze writes it).
   */
  private void resources(ClientstepWindowTwins twins, Path evidence, boolean freeze) throws IOException {
    Path pin = evidence.resolve("resources.sha256");
    if (freeze) {
      Files.writeString(pin, twins.resources.manifest + "\n", StandardCharsets.UTF_8);
      return;
    }
    ClientstepWorkspace.require(Files.isRegularFile(pin), "frozen resource manifest is missing: " + pin);
    String expected = Files.readString(pin, StandardCharsets.UTF_8).trim();
    ClientstepWorkspace.require(expected.equals(twins.resources.manifest), "the local sound resources ("
        + twins.resources.manifest + ") are not the frozen set " + expected);
  }

  /** Checks (or rewrites) evidence/window/NAME.sha256 for NAME.script there or in the headless evidence. */
  private String evidence(ClientstepWindowTwins twins, Path evidence, String name, boolean freeze) throws Exception {
    Path script = evidence.resolve(name + ".script");
    if (!Files.isRegularFile(script))
      script = w.root.resolve(ClientstepWorkspace.EVIDENCE).resolve(name + ".script");
    ClientstepWorkspace.require(Files.isRegularFile(script), "window evidence script not found: " + name);
    Path frozen = evidence.resolve(name + ".sha256");
    String before = Files.isRegularFile(frozen) ? Files.readString(frozen, StandardCharsets.UTF_8).trim() : null;
    String base = freeze ? proof.base(name, before, script) : null;
    String sha = twins.agree(script, false, base != null);
    if (base != null) {
      if (!sha.equals(before))
        differ.put(name, before);
      ClientstepWorkspace.require(sha.equals(before), name + " diverged from its frozen sha256 " + before + ": "
          + sha);
      confirmed.put(name, base);
      System.out.println("  confirmed window " + name + ": 1 official process, MATCH, 4/4 at "
          + base.substring(0, 9));
      return sha;
    }
    if (freeze) {
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      System.out.println("  froze window " + name + ": " + sha);
      return sha;
    }
    ClientstepWorkspace.require(Files.isRegularFile(frozen), "frozen hash is missing: " + w.root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    if (!expected.equals(sha)) { // every case still runs; the run fails after the last one
      System.out.println("  [DIFF jdk" + w.twin.major() + "] window " + name
          + ": 4 processes, twins MATCH, jdk" + w.twin.major() + " sha256 " + sha + ", frozen " + expected);
      customDiffs.add(name);
      differ.put(name, expected);
      return sha;
    }
    System.out.println("  window " + name + ": " + VerifyMode.agreement("4 processes, twins MATCH")
        + ", frozen sha256 " + sha);
    return sha;
  }

  /** The frozen real-window cases: every NAME.sha256 except the resource manifest. */
  private static List<String> names(Path directory) throws IOException {
    try (Stream<Path> files = Files.list(directory)) {
      List<String> names = new ArrayList<>(files.map(path -> path.getFileName().toString())
          .filter(file -> file.endsWith(".sha256") && !file.equals("resources.sha256"))
          .map(file -> file.substring(0, file.length() - 7)).sorted().toList());
      ClientstepWorkspace.require(!names.isEmpty(), "no window evidence under " + directory);
      return names;
    }
  }
}
