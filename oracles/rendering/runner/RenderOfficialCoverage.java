import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runs JaCoCo 0.8.12 coverage on the official Beta 1.7.3 client JAR across all render scenes and
 * the options roundtrip, strictly one {@code -Xmx1g} windowless JVM at a time, and emits a
 * per-method XML report over every class in the official client JAR.
 */
final class RenderOfficialCoverage {
  private static final String VERSION = "0.8.12";
  private static final String EXCLUDES =
      "Render*:Mapped*:Official*:Procedural*:HexDigest*:org.lwjgl.*:worldline.*"
          + ":paulscode.*:com.jcraft.*";

  private RenderOfficialCoverage() {
  }

  static void run(Path root, Path workDir, Path evidenceDir, List<Path> scenes) throws Exception {
    Path agent = jacocoJar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jacocoJar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    Path covDir = workDir.resolve("coverage-official");
    // WORLDLINE_RENDER_COVERAGE=append keeps earlier scene lists' exec data and dumped classes,
    // so a pass split into scene lists ends with one report over every list.
    boolean append = "append".equals(System.getenv("WORLDLINE_RENDER_COVERAGE"));
    if (!append) {
      RenderBuilder.cleanDir(covDir);
    }
    Path outDir = covDir.resolve("runs");
    Path dumpDir = covDir.resolve("dumped");
    Path tmpDir = covDir.resolve("tmp");
    Path execFile = covDir.resolve("render.exec");
    Files.createDirectories(outDir);
    Files.createDirectories(dumpDir);
    Files.createDirectories(tmpDir);

    System.out.println("render official coverage: running " + scenes.size()
        + (append ? " more" : "") + " scene(s) + options roundtrip on official client JAR with JaCoCo " + VERSION
        + " (-Xmx1g, windowless, 1 JVM at a time)");
    RenderProcess.runTwin(root, build, true, outDir, null, scenes, "official-coverage",
        jacocoArgs(agent, execFile, dumpDir, tmpDir));
    verifyFrozenEvidence(evidenceDir, outDir, scenes);
    int covered = recordScenes(covDir.resolve("scenes.list"), scenes);

    Path optSaveExec = covDir.resolve("options-save.exec");
    Path optReloadExec = covDir.resolve("options-reload.exec");
    Path optRunDir = covDir.resolve("options-game");
    Path optOutDir = covDir.resolve("options-out");
    RenderProcess.runOptions(root, build, true, "save", optRunDir, optOutDir,
        "official-opt-cov-save", jacocoArgs(agent, optSaveExec, dumpDir, tmpDir));
    RenderProcess.runOptions(root, build, true, "reload", optRunDir, optOutDir,
        "official-opt-cov-reload", jacocoArgs(agent, optReloadExec, dumpDir, tmpDir));

    Path merged = covDir.resolve("merged.exec");
    RenderProcess.runChecked(root, Arrays.asList(
        RenderProcess.javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
        "-Djava.io.tmpdir=" + tmpDir,
        "-jar", cli.toString(), "merge",
        execFile.toString(), optSaveExec.toString(), optReloadExec.toString(),
        "--destfile", merged.toString()), false, 180, "jacoco merge official");

    Path analysed = stageOfficialClasses(
        build.officialJar(), dumpDir, covDir.resolve("analysed"));
    Path xml = covDir.resolve("render-official.xml");
    RenderProcess.runChecked(root, Arrays.asList(
        RenderProcess.javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
        "-Djava.io.tmpdir=" + tmpDir,
        "-jar", cli.toString(), "report", merged.toString(),
        "--classfiles", analysed.toString(),
        "--xml", xml.toString(),
        "--name", "b1.7.3 render oracle official"), false, 300, "jacoco report official");
    summarizeOfficialXml(root, xml, covered);
  }

  private static List<String> jacocoArgs(Path agent, Path execFile, Path dumpDir, Path tmpDir) {
    return Arrays.asList(
        "-Djava.io.tmpdir=" + tmpDir,
        "-javaagent:" + agent + "=destfile=" + execFile
            + ",inclnolocationclasses=true,excludes=" + EXCLUDES,
        "-Drender.dump=" + dumpDir);
  }

  private static void verifyFrozenEvidence(
      Path evidenceDir, Path outDir, List<Path> scenes) throws IOException {
    int matched = 0;
    for (Path scene : scenes) {
      String file = scene.getFileName().toString();
      String name = file.substring(0, file.length() - ".scene".length());
      Path produced = outDir.resolve(name + ".evidence");
      Path frozen = evidenceDir.resolve(name + ".evidence");
      if (!Files.isRegularFile(produced)) {
        throw new IllegalStateException("missing official coverage evidence: " + produced);
      }
      if (Files.isRegularFile(frozen)) {
        String actual = readUtf8(produced);
        String expected = readUtf8(frozen);
        if (!expected.equals(actual)) {
          throw new IllegalStateException(
              "official coverage diverged from frozen evidence for scene " + name);
        }
        matched++;
      }
    }
    System.out.println("  verified " + matched + "/" + scenes.size()
        + " scenes match frozen render evidence");
  }

