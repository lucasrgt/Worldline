import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * CLI orchestrator for the Milestone M6 Render &amp; GUI Oracle:
 * {@code scenes}, {@code dump [scene]}, {@code freeze [scene]}, and {@code verify [scene]}.
 */
public final class RenderRunner {
  private final Path root;
  private final Path scenesDir;
  private final Path evidenceDir;
  private final Path workDir;

  private RenderRunner(Path root) {
    this.root = root;
    this.scenesDir = root.resolve("tools/harness/render/scenes");
    this.evidenceDir = root.resolve("evidence/b1.7.3/vanilla/rendering");
    this.workDir = root.resolve(".worldline/render");
  }

  public static void main(String[] arguments) {
    try {
      Path root = Path.of("").toAbsolutePath().normalize();
      new RenderRunner(root).run(arguments);
    } catch (Exception error) {
      System.err.println("render oracle error: " + error.getMessage());
      System.exit(1);
    }
  }

  private void run(String[] arguments) throws Exception {
    if (arguments.length < 1) {
      throw new IllegalArgumentException("usage: verify|freeze|scenes|dump|coverage"
          + "|coverage-official|options-verify|options-freeze|calibrate [scene...]");
    }
    String command = arguments[0];
    VerifyMode.require(command.equals("verify") || command.equals("options-verify"), command);
    if ("options-verify".equals(command)) {
      RenderOptionsRunner.run(root, workDir, evidenceDir, false);
      return;
    }
    if ("options-freeze".equals(command)) {
      RenderOptionsRunner.run(root, workDir, evidenceDir, true);
      return;
    }
    if ("calibrate".equals(command)) {
      RenderCalibrate.run(root, workDir, scenesDir, evidenceDir,
          List.of(arguments).subList(1, arguments.length));
      return;
    }
    if (command.startsWith("sensitivity-")) {
      RenderSensitivity.run(root, workDir, scenesDir, command);
      return;
    }
    List<String> filters = new ArrayList<>();
    for (int i = 1; i < arguments.length; i++) {
      filters.add(arguments[i]);
    }
    List<Path> scenes = discoverScenes(filters);
    switch (command) {
      case "scenes" -> listScenes(scenes);
      case "dump" -> runDump(scenes);
      case "freeze" -> runFourWay(scenes, true);
      case "verify" -> runFourWay(scenes, false);
      case "coverage" -> RenderCoverage.run(root, workDir, scenes);
      case "coverage-official" -> RenderOfficialCoverage.run(root, workDir, evidenceDir, scenes);
      default -> throw new IllegalArgumentException("unknown command: " + command);
    }
  }

  private void listScenes(List<Path> scenes) throws IOException {
    System.out.println("Render oracle scenes (" + scenes.size() + "):");
    for (Path scene : scenes) {
      String name = sceneName(scene);
      String world = readKey(scene, "world", "overworld");
      String graphics = readKey(scene, "graphics", "fancy");
      String time = readKey(scene, "time", "1000");
      String seq = readKey(scene, "sequence", "");
      if (seq.isEmpty()) {
        String weather = readKey(scene, "weather", "clear");
        String screen = readKey(scene, "screen", "none");
        System.out.printf("  %-24s world=%-9s graphics=%-5s time=%-5s weather=%-5s screen=%s%n",
            name, world, graphics, time, weather, screen);
      } else {
        System.out.printf("  %-24s world=%-9s graphics=%-5s time=%-5s sequence=(%s)%n",
            name, world, graphics, time, seq);
      }
    }
  }

  private void runDump(List<Path> scenes) throws Exception {
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    Path outDir = workDir.resolve("runs/dump");
    Path dumpDir = workDir.resolve("dump");
    Files.createDirectories(dumpDir);
    RenderProcess.runTwin(root, build, true, outDir, dumpDir, scenes, "official-dump");
    System.out.println("Dumped " + scenes.size() + " scene(s) under " + dumpDir);
    for (Path scene : scenes) {
      String name = sceneName(scene);
      String ev = Files.readString(outDir.resolve(name + ".evidence"), StandardCharsets.UTF_8);
      if (isSequenceEvidence(ev)) {
        System.out.println("  " + name + " " + field(ev, "sequence ")
            + " " + field(ev, "motion_summary ")
            + " dir=" + dumpDir.resolve(name));
      } else {
        System.out.println("  " + name + " rgba=" + field(ev, "rgba_sha256 ")
            + " non_black=" + field(ev, "non_black_pixels ")
            + " png=" + dumpDir.resolve(name + ".png"));
      }
    }
  }

