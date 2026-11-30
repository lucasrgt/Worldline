import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Client lockstep runner, started by ClientLockstep.java: parses {@code --game <b1.7.3|1.2.5>},
 * checks pinned inputs, builds twins, and verifies, freezes, or runs the selected scripts.
 */
public final class ClientstepRunner {
  private final ClientstepWorkspace w;

  private ClientstepRunner(ClientstepGame game) {
    w = new ClientstepWorkspace(game);
  }

  public static void main(String[] arguments) {
    try {
      String gameId = "b1.7.3";
      String selector = null;
      for (int i = 0; i < arguments.length; i++) {
        if ("--game".equals(arguments[i]) && i + 1 < arguments.length) {
          gameId = arguments[++i];
        } else if (selector == null) {
          selector = arguments[i];
        } else {
          throw new IllegalArgumentException(
              "usage: ClientLockstep [--game b1.7.3|1.2.5] verify|freeze|run|NAME|generate-SEED");
        }
      }
      if (selector == null) {
        throw new IllegalArgumentException(
            "usage: ClientLockstep [--game b1.7.3|1.2.5] verify|freeze|run|NAME|generate-SEED");
      }
      new ClientstepRunner(ClientstepGame.of(gameId)).execute(selector);
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private void execute(String selector) throws Exception {
    require(javaFeature() == 21, "the client lockstep is pinned to JDK 21 (HashMap order)");
    require(Files.isDirectory(w.root.resolve(ClientstepWorkspace.HOME)),
        "run from the Worldline repository root");
    Files.createDirectories(w.out);
    inputs();
    Path classes = new ClientstepBuild(w).build();
    ClientstepTwins twins = new ClientstepTwins(w, classes);
    Path evidence = w.game.evidence(w.root);
    if (selector.equals("verify") || selector.equals("freeze")) {
      for (Path script : evidenceScripts(evidence)) {
        evidence(twins, script, selector.equals("freeze"));
      }
    } else if (selector.startsWith("verify:") || selector.startsWith("freeze:")) {
      Path script = evidence.resolve(selector.substring(7) + ".script");
      require(Files.isRegularFile(script), "evidence script not found: " + script);
      evidence(twins, script, selector.startsWith("freeze:"));
    } else {
      Path script;
      if (selector.startsWith("generate-")) {
        require(!w.game.is125(), "generate-SEED is only implemented for b1.7.3");
        String[] parts = selector.split("-");
        require(parts.length == 2 || parts.length == 3, "use generate-SEED or generate-SEED-TICKS");
        String ticks = parts.length == 3 ? parts[2] : "1500";
        script = w.out.resolve("generated-" + parts[1] + ".script");
        w.run(Arrays.asList(ClientstepWorkspace.java("java"), "-Xmx1g", "-cp",
            classes.resolve("launcher").toString(), "ClientstepScripts", parts[1], ticks,
            script.toString(), "mixed", "frames"), 60);
        System.out.println("  generated script: " + w.root.relativize(script));
      } else if (selector.equals("run")) {
        String path = System.getenv("CLIENTSTEP_SCRIPT");
        require(path != null && !path.trim().isEmpty(), "run needs CLIENTSTEP_SCRIPT=PATH");
        script = w.root.resolve(path).normalize();
      } else {
        script = evidence.resolve(selector + ".script");
      }
      require(Files.isRegularFile(script), "script not found: " + script);
      String sha = twins.agree(script);
      System.out.println("client lockstep (" + w.game.id
          + "): 4 processes (2 mapped, 2 official), twins MATCH, trace sha256 " + sha);
    }
    if (w.coverage) {
      new ClientstepCoverage(w).report();
    }
  }

  /** Pinned inputs: official client JAR, RetroMCP mappings, and recompiled mapped client. */
  private void inputs() throws Exception {
    if (!w.game.is125()) {
      Properties pins = new Properties();
      try (InputStream in = Files.newInputStream(
          w.root.resolve("smokes/controlled-client-tick/smoke.properties"))) {
        pins.load(in);
      }
      pin(w.workspace.resolve("jars/minecraft.jar"), pins.getProperty("client.jar.sha256"));
      pin(w.workspace.resolve("conf/mappings.tiny"), pins.getProperty("mappings.tiny.sha256"));
    } else {
      w.officialJar();
      require(Files.isRegularFile(w.workspace.resolve("conf/mappings.tiny")),
          "missing 1.2.5 RetroMCP conf/mappings.tiny");
    }
    require(Files.isRegularFile(
        w.workspace.resolve("minecraft/bin/net/minecraft/client/Minecraft.class")),
        "mapped client classes are missing under " + w.workspace);
  }

  /** Checks (or freezes) NAME.sha256; "# clientstep: publish-trace" publishes NAME.trace. */
  private void evidence(ClientstepTwins twins, Path script, boolean freeze) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    String sha = twins.agree(script);
    Path produced = w.out.resolve(name + ".trace");
    Path trace = script.resolveSibling(name + ".trace");
    Path frozen = script.resolveSibling(name + ".sha256");
    boolean publish = Files.readAllLines(script).contains("# clientstep: publish-trace");
    if (freeze) {
      if (publish) {
        Files.copy(produced, trace, StandardCopyOption.REPLACE_EXISTING);
      }
      ClientstepWorkspace.writeUtf8(frozen, sha + "\n");
      System.out.println("  froze " + name + ": " + sha);
      return;
    }
    require(Files.isRegularFile(frozen), "frozen hash is missing: " + w.root.relativize(frozen));
    String expected = ClientstepWorkspace.readUtf8(frozen).trim();
    require(expected.equals(sha),
        name + " diverged from its frozen sha256 " + expected + ": " + sha);
    require(!publish || Files.isRegularFile(trace) && ClientstepWorkspace.sameBytes(trace, produced),
        "published " + w.root.relativize(trace) + " differs from the run");
    System.out.println("  " + name + ": 4 processes, twins MATCH, frozen sha256 " + sha + " ("
        + Files.readAllLines(produced).size() + " lines)");
  }

  private void pin(Path file, String expected) throws Exception {
    require(Files.isRegularFile(file), "missing pinned input " + file);
    String sha = HexDigest.sha256Hex(Files.readAllBytes(file));
    require(sha.equals(expected), "pinned input drifted: " + file + " " + sha);
  }

  private List<Path> evidenceScripts(Path evidenceDir) throws IOException {
    try (Stream<Path> files = Files.list(evidenceDir)) {
      List<Path> scripts = new ArrayList<Path>(files
          .filter(path -> path.toString().endsWith(".script"))
          .sorted().collect(Collectors.toList()));
      Collections.sort(scripts);
      require(!scripts.isEmpty(), "no evidence scripts under " + evidenceDir);
      return scripts;
    }
  }

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "");
    return Integer.parseInt(spec.startsWith("1.") ? spec.substring(2) : spec);
  }

  private static void require(boolean condition, String message) {
    ClientstepWorkspace.require(condition, message);
  }
}