  /** Adds this list's scene names to the pass's scene list and returns how many it holds. */
  private static int recordScenes(Path list, List<Path> scenes) throws IOException {
    TreeSet<String> names = new TreeSet<>();
    if (Files.isRegularFile(list)) {
      names.addAll(Files.readAllLines(list, StandardCharsets.UTF_8));
    }
    for (Path scene : scenes) {
      names.add(scene.getFileName().toString());
    }
    Files.writeString(list, names.isEmpty() ? "" : String.join("\n", names) + "\n", StandardCharsets.UTF_8);
    return names.size();
  }

  private static Path stageOfficialClasses(Path officialJar, Path dumped, Path target)
      throws IOException {
    Files.createDirectories(target);
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(officialJar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        String name = entry.getName();
        if (entry.isDirectory() || !name.endsWith(".class") || name.startsWith("META-INF/")
            || name.contains("..")) {
          continue;
        }
        Path out = target.resolve(name);
        Path parent = out.getParent();
        if (parent != null) {
          Files.createDirectories(parent);
        }
        Files.write(out, readAll(zip));
      }
    }
    overlayDirectory(dumped, dumped, target);
    return target;
  }

  private static void overlayDirectory(Path root, Path current, Path target) throws IOException {
    if (!Files.isDirectory(current)) {
      return;
    }
    try (DirectoryStream<Path> entries = Files.newDirectoryStream(current)) {
      for (Path entry : entries) {
        if (Files.isDirectory(entry)) {
          overlayDirectory(root, entry, target);
        } else if (Files.isRegularFile(entry) && entry.toString().endsWith(".class")) {
          Path rel = root.relativize(entry);
          Path dest = target.resolve(rel.toString());
          Path parent = dest.getParent();
          if (parent != null) {
            Files.createDirectories(parent);
          }
          Files.copy(entry, dest, StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
  }

  private static void summarizeOfficialXml(Path root, Path xmlPath, int scenes) throws IOException {
    String xml = readUtf8(xmlPath);
    int classesTotal = 0;
    int classesCovered = 0;
    long methodsCovered = 0L;
    long methodsTotal = 0L;
    long instrCovered = 0L;
    long instrTotal = 0L;
    int pos = 0;
    while ((pos = xml.indexOf("<class name=\"", pos)) >= 0) {
      int openEnd = xml.indexOf('>', pos);
      if (openEnd < 0 || xml.charAt(openEnd - 1) == '/') {
        pos = openEnd < 0 ? xml.length() : openEnd + 1;
        continue;
      }
      int end = xml.indexOf("</class>", openEnd);
      if (end < 0) {
        break;
      }
      String body = xml.substring(pos, end);
      long[] instr = lastCounter(body, "INSTRUCTION");
      long[] method = lastCounter(body, "METHOD");
      classesTotal++;
      if (instr[1] > 0L) {
        classesCovered++;
      }
      instrCovered += instr[1];
      instrTotal += instr[0] + instr[1];
      methodsCovered += method[1];
      methodsTotal += method[0] + method[1];
      pos = end + 8;
    }
    System.out.printf(Locale.ROOT,
        "  official render XML (%d scenes): classes %d/%d  methods %d/%d (%.1f%%)"
            + "  instructions %d/%d (%.1f%%)%n",
        Integer.valueOf(scenes), Integer.valueOf(classesCovered), Integer.valueOf(classesTotal),
        Long.valueOf(methodsCovered), Long.valueOf(methodsTotal),
        Double.valueOf(100.0 * methodsCovered / Math.max(1L, methodsTotal)),
        Long.valueOf(instrCovered), Long.valueOf(instrTotal),
        Double.valueOf(100.0 * instrCovered / Math.max(1L, instrTotal)));
    System.out.println("  report: " + root.relativize(xmlPath));
  }

  private static long[] lastCounter(String body, String type) {
    int at = body.lastIndexOf("<counter type=\"" + type + "\"");
    if (at < 0) {
      return new long[2];
    }
    String tag = body.substring(at, body.indexOf("/>", at));
    return new long[] {attr(tag, "missed"), attr(tag, "covered")};
  }

  private static long attr(String tag, String name) {
    int at = tag.indexOf(name + "=\"") + name.length() + 2;
    return Long.parseLong(tag.substring(at, tag.indexOf('"', at)));
  }

  private static byte[] readAll(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = in.read(buf)) >= 0) {
      out.write(buf, 0, n);
    }
    return out.toByteArray();
  }

  private static String readUtf8(Path path) throws IOException {
    return new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
  }

  private static Path jacocoJar(Path root, String name) {
    Path jar = root.resolve("local/jacoco").resolve(name);
    if (!Files.isRegularFile(jar)) {
      throw new IllegalStateException("coverage needs " + root.relativize(jar)
          + " (JaCoCo " + VERSION + " under local/jacoco/)");
    }
    return jar;
  }
}
