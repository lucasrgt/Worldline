import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Sequential dual-run executor for the mod-scoped Minecraft 1.2.5 (Protocol 29) smoke suite.
 * Every scenario executes TWICE sequentially (1 game JVM at a time) against the untouched
 * official 1.2.5 server JAR and fails hard if Run 1 SHA-256 != Run 2 SHA-256.
 */
public final class Protocol29Runner {
  private Protocol29Runner() {
  }

  public static void main(String[] arguments) {
    try {
      if (arguments.length < 5) {
        throw new IllegalArgumentException(
            "expected <root> <workDir> <serverJar> <expectedSha> <mode> "
                + "[--variant <id>] [--scenario <id>]");
      }
      Path root = Paths.get(arguments[0]);
      Path workDir = Paths.get(arguments[1]);
      Path serverJar = Paths.get(arguments[2]);
      String expectedSha = arguments[3];
      String mode = arguments[4];
      String variant = parseOption(arguments, "--variant", "vanilla");
      String only = parseOption(arguments, "--scenario", null);
      Protocol29Digest.requireVerifyMode("verify".equals(mode), mode);

      String actualSha = Protocol29Digest.sha256File(serverJar);
      if (!expectedSha.equals(actualSha)) {
        throw new IllegalStateException(
            "official 1.2.5 server JAR SHA-256 mismatch: " + actualSha + " != " + expectedSha);
      }
      if ("selftest".equals(mode)) {
        runSelfTest();
        return;
      }
      if ("forge-1.2.5".equals(variant)) {
        Protocol29Server.configureForge(root);
      }
      if (mode.startsWith("sensitivity-")) {
        String id = mode.substring("sensitivity-".length());
        List<Protocol29Scenario.Spec> one = selectScenarios(variant, id);
        Protocol29Sensitivity.run(root, workDir, serverJar, one.get(0));
        return;
      }
      String manifestKey = "1.2.5/" + variant + "/protocol";
      Path evDir = root.resolve("evidence").resolve(manifestKey);
      List<Protocol29Scenario.Spec> specs = selectScenarios(variant, only);
      if ("dry-run".equals(mode)) {
        runDryRun(workDir, serverJar, specs);
      } else if ("verify".equals(mode)) {
        runVerify(root, workDir, serverJar, manifestKey, evDir, specs, only);
      } else if ("freeze".equals(mode)) {
        if (only != null || !Protocol29Digest.twinRecords()) {
          throw new IllegalStateException(
              "freeze requires the full suite on the canonical game JDK or JDK 21");
        }
        runFreeze(root, workDir, serverJar, actualSha, variant, manifestKey, evDir, specs);
      } else if ("coverage".equals(mode)) {
        Protocol29Coverage.run(root, workDir, serverJar,
            Protocol29Server.activeExtraClassFiles(), specs);
      } else {
        throw new IllegalArgumentException("unknown mode: " + mode);
      }
    } catch (Exception error) {
      System.err.println("protocol29 runner failed: " + error.getMessage());
      error.printStackTrace(System.err);
      System.exit(1);
    }
  }

  private static List<Protocol29Scenario.Spec> selectScenarios(String variant, String only) {
    List<Protocol29Scenario.Spec> all = Protocol29Catalog.forVariant(variant);
    if (only == null) {
      return all;
    }
    List<Protocol29Scenario.Spec> out = new ArrayList<Protocol29Scenario.Spec>();
    for (Protocol29Scenario.Spec s : all) {
      if (s.id.equals(only)) {
        out.add(s);
      }
    }
    if (out.isEmpty()) {
      throw new IllegalArgumentException("unknown --scenario: " + only);
    }
    return out;
  }

  private static String parseOption(String[] args, String flag, String fallback) {
    for (int i = 5; i < args.length; i++) {
      if (flag.equals(args[i]) && i + 1 < args.length) {
        return args[i + 1];
      }
    }
    return fallback;
  }

  private static DualResult executeRuns(Path workDir, Path serverJar,
      Protocol29Scenario.Spec spec, int runs) throws Exception {
    long startMs = System.currentTimeMillis();
    Protocol29Scenario.Outcome run1 = spec.runner.run(workDir, serverJar);
    String sha1 = Protocol29Digest.sha256Text(run1.trace);
    if (runs >= 2) {
      Protocol29Scenario.Outcome run2 = spec.runner.run(workDir, serverJar);
      String sha2 = Protocol29Digest.sha256Text(run2.trace);
      if (!sha1.equals(sha2) || !run1.trace.equals(run2.trace)
          || !run1.signal.equals(run2.signal)) {
        throw new IllegalStateException("nondeterminism in " + spec.id
            + ": run1=" + sha1 + " != run2=" + sha2
            + "\n--- RUN 1 ---\n" + run1.trace + "--- RUN 2 ---\n" + run2.trace);
      }
    }
    return new DualResult(spec, run1.trace, run1.signal, sha1,
        System.currentTimeMillis() - startMs);
  }

