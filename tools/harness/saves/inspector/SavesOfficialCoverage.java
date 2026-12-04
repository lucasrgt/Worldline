import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Runs JaCoCo 0.8.12 directly on the untouched official obfuscated server JAR twin across every
 * save scenario, translating class names via RetroMCP {@code mappings.tiny} for direct comparison
 * against the mapped-twin report and {@code tools/harness/subsystems/unreachable.tsv}.
 */
final class SavesOfficialCoverage {
  private SavesOfficialCoverage() {
  }

  static void run(Path root, Path out, Path officialJar, SavesGameVersion game,
      SavesRunner runner, List<String> names, Path agent, Path cli) throws Exception {
    Map<String, String> namedToObf = loadServerClassMap(root, game, names);
    Map<String, String> obfToNamed = new LinkedHashMap<String, String>();
    for (Map.Entry<String, String> e : namedToObf.entrySet()) {
      obfToNamed.put(e.getValue(), e.getKey());
    }
    Path covDir = out.resolve("coverage-official");
    SavesEvidence.deleteTree(covDir);
    Path execDir = covDir.resolve("exec");
    Path dumpDir = covDir.resolve("dumped");
    Files.createDirectories(execDir);
    Files.createDirectories(dumpDir);

    List<Path> execFiles = new ArrayList<Path>();
    System.out.println("saves official coverage [" + game.id + "]: executing " + game.cases.size()
        + " official-server runs with JaCoCo (1-by-1 for seedFrom ordering, -Xmx1g)");
    for (SavesGameVersion.CaseSpec spec : game.cases) {
      Path runDir = covDir.resolve("runs").resolve(spec.name());
      SavesEvidence.deleteTree(runDir);
      Files.createDirectories(runDir);
      if (spec.seedFrom() != null) {
        Path srcWorld = covDir.resolve("runs").resolve(spec.seedFrom()).resolve("world");
        SavesEvidence.copyTree(srcWorld, runDir.resolve("world"));
      }
      Path execFile = execDir.resolve(spec.name() + ".exec");
      Path runDump = covDir.resolve("dump-" + spec.name());
      Path log = covDir.resolve("logs").resolve(spec.name() + ".log");
      Files.createDirectories(log.getParent());
      List<String> jvmArgs = Arrays.asList(
          "-javaagent:" + agent + "=destfile=" + execFile
              + ",inclnolocationclasses=true,excludes=Saves*:MappedSaves*:OfficialSaves*",
          "-Dsaves.dump=" + runDump);
      Process p = runner.launch("official", spec.name(), runDir, log, jvmArgs);
      SavesRunner.awaitAll(Collections.singletonList(p), Collections.singletonList(log));
      execFiles.add(execFile);
      SavesEvidence.copyMissingTree(runDump, dumpDir);
      SavesEvidence.deleteTree(runDump);
    }

    Path merged = covDir.resolve("merged.exec");
    SavesCoverage.mergeExec(root, cli, execFiles, merged);
    Path staged = stageOfficialClasses(officialJar, namedToObf, dumpDir,
        covDir.resolve("saves-classes"));
    Path xml = covDir.resolve("saves.xml");
    Path html = covDir.resolve("html");
    SavesCoverage.runCli(root, Arrays.asList(SavesCoverage.javaTool("java"), "-Xmx1g",
        "-jar", cli.toString(), "report", merged.toString(),
        "--classfiles", staged.toString(),
        "--xml", xml.toString(), "--html", html.toString()));
    SavesCoverage.summarizeXml(root, game, names, obfToNamed, covDir, xml, "Official-Server");
  }

  private static Map<String, String> loadServerClassMap(Path root, SavesGameVersion game,
      List<String> names) throws IOException {
    Path tiny = root.resolve("local/workspaces/" + game.id + "/conf/mappings.tiny");
    if (!Files.isRegularFile(tiny)) {
      throw new IllegalStateException("missing mappings.tiny: " + tiny);
    }
    Map<String, String> all = new LinkedHashMap<String, String>();
    for (String line : Files.readAllLines(tiny, StandardCharsets.UTF_8)) {
      if (!line.startsWith("c\t")) {
        continue;
      }
      String[] cols = line.split("\t", -1);
      if (cols.length >= 4 && !cols[3].isEmpty()) {
        all.put(cols[1], cols[3]);
      }
    }
    Map<String, String> mapped = new LinkedHashMap<String, String>();
    for (String simple : names) {
      String full = "net/minecraft/src/" + simple;
      String obf = all.get(full);
      if (obf == null) {
        throw new IllegalStateException("missing server class mapping for " + full);
      }
      mapped.put(simple, obf);
    }
    return mapped;
  }

  private static Path stageOfficialClasses(Path officialJar, Map<String, String> namedToObf,
      Path dumped, Path target) throws IOException {
    Files.createDirectories(target);
    Map<String, byte[]> jarEntries = new LinkedHashMap<String, byte[]>();
    try (ZipInputStream zip = new ZipInputStream(Files.newInputStream(officialJar))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (!entry.isDirectory() && entry.getName().endsWith(".class")) {
          jarEntries.put(entry.getName(), readAll(zip));
        }
      }
    }
    for (Map.Entry<String, String> e : namedToObf.entrySet()) {
      String rel = e.getValue() + ".class";
      Path dest = target.resolve(rel);
      Files.createDirectories(dest.getParent());
      Path fromDump = dumped.resolve(rel);
      if (Files.isRegularFile(fromDump)) {
        Files.copy(fromDump, dest, StandardCopyOption.REPLACE_EXISTING);
      } else {
        byte[] raw = jarEntries.get(rel);
        if (raw == null) {
          throw new IllegalStateException("missing official saves class: " + rel
              + " (" + e.getKey() + ")");
        }
        Files.write(dest, raw);
      }
    }
    return target;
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
}
