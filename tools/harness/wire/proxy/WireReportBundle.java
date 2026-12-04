import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads Lazuli playtest report bundles ({@code manifest.toml}, {@code start/}, {@code frames.tsv},
 * {@code events.bin}) into a replayable {@link Bundle} with exact pre-accept idle ticks, wire
 * seeds, connection lifecycle, and lossless C2S frames.
 */
final class WireReportBundle {
  private static final Pattern TOML_STR = Pattern.compile(
      "^\\s*([A-Za-z0-9_-]+)\\s*=\\s*\"(.*)\"\\s*$");
  private static final Pattern TOML_INT_ARR = Pattern.compile(
      "^\\s*([A-Za-z0-9_-]+)\\s*=\\s*\\[(.*)\\]\\s*$");
  private static final Pattern TICK_SUFFIX = Pattern.compile(" t=(\\d+) raw_sha256=");

  record ScheduledC2S(int tick, int conn, byte[] raw) {
  }

  record Bundle(
      Path sourceDir,
      Path startDir,
      String sessionId,
      String note,
      String levelName,
      String wireSeeds,
      boolean multi,
      int idleTicks,
      int endTick,
      int connectionCount,
      List<WireReportFrames.Frame> allFrames,
      List<ScheduledC2S> c2sSchedule,
      List<WireReportFrames.Lifecycle> lifecycle,
      Map<Integer, String> recordedEntityAliases,
      String recordedTrace,
      String expectedOfficialTrace,
      String expectedOfficialWorld,
      boolean isCase) {
  }

  private WireReportBundle() {
  }

  static Bundle loadReport(Path reportDir) throws Exception {
    Path dir = reportDir.toAbsolutePath().normalize();
    Path manifest = dir.resolve("manifest.toml");
    Path sessionToml = dir.resolve("session.toml");
    if (!Files.isRegularFile(manifest) && !Files.isRegularFile(sessionToml)) {
      throw new IOException("missing manifest.toml and session.toml in " + dir);
    }
    String toml = Files.isRegularFile(manifest)
        ? Files.readString(manifest, StandardCharsets.UTF_8)
        : Files.readString(sessionToml, StandardCharsets.UTF_8);
    String sessionId = firstNonEmpty(tomlString(toml, "session"), tomlString(toml, "id"),
        dir.getFileName().toString());
    String note = firstNonEmpty(tomlString(toml, "note"), "", "");
    String levelName = firstNonEmpty(tomlString(toml, "level-name"), "world", "world");
    String wireSeeds = tomlSeeds(toml);
    if (wireSeeds == null && Files.isRegularFile(sessionToml)) {
      wireSeeds = tomlSeeds(Files.readString(sessionToml, StandardCharsets.UTF_8));
    }
    if (wireSeeds != null) {
      validateSeeds(wireSeeds);
    }
    int[] window = tomlIntArray(toml, "window");
    Path startDir = dir.resolve("start");
    if (!Files.isDirectory(startDir)) {
      throw new IOException("missing start/ snapshot in " + dir);
    }
    Path framesFile = dir.resolve("wire/frames.tsv");
    if (!Files.isRegularFile(framesFile)) {
      throw new IOException("missing wire/frames.tsv in " + dir);
    }
    List<WireReportFrames.Frame> allFrames = WireReportFrames.readFramesTsv(framesFile);
    boolean multi = allFrames.stream().anyMatch(f -> !f.tag().isEmpty());
    Path eventsBin = dir.resolve("events.bin");
    List<WireReportFrames.Lifecycle> lifecycle;
    int endTick = window != null && window.length >= 2 ? window[1] : 0;
    if (Files.isRegularFile(eventsBin)) {
      WireReportFrames.ParsedEvents parsed = WireReportFrames.readEventsBin(eventsBin);
      lifecycle = parsed.lifecycle();
      if (endTick <= 0) {
        endTick = parsed.maxTick();
      }
    } else {
      lifecycle = WireReportFrames.deriveLifecycle(allFrames, multi);
      if (endTick <= 0) {
        endTick = allFrames.stream().mapToInt(WireReportFrames.Frame::tick).max().orElse(0);
      }
    }
    String recordedTrace = loadRecordedTrace(dir, allFrames, multi, endTick);
    return buildBundle(dir, startDir, sessionId, note, levelName, wireSeeds, multi, endTick,
        allFrames, lifecycle, recordedTrace, null, null, false);
  }

