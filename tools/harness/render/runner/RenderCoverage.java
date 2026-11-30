import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

/**
 * Runs JaCoCo 0.8.12 coverage on the mapped client twin across all selected render scenes,
 * keeping a single -Xmx1g offscreen JVM and reporting line and branch coverage across Beta 1.7.3
 * client render, model, texture, GUI, and settings classes.
 */
final class RenderCoverage {
  private static final String VERSION = "0.8.12";

  private RenderCoverage() {
  }

  static void run(Path root, Path workDir, List<Path> scenes) throws Exception {
    Path agent = jacocoJar(root, "org.jacoco.agent-" + VERSION + "-runtime.jar");
    Path cli = jacocoJar(root, "org.jacoco.cli-" + VERSION + "-nodeps.jar");
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    Path covDir = workDir.resolve("coverage");
    RenderBuilder.cleanDir(covDir);
    Path outDir = covDir.resolve("runs");
    Path dumpDir = covDir.resolve("dumped");
    Path execFile = covDir.resolve("render.exec");
    Files.createDirectories(outDir);
    Files.createDirectories(dumpDir);

    String excludes = "Render*:Mapped*:Official*:Procedural*:HexDigest*:org.lwjgl.*:worldline.*"
        + ":paulscode.*:com.jcraft.*";
    List<String> jvmArgs = List.of(
        "-javaagent:" + agent + "=destfile=" + execFile
            + ",inclnolocationclasses=true,excludes=" + excludes,
        "-Drender.dump=" + dumpDir);
    System.out.println("render coverage: running " + scenes.size()
        + " scene(s) + options roundtrip on mapped twin with JaCoCo " + VERSION
        + " (-Xmx1g, windowless)");
    RenderProcess.runTwin(root, build, false, outDir, null, scenes, "mapped-coverage", jvmArgs);

    Path optSaveExec = covDir.resolve("options-save.exec");
    Path optReloadExec = covDir.resolve("options-reload.exec");
    Path optRunDir = covDir.resolve("options-game");
    Path optOutDir = covDir.resolve("options-out");
    RenderProcess.runOptions(root, build, false, "save", optRunDir, optOutDir,
        "mapped-opt-cov-save", List.of(
            "-javaagent:" + agent + "=destfile=" + optSaveExec
                + ",inclnolocationclasses=true,excludes=" + excludes,
            "-Drender.dump=" + dumpDir));
    RenderProcess.runOptions(root, build, false, "reload", optRunDir, optOutDir,
        "mapped-opt-cov-reload", List.of(
            "-javaagent:" + agent + "=destfile=" + optReloadExec
                + ",inclnolocationclasses=true,excludes=" + excludes,
            "-Drender.dump=" + dumpDir));

    Path merged = covDir.resolve("merged.exec");
    RenderProcess.runChecked(root, List.of(
        RenderProcess.javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
        "-jar", cli.toString(), "merge",
        execFile.toString(), optSaveExec.toString(), optReloadExec.toString(),
        "--destfile", merged.toString()), false, 180, "jacoco merge");

    Path staged = stageRenderClasses(build.mappedBin(), dumpDir, covDir.resolve("render-classes"));
    Path xml = covDir.resolve("render.xml");
    Path html = covDir.resolve("html");
    Path src = root.resolve("local/workspaces/b1.7.3/minecraft/src");
    RenderProcess.runChecked(root, List.of(
        RenderProcess.javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true",
        "-jar", cli.toString(), "report", merged.toString(),
        "--classfiles", staged.toString(),
        "--sourcefiles", src.toString(),
        "--xml", xml.toString(),
        "--html", html.toString()), false, 300, "jacoco report");
    RenderCoverageReport.summarize(root, covDir, xml, scenes.size());
  }

  private static Path stageRenderClasses(Path mappedBin, Path dumped, Path target)
      throws IOException {
    Path pkg = target.resolve("net/minecraft/src");
    Files.createDirectories(pkg);
    for (String name : RenderCoverageReport.allClasses()) {
      String rel = "net/minecraft/src/" + name + ".class";
      Path from = Files.isRegularFile(dumped.resolve(rel))
          ? dumped.resolve(rel) : mappedBin.resolve(rel);
      if (!Files.isRegularFile(from)) {
        throw new IllegalStateException("missing render/GUI class: " + rel);
      }
      Files.copy(from, target.resolve(rel), StandardCopyOption.REPLACE_EXISTING);
    }
    return target;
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