  private static void runDryRun(Path workDir, Path serverJar, List<Protocol29Scenario.Spec> specs)
      throws Exception {
    System.out.println("Protocol 29 dry-run (" + specs.size() + " scenarios, 2 sequential runs each)");
    for (Protocol29Scenario.Spec spec : specs) {
      DualResult res = executeRuns(workDir, serverJar, spec, 2);
      System.out.println("  [2/2 MATCH] " + spec.id + " (" + spec.pillar + ") sha256="
          + res.sha256 + " (" + res.elapsedMs + "ms) " + res.signal);
    }
    System.out.println("Protocol 29 dry-run passed: " + specs.size() + "/" + specs.size()
        + " scenarios 2/2 byte-identical");
  }

  private static void runVerify(Path root, Path workDir, Path serverJar, String manifestKey,
      Path evDir, List<Protocol29Scenario.Spec> specs, String only) throws Exception {
    boolean fast = Protocol29Digest.fastMode();
    boolean custom = Protocol29Digest.twinCustom();
    int runs = fast ? 1 : 2;
    Path outTraces = custom ? Files.createDirectories(workDir.resolve("traces")) : null;
    Map<String, String[]> frozen = loadSuiteTsv(evDir.resolve("suite.tsv"));
    Map<String, String> digests = new LinkedHashMap<String, String>();
    List<String> diffs = new ArrayList<String>();
    Map<String, String> observed = new LinkedHashMap<String, String>();
    Map<String, String> differ = new LinkedHashMap<String, String>();
    System.out.println("Protocol 29 verify (" + specs.size() + " scenarios, "
        + runs + " sequential run" + (runs == 1 ? "" : "s") + " each"
        + (fast ? ", mode=fast" : "") + ")");
    for (Protocol29Scenario.Spec spec : specs) {
      DualResult res = executeRuns(workDir, serverJar, spec, runs);
      if (outTraces != null) {
        Files.write(outTraces.resolve(spec.id + ".txt"), res.trace.getBytes(StandardCharsets.UTF_8));
      }
      String[] row = frozen.get(spec.id);
      if (row == null) {
        throw new IllegalStateException("missing frozen suite.tsv row for " + spec.id);
      }
      Path tracePath = evDir.resolve("traces").resolve(spec.id + ".txt");
      String frozenTrace = new String(Files.readAllBytes(tracePath), StandardCharsets.UTF_8);
      observed.put(spec.id, res.sha256);
      if (!res.sha256.equals(row[1]) || !res.signal.equals(row[2]) || !res.trace.equals(frozenTrace)) {
        diffs.add(spec.id); // every scenario still runs; the verify fails after the last one
        differ.put(spec.id, row[1]);
        System.out.println("  [DIFF jdk" + Protocol29Digest.twinMajor() + " " + runs + "/" + runs + " MATCH] "
            + spec.id + " sha256=" + res.sha256 + " frozen=" + row[1] + " (" + res.elapsedMs + "ms)");
        continue;
      }
      digests.put(spec.id, res.sha256);
      System.out.println("  [VERIFIED " + runs + "/" + runs + "] " + spec.id
          + " sha256=" + res.sha256 + " (" + res.elapsedMs + "ms)");
    }
    Protocol29Digest.writeObserved(root, manifestKey, "verify", observed, differ);
    if (!diffs.isEmpty()) {
      throw new IllegalStateException("protocol29 jdk" + Protocol29Digest.twinMajor() + ": "
          + diffs.size() + " scenario(s) differed from their frozen evidence: " + diffs);
    }
    if (!fast && Protocol29Digest.twinRecords() && only == null) {
      Protocol29Digest.writeReceipt(root, manifestKey, "verify",
          specs.size() + "/" + specs.size() + " scenarios, 2/2 official MATCH", digests);
    }
    System.out.println("Protocol 29 verify passed: " + specs.size() + "/" + specs.size()
        + " scenarios matched frozen evidence"
        + (fast ? " (mode=fast, 1 official run each)" : ""));
  }