  static Bundle buildBundle(Path dir, Path startDir, String sessionId, String note,
      String levelName, String wireSeeds, boolean multi, int endTick,
      List<WireReportFrames.Frame> allFrames, List<WireReportFrames.Lifecycle> lifecycle,
      String recordedTrace, String officialTrace, String officialWorld, boolean isCase)
      throws IOException {
    List<WireReportFrames.Lifecycle> accepts = new ArrayList<>();
    for (WireReportFrames.Lifecycle ev : lifecycle) {
      if ("ACCEPT".equals(ev.kind())) {
        accepts.add(ev);
      }
    }
    accepts.sort(Comparator.comparingInt(WireReportFrames.Lifecycle::tick));
    if (accepts.isEmpty()) {
      throw new IOException("report has no connections to replay in " + dir);
    }
    int idleTicks = accepts.get(0).tick();
    List<ScheduledC2S> c2s = new ArrayList<>();
    for (WireReportFrames.Frame f : allFrames) {
      if (!WireDecoder.C2S.equals(f.dir()) || f.tick() > endTick) {
        continue;
      }
      c2s.add(new ScheduledC2S(f.tick(), resolveConnection(f, accepts, multi), f.raw()));
    }
    Map<Integer, String> aliases = WireReportFrames.recordedEntityAliases(
        allFrames, multi, endTick);
    return new Bundle(dir, startDir, sessionId, note, levelName, wireSeeds, multi, idleTicks,
        endTick, accepts.size(), allFrames, c2s, lifecycle, aliases, recordedTrace,
        officialTrace, officialWorld, isCase);
  }

  private static int resolveConnection(WireReportFrames.Frame f,
      List<WireReportFrames.Lifecycle> accepts, boolean multi) {
    if (multi) {
      return "C2".equals(f.tag()) ? 1 : 0;
    }
    int chosen = accepts.get(0).conn();
    for (WireReportFrames.Lifecycle acc : accepts) {
      if (acc.tick() < f.tick()) {
        chosen = acc.conn();
      }
    }
    return chosen;
  }

  private static String loadRecordedTrace(Path dir, List<WireReportFrames.Frame> allFrames,
      boolean multi, int endTick) throws IOException {
    Path traceFile = dir.resolve("wire/session.trace");
    if (Files.isRegularFile(traceFile)) {
      String text = Files.readString(traceFile, StandardCharsets.UTF_8);
      if (!hasTickAfter(text, endTick)) {
        return text;
      }
    }
    return WireReportFrames.normalizeFrames(allFrames, multi, endTick).traceText;
  }

  private static boolean hasTickAfter(String traceText, int endTick) {
    Matcher m = TICK_SUFFIX.matcher(traceText);
    while (m.find()) {
      if (Integer.parseInt(m.group(1)) > endTick) {
        return true;
      }
    }
    return false;
  }

  static void validateSeeds(String text) {
    String[] parts = text.split(",");
    if (parts.length != 6) {
      throw new IllegalArgumentException("wire.seeds needs six values: " + text);
    }
    for (String p : parts) {
      Long.parseLong(p.trim());
    }
  }

  private static String firstNonEmpty(String a, String b, String fallback) {
    if (a != null && !a.isEmpty()) {
      return a;
    }
    return b != null && !b.isEmpty() ? b : fallback;
  }

  private static String tomlString(String text, String key) {
    for (String line : text.split("\n")) {
      Matcher m = TOML_STR.matcher(line);
      if (m.matches() && key.equals(m.group(1))) {
        return unescapeToml(m.group(2));
      }
    }
    return null;
  }

  private static String tomlSeeds(String text) {
    for (String line : text.split("\n")) {
      Matcher m = TOML_INT_ARR.matcher(line);
      if (m.matches() && "wire-seeds".equals(m.group(1))) {
        return m.group(2).replace(" ", "");
      }
    }
    return null;
  }

  private static int[] tomlIntArray(String text, String key) {
    for (String line : text.split("\n")) {
      Matcher m = TOML_INT_ARR.matcher(line);
      if (m.matches() && key.equals(m.group(1))) {
        String body = m.group(2).trim();
        if (body.isEmpty()) {
          return new int[0];
        }
        String[] parts = body.split(",");
        int[] values = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
          values[i] = Integer.parseInt(parts[i].trim());
        }
        return values;
      }
    }
    return null;
  }

  private static String unescapeToml(String raw) {
    StringBuilder sb = new StringBuilder(raw.length());
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if (c == '\\' && i + 1 < raw.length()) {
        char n = raw.charAt(++i);
        if (n == 'u' && i + 4 < raw.length()) {
          sb.append((char) Integer.parseInt(raw.substring(i + 1, i + 5), 16));
          i += 4;
        } else {
          sb.append(n == 'n' ? '\n' : n == 'r' ? '\r' : n == 't' ? '\t' : n);
        }
      } else {
        sb.append(c);
      }
    }
    return sb.toString();
  }
}
