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
 * twins, then verifies, freezes or runs the selected scripts. See docs/CLIENT_LOCKSTEP.md.
 */
public final class ClientstepRunner {
  private final ClientstepWorkspace w = new ClientstepWorkspace();

  public static void main(String[] arguments) {
    try {
      if (arguments.length != 1)
        throw new IllegalArgumentException(
            "usage: ClientLockstep verify|freeze|run|NAME|generate-SEED[-TICKS]|window...");
      if (arguments[0].startsWith("window"))
        ClientstepWindowDisplay.snapshot(); // the X sockets that exist before any private display starts
      new ClientstepRunner().execute(arguments[0]);
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(Runtime.version().feature() == 21, "the client lockstep is pinned to JDK 21 (HashMap order)");
    require(Files.isDirectory(w.root.resolve(ClientstepWorkspace.HOME)), "run from the Worldline repository root");
    Files.createDirectories(w.out);
    inputs();
    Path classes = new ClientstepBuild(w).build();
    if (selector.startsWith("window")) {
      new ClientstepWindowRunner(w, classes).execute(selector);
      return;
    }
    ClientstepTwins twins = new ClientstepTwins(w, classes);
    Path evidence = w.root.resolve(ClientstepWorkspace.EVIDENCE);
    if (selector.equals("verify") || selector.equals("freeze")) {
      for (Path script : evidenceScripts())
        evidence(twins, script, selector.equals("freeze"));
    } else if (selector.startsWith("verify:") || selector.startsWith("freeze:")) {
      Path script = evidence.resolve(selector.substring(7) + ".script");
      require(Files.isRegularFile(script), "evidence script not found: " + script);
      evidence(twins, script, selector.startsWith("freeze:"));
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
      } else {
        script = evidence.resolve(selector + ".script");
      }
      require(Files.isRegularFile(script), "script not found: " + script);
      String sha = twins.agree(script);
      System.out.println("client lockstep: 4 processes (2 mapped, 2 official), twins MATCH, trace sha256 " + sha);
    }
    if (w.coverage)
      new ClientstepCoverage(w).report();
  }

  /** Pinned inputs: the official client JAR and the RetroMCP mappings the remap is built from. */
  private void inputs() throws Exception {
    Properties pins = new Properties();
    try (InputStream in = Files.newInputStream(w.root.resolve("smokes/controlled-client-tick/smoke.properties"))) {
      pins.load(in);
    }
    pin(w.workspace.resolve("jars/minecraft.jar"), pins.getProperty("client.jar.sha256"));
    pin(w.workspace.resolve("conf/mappings.tiny"), pins.getProperty("mappings.tiny.sha256"));
    require(Files.isRegularFile(w.workspace.resolve("minecraft/bin/net/minecraft/client/Minecraft.class")),
        "mapped client classes are missing; run the controlled-client-tick smoke once so RetroMCP recompiles them");
  }

  /** Checks (or with freeze, rewrites) NAME.sha256; "# clientstep: publish-trace" also publishes NAME.trace. */
  private void evidence(ClientstepTwins twins, Path script, boolean freeze) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    String sha = twins.agree(script);
    Path produced = w.out.resolve(name + ".trace");
    Path trace = script.resolveSibling(name + ".trace"), frozen = script.resolveSibling(name + ".sha256");
    boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
    if (freeze) {
      if (publish)
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      Files.writeString(frozen, sha + "\n", StandardCharsets.UTF_8);
      System.out.println("  froze " + name + ": " + sha);
      return;
    }
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + w.root.relativize(frozen));
    String expected = Files.readString(frozen, StandardCharsets.UTF_8).trim();
    require(expected.equals(sha), name + " diverged from its frozen sha256 " + expected + ": " + sha);
    require(!publish || Files.isRegularFile(trace) && Files.mismatch(trace, produced) == -1,
        "published " + w.root.relativize(trace) + " differs from the run");
    System.out.println("  " + name + ": 4 processes, twins MATCH, frozen sha256 " + sha + " ("
        + Files.readAllLines(produced).size() + " lines)");
  }

  private void pin(Path file, String expected) throws Exception {
    require(Files.isRegularFile(file), "missing pinned input " + file);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(file));
    require(sha.equals(expected), "pinned input drifted: " + file + " " + sha);
  }

  private List<Path> evidenceScripts() throws IOException {
    try (Stream<Path> files = Files.list(w.root.resolve(ClientstepWorkspace.EVIDENCE))) {
      List<Path> scripts = new ArrayList<>(files.filter(path -> path.toString().endsWith(".script"))
          .sorted().toList());
      require(!scripts.isEmpty(), "no evidence scripts under " + ClientstepWorkspace.EVIDENCE);
      return scripts;
    }
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