  private static void runFreeze(Path root, Path workDir, Path serverJar, String serverSha,
      String variant, String manifestKey, Path evDir, List<Protocol29Scenario.Spec> specs)
      throws Exception {
    Path tracesDir = evDir.resolve("traces");
    Files.createDirectories(tracesDir);
    StringBuilder tsv = new StringBuilder();
    tsv.append("# Protocol 29 suite (1.2.5, " + variant
        + ", mod-scoped): frozen official signals and digests.\n");
    tsv.append("# Every row ran twice sequentially against official minecraft-1.2.5-server.jar.\n");
    tsv.append("scenario\tpillar\tsignature\tsignal\n");

    Map<String, String> digests = new LinkedHashMap<String, String>();
    System.out.println("Protocol 29 freeze (" + specs.size() + " scenarios, 2 sequential runs each)");
    for (Protocol29Scenario.Spec spec : specs) {
      DualResult res = executeRuns(workDir, serverJar, spec, 2);
      Files.write(tracesDir.resolve(spec.id + ".txt"),
          res.trace.getBytes(StandardCharsets.UTF_8));
      tsv.append(spec.id).append('\t').append(spec.pillar).append('\t')
          .append(res.sha256).append('\t').append(res.signal).append('\n');
      digests.put(spec.id, res.sha256);
      System.out.println("  [FROZEN 2/2] " + spec.id + " sha256=" + res.sha256
          + " (" + res.elapsedMs + "ms)");
    }
    byte[] tsvBytes = tsv.toString().getBytes(StandardCharsets.UTF_8);
    Files.write(evDir.resolve("suite.tsv"), tsvBytes);
    String suiteSha = Protocol29Digest.sha256(tsvBytes);
    String receipt = "schema=1\n"
        + "game=1.2.5\n"
        + "variant=" + variant + "\n"
        + "domain=protocol\n"
        + "suite.sha256=" + suiteSha + "\n"
        + "official.server.sha256=" + serverSha + "\n"
        + "jdk=" + System.getProperty("java.runtime.version", "21") + "\n"
        + "game.jdk=" + Protocol29Digest.twinVersion() + "\n"
        + "scenarios=" + specs.size() + "\n"
        + "runs.per.scenario=2\n"
        + "passed=" + specs.size() + "\n"
        + "failed=0\n";
    Files.write(evDir.resolve("receipt.properties"), receipt.getBytes(StandardCharsets.UTF_8));
    Protocol29Digest.writeObserved(root, manifestKey, "freeze", digests,
        java.util.Collections.<String, String>emptyMap());
    Protocol29Digest.writeReceipt(root, manifestKey, "freeze",
        specs.size() + "/" + specs.size() + " scenarios, 2/2 official MATCH", digests);
    System.out.println("Protocol 29 freeze wrote " + evDir + " (suite.sha256=" + suiteSha + ")");
  }

  private static Map<String, String[]> loadSuiteTsv(Path path) throws IOException {
    Map<String, String[]> rows = new LinkedHashMap<String, String[]>();
    for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
      if (line.isEmpty() || line.startsWith("#") || line.startsWith("scenario\t")) {
        continue;
      }
      String[] cols = line.split("\t", 4);
      if (cols.length != 4) {
        throw new IOException("malformed suite.tsv row: " + line);
      }
      rows.put(cols[0], new String[] {cols[1], cols[2], cols[3]});
    }
    return rows;
  }

  private static void runSelfTest() throws Exception {
    ByteArrayOutputStream baos = new ByteArrayOutputStream();
    DataOutputStream dos = new DataOutputStream(baos);
    // CustomPayload round-trip
    Protocol29WireWrite.sendCustomPayload(dos, "REGISTER", 5, new byte[] {'F', 'o', 'r', 'g', 'e'});
    // Enchanted ItemStack GZIP-NBT inside SetSlot 0x67
    Protocol29Packet.ItemSlot sword = Protocol29WireWrite.enchantedItem(276, 1, 0, 16, 5);
    dos.writeByte(0x67);
    dos.writeByte(1);
    dos.writeShort(0);
    Protocol29WireWrite.writeItemStack(dos, sword);
    // TileEntityData 0x84
    dos.writeByte(0x84);
    dos.writeInt(10);
    dos.writeShort(4);
    dos.writeInt(-2);
    dos.writeByte(1);
    dos.writeInt(90);
    dos.writeInt(0);
    dos.writeInt(0);
    dos.flush();

    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(baos.toByteArray()));
    Protocol29Packet p1 = Protocol29Codec.readPacket(dis);
    Protocol29Packet p2 = Protocol29Codec.readPacket(dis);
    Protocol29Packet p3 = Protocol29Codec.readPacket(dis);
    Protocol29Scenario.require(p1.id == 0xFA && "REGISTER".equals(p1.strAt(0))
        && p1.bytes.length == 5, "0xFA selftest failed");
    Protocol29Scenario.require(p2.id == 0x67 && sword.nbtRawSha.equals(p2.items.get(0).nbtRawSha),
        "0x67 GZIP-NBT selftest failed");
    Protocol29Scenario.require(p3.id == 0x84 && p3.intAt(3) == 1 && p3.intAt(4) == 90,
        "0x84 TileEntityData selftest failed");
    System.out.println("Protocol 29 codec selftest passed (0xFA, 0x67+NBT, 0x84)");
  }

  private static final class DualResult {
    final Protocol29Scenario.Spec spec;
    final String trace;
    final String signal;
    final String sha256;
    final long elapsedMs;

    DualResult(Protocol29Scenario.Spec spec, String trace, String signal, String sha256,
        long elapsedMs) {
      this.spec = spec;
      this.trace = trace;
      this.signal = signal;
      this.sha256 = sha256;
      this.elapsedMs = elapsedMs;
    }
  }
}