  private void runFourWay(List<Path> scenes, boolean freeze) throws Exception {
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    if (freeze && !build.twin().recordsEvidence()) {
      throw new IllegalStateException(GameJdk.FREEZE);
    }
    Path runsDir = workDir.resolve("runs");
    Path off1 = runsDir.resolve("official-1");
    Path off2 = runsDir.resolve("official-2");
    Path map1 = runsDir.resolve("mapped-1");
    Path map2 = runsDir.resolve("mapped-2");
    RenderProcess.runTwin(root, build, true, off1, null, scenes, "official-1");
    if (VerifyMode.fast()) { // one official process; the other three reads see its output
      off2 = map1 = map2 = off1;
    } else {
      RenderProcess.runTwin(root, build, true, off2, null, scenes, "official-2");
      RenderProcess.runTwin(root, build, false, map1, null, scenes, "mapped-1");
      RenderProcess.runTwin(root, build, false, map2, null, scenes, "mapped-2");
    }
    if (freeze) {
      Files.createDirectories(evidenceDir);
    }
    String headerPrinted = null;
    int totalFrames = 0;
    List<String> customDiffs = new ArrayList<>(); // scenes that differ: reported, then failed
    java.util.Map<String, String> observed = new java.util.TreeMap<>(), differ = new java.util.TreeMap<>();
    for (Path scene : scenes) {
      String name = sceneName(scene);
      String eOff1 = readEvidence(off1, name);
      String eOff2 = readEvidence(off2, name);
      String eMap1 = readEvidence(map1, name);
      String eMap2 = readEvidence(map2, name);
      requireEqual(name, "official-1", eOff1, "official-2", eOff2);
      requireEqual(name, "official-1", eOff1, "mapped-1", eMap1);
      requireEqual(name, "official-1", eOff1, "mapped-2", eMap2);
      int frameCount = validateEvidence(name, eOff1);
      totalFrames += frameCount;
      if (headerPrinted == null) {
        headerPrinted = field(eOff1, "gl_vendor ") + " | " + field(eOff1, "gl_renderer ")
            + " | " + field(eOff1, "gl_version ");
        System.out.println("Renderer: " + headerPrinted);
        System.out.println("No-window check: " + field(eOff1, "no_window "));
      }
      Path frozen = evidenceDir.resolve(name + ".evidence");
      observed.put(name, HexDigest.sha256Hex(eOff1.getBytes(StandardCharsets.UTF_8)));
      if (freeze) {
        Files.writeString(frozen, eOff1, StandardCharsets.UTF_8);
        System.out.println(formatRow("FROZEN ", name, eOff1));
      } else {
        if (!Files.isRegularFile(frozen)) {
          throw new IllegalStateException("missing frozen evidence: " + frozen);
        }
        String expected = Files.readString(frozen, StandardCharsets.UTF_8);
        if (expected.equals(eOff1)) {
          System.out.println(formatRow("PASS   ", name, eOff1));
        } else { // every scene still runs; the run fails after the last one
          String kind = expected.equals(TwinJava.normalizeJdkHeader(eOff1, "21"))
              || expected.equals(TwinJava.normalizeJdkHeader(eOff1, "8")) ? "HEADER_ONLY" : "PAYLOAD_DIFF";
          String key = isSequenceEvidence(eOff1) ? "sequence_sha256 " : "rgba_sha256 ";
          String evSha = HexDigest.sha256Hex(eOff1.getBytes(StandardCharsets.UTF_8));
          String expSha = HexDigest.sha256Hex(expected.getBytes(StandardCharsets.UTF_8));
          System.out.println("DIFF   " + name + "  4/4 MATCH  [" + kind + "]  "
              + key.trim() + "=" + field(eOff1, key) + " frozen=" + field(expected, key)
              + "  ev_sha=" + evSha + " frozen_ev=" + expSha);
          customDiffs.add(name + ":" + kind);
          differ.put(name, expSha);
        }
      }
    }
    ObservedHashes.write(root, "render", freeze ? "freeze" : "verify", build.twin().version(), observed, differ);
    if (!customDiffs.isEmpty()) {
      throw new IllegalStateException("render oracle jdk" + build.twin().major() + ": "
          + customDiffs.size() + " of " + scenes.size() + " scene(s) differ from their frozen evidence");
    }
    System.out.println((freeze ? "FROZE " : "VERIFIED ") + scenes.size()
        + " scene(s), " + totalFrames + " frame(s): " + (VerifyMode.fast()
        ? "official#1 == frozen (" + VerifyMode.MARK + ")"
        : "official#1 == official#2 == mapped#1 == mapped#2 (4/4 MATCH)"));
  }

