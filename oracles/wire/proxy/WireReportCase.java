import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;

/**
 * Persistence for frozen playtest regression cases ({@code case.properties}, {@code start/},
 * {@code frames.tsv}, {@code events.tsv}, official trace and world state) and clean server
 * run-directory preparation from {@code start/}.
 */
final class WireReportCase {
  private WireReportCase() {
  }

  static WireReportBundle.Bundle loadCase(Path caseDir) throws Exception {
    Path dir = caseDir.toAbsolutePath().normalize();
    Path propsFile = dir.resolve("case.properties");
    if (!Files.isRegularFile(propsFile)) {
      throw new IOException("missing case.properties in " + dir);
    }
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(propsFile)) {
      props.load(in);
    }
    if (!"wire-regression-case 1".equals(props.getProperty("format"))) {
      throw new IOException("unsupported regression case format in " + propsFile);
    }
    String sessionId = props.getProperty("session", dir.getFileName().toString());
    String note = props.getProperty("note", "");
    String levelName = props.getProperty("level.name", "world");
    String wireSeeds = props.getProperty("wire.seeds", "").trim();
    if (wireSeeds.isEmpty()) {
      wireSeeds = null;
    } else {
      WireReportBundle.validateSeeds(wireSeeds);
    }
    boolean multi = Boolean.parseBoolean(props.getProperty("multi", "false"));
    int endTick = Integer.parseInt(props.getProperty("end.tick", "0"));
    Path startDir = dir.resolve("start");
    List<WireReportFrames.Frame> allFrames = WireReportFrames.readFramesTsv(
        dir.resolve("frames.tsv"));
    Path eventsTsv = dir.resolve("events.tsv");
    List<WireReportFrames.Lifecycle> lifecycle = Files.isRegularFile(eventsTsv)
        ? WireReportFrames.readEventsTsv(eventsTsv)
        : WireReportFrames.deriveLifecycle(allFrames, multi);
    String officialTrace = readChecked(dir.resolve("official-session.trace"),
        dir.resolve("official-session.sha256"));
    String officialWorld = readChecked(dir.resolve("official-world-state.txt"),
        dir.resolve("official-world-state.sha256"));
    return WireReportBundle.buildBundle(dir, startDir, sessionId, note, levelName, wireSeeds,
        multi, endTick, allFrames, lifecycle, null, officialTrace, officialWorld, true);
  }

  static void writeFrozenCase(Path caseDir, WireReportBundle.Bundle report, String officialTrace,
      String officialWorld, String judgement, boolean diverged) throws Exception {
    Path dir = caseDir.toAbsolutePath().normalize();
    WireEvidence.deleteTree(dir);
    Files.createDirectories(dir);
    Path startOut = dir.resolve("start");
    WireServerHandle.copyTree(report.startDir(), startOut);
    stripDebugTable(startOut.resolve("lazuli-server.toml"));
    WireReportFrames.writeFramesTsv(dir.resolve("frames.tsv"), report.allFrames(),
        report.endTick());
    WireReportFrames.writeEventsTsv(dir.resolve("events.tsv"), report.lifecycle());
    String traceSha = HexDigest.sha256Hex(officialTrace.getBytes(StandardCharsets.UTF_8));
    String worldSha = HexDigest.sha256Hex(officialWorld.getBytes(StandardCharsets.UTF_8));
    String recSha = report.recordedTrace() != null
        ? HexDigest.sha256Hex(report.recordedTrace().getBytes(StandardCharsets.UTF_8)) : "";
    Files.writeString(dir.resolve("official-session.trace"), officialTrace,
        StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("official-session.sha256"), traceSha + "\n",
        StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("official-world-state.txt"), officialWorld,
        StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("official-world-state.sha256"), worldSha + "\n",
        StandardCharsets.UTF_8);
    Files.writeString(dir.resolve("judgement.txt"), judgement, StandardCharsets.UTF_8);
    StringBuilder props = new StringBuilder();
    props.append("format=wire-regression-case 1\n");
    props.append("game=b1.7.3\n");
    props.append("protocol=14\n");
    props.append("session=").append(report.sessionId()).append('\n');
    props.append("note=").append(report.note().replace('\n', ' ')).append('\n');
    props.append("level.name=").append(report.levelName()).append('\n');
    if (report.wireSeeds() != null) {
      props.append("wire.seeds=").append(report.wireSeeds()).append('\n');
    }
    props.append("multi=").append(report.multi()).append('\n');
    props.append("idle.ticks=").append(report.idleTicks()).append('\n');
    props.append("end.tick=").append(report.endTick()).append('\n');
    props.append("connections=").append(report.connectionCount()).append('\n');
    props.append("official.trace.sha256=").append(traceSha).append('\n');
    props.append("official.world.sha256=").append(worldSha).append('\n');
    props.append("recorded.trace.sha256=").append(recSha).append('\n');
    props.append("verdict=").append(diverged ? "DIVERGED" : "MATCH").append('\n');
    Files.writeString(dir.resolve("case.properties"), props.toString(), StandardCharsets.UTF_8);
  }

  static void prepareRunDir(Path startDir, Path runDir, String levelName, int port,
      boolean stripDebugToml) throws IOException {
    WireEvidence.deleteTree(runDir);
    Files.createDirectories(runDir);
    WireServerHandle.copyTree(startDir, runDir);
    String level = levelName == null || levelName.isEmpty() ? "world" : levelName;
    Path worldDir = runDir.resolve("world");
    if (!"world".equals(level) && Files.isDirectory(worldDir)) {
      Files.move(worldDir, runDir.resolve(level));
    }
    Path propsFile = runDir.resolve("server.properties");
    String raw = Files.isRegularFile(propsFile)
        ? Files.readString(propsFile, StandardCharsets.UTF_8) : "";
    boolean hasLevel = false;
    boolean hasOnline = false;
    StringBuilder out = new StringBuilder();
    for (String line : raw.split("\n")) {
      String clean = line.endsWith("\r") ? line.substring(0, line.length() - 1) : line;
      if (clean.startsWith("server-port=") || clean.startsWith("server-ip=")) {
        continue;
      }
      if (clean.startsWith("level-name=")) {
        hasLevel = true;
      } else if (clean.startsWith("online-mode=")) {
        hasOnline = true;
      }
      if (!clean.isEmpty()) {
        out.append(clean).append('\n');
      }
    }
    if (!hasLevel) {
      out.append("level-name=").append(level).append('\n');
    }
    if (!hasOnline) {
      out.append("online-mode=false\n");
    }
    out.append("server-ip=127.0.0.1\n");
    out.append("server-port=").append(port).append('\n');
    Files.writeString(propsFile, out.toString(), StandardCharsets.UTF_8);
    if (stripDebugToml) {
      stripDebugTable(runDir.resolve("lazuli-server.toml"));
    }
  }

  static void stripDebugTable(Path tomlFile) throws IOException {
    if (!Files.isRegularFile(tomlFile)) {
      return;
    }
    StringBuilder out = new StringBuilder();
    boolean inDebug = false;
    for (String line : Files.readAllLines(tomlFile, StandardCharsets.UTF_8)) {
      String trimmed = line.trim();
      if (trimmed.startsWith("[")) {
        inDebug = trimmed.equals("[debug]") || trimmed.startsWith("[debug.");
      }
      if (!inDebug) {
        out.append(line).append('\n');
      }
    }
    Files.writeString(tomlFile, out.toString(), StandardCharsets.UTF_8);
  }

  private static String readChecked(Path file, Path shaFile) throws Exception {
    String text = Files.readString(file, StandardCharsets.UTF_8);
    String expected = Files.readString(shaFile, StandardCharsets.UTF_8).trim();
    String actual = HexDigest.sha256Hex(text.getBytes(StandardCharsets.UTF_8));
    if (!expected.equals(actual)) {
      throw new IllegalStateException("frozen " + file.getFileName() + " SHA-256 mismatch: "
          + actual + " != " + expected);
    }
    return text;
  }
}
