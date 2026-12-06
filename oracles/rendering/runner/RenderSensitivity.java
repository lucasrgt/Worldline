import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Runs control and mutated mapped client twins for one render scene or the options round-trip. */
final class RenderSensitivity {
  private RenderSensitivity() {}

  static void run(Path root, Path workDir, Path scenesDir, String command) throws Exception {
    String name = SensitivityRun.caseName(command);
    RenderBuilder.BuildOutput build = new RenderBuilder(root, workDir).build();
    if ("options".equals(name)) {
      SensitivityRun.pair(build.mappedBin(), (dir, options) -> {
        Path runDir = Files.createDirectory(dir.resolve("run"));
        Path outDir = Files.createDirectory(dir.resolve("out"));
        RenderProcess.runOptionsLogged(root, build, false, "save", runDir, outDir,
            "sens-opt-save", options, dir.resolve("save.log"));
        RenderProcess.runOptionsLogged(root, build, false, "reload", runDir, outDir,
            "sens-opt-reload", List.of(), dir.resolve("reload.log"));
        Files.copy(outDir.resolve("options.txt"), dir.resolve("observation"));
      });
      return;
    }
    Path scene = scenesDir.resolve(name + ".scene");
    if (!Files.isRegularFile(scene)) {
      throw new IllegalArgumentException("unknown render scene: " + name);
    }
    SensitivityRun.pair(build.mappedBin(), (dir, options) -> {
      Path outDir = Files.createDirectory(dir.resolve("out"));
      RenderProcess.runTwinLogged(root, build, false, outDir, null, List.of(scene),
          "sens-" + name, options, dir.resolve("render.log"));
      String text = Files.readString(outDir.resolve(name + ".evidence"), StandardCharsets.UTF_8);
      Files.writeString(dir.resolve("observation"), text, StandardCharsets.UTF_8);
    });
  }
}