  private static int validateEvidence(String name, String ev) {
    if (!isSequenceEvidence(ev)) {
      int nonBlack = Integer.parseInt(field(ev, "non_black_pixels "));
      if (nonBlack <= 0) {
        throw new IllegalStateException("scene " + name + " rendered completely black");
      }
      return 1;
    }
    int frames = 0;
    for (String line : ev.split("\n")) {
      if (line.startsWith("frame ")) {
        frames++;
        if (line.contains("non_black_pixels=0 ")) {
          throw new IllegalStateException("sequence " + name + " had a black frame");
        }
      }
    }
    if (frames <= 0) {
      throw new IllegalStateException("sequence " + name + " recorded zero frames");
    }
    String motion = field(ev, "motion_summary ");
    if (motion.startsWith("active_pairs=0/")) {
      throw new IllegalStateException("sequence " + name + " had zero motion across all frames");
    }
    return frames;
  }

  private static String formatRow(String tag, String name, String ev) {
    if (isSequenceEvidence(ev)) {
      return tag + " " + name + "  " + (VerifyMode.fast() ? VerifyMode.MARK : "4/4") + " MATCH  "
          + field(ev, "sequence ")
          + "  " + field(ev, "motion_summary ") + "  seq=" + field(ev, "sequence_sha256 ");
    }
    return tag + " " + name + "  " + (VerifyMode.fast() ? VerifyMode.MARK : "4/4") + " MATCH  rgba="
        + field(ev, "rgba_sha256 ")
        + "  non_black=" + field(ev, "non_black_pixels ");
  }

  private static boolean isSequenceEvidence(String ev) {
    return ev.startsWith("render-evidence 2\n");
  }

  private List<Path> discoverScenes(List<String> filters) throws IOException {
    if (!Files.isDirectory(scenesDir)) {
      throw new IllegalStateException("scenes directory missing: " + scenesDir);
    }
    List<Path> found = new ArrayList<>();
    try (Stream<Path> files = Files.list(scenesDir)) {
      files.filter(Files::isRegularFile)
          .filter(p -> p.toString().endsWith(".scene"))
          .sorted()
          .forEach(p -> {
            if (filters.isEmpty() || filters.contains(sceneName(p))) {
              found.add(p);
            }
          });
    }
    if (found.isEmpty()) {
      throw new IllegalStateException(filters.isEmpty()
          ? "no .scene files under " + scenesDir
          : "scene(s) not found: " + String.join(", ", filters));
    }
    if (!filters.isEmpty() && found.size() != filters.size()) {
      throw new IllegalStateException(
          "matched " + found.size() + " of " + filters.size() + " requested scene(s)");
    }
    return found;
  }

  private static String readEvidence(Path dir, String name) throws IOException {
    Path file = dir.resolve(name + ".evidence");
    if (!Files.isRegularFile(file)) {
      throw new IllegalStateException("missing twin evidence output: " + file);
    }
    return Files.readString(file, StandardCharsets.UTF_8);
  }

  private static void requireEqual(
      String scene, String labelA, String textA, String labelB, String textB) {
    if (!textA.equals(textB)) {
      String key = isSequenceEvidence(textA) ? "sequence_sha256 " : "rgba_sha256 ";
      throw new IllegalStateException("MISMATCH in scene " + scene + " (" + labelA + " != "
          + labelB + "): " + field(textA, key) + " vs " + field(textB, key));
    }
  }

  private static String field(String text, String prefix) {
    for (String line : text.split("\n")) {
      if (line.startsWith(prefix)) {
        return line.substring(prefix.length()).trim();
      }
    }
    return "?";
  }

  private static String readKey(Path file, String key, String fallback) throws IOException {
    String prefix = key + " ";
    for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
      String trimmed = line.trim();
      if (trimmed.startsWith(prefix)) {
        return trimmed.substring(prefix.length()).trim();
      }
    }
    return fallback;
  }

  private static String sceneName(Path path) {
    String file = path.getFileName().toString();
    return file.substring(0, file.length() - ".scene".length());
  }
}
