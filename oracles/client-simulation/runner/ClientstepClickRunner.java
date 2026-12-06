import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** Fresh vanilla JVM and private display per arm. No capture in this experiment is evidence. */
final class ClientstepClickRunner {
  private ClientstepClickRunner() {}

  static void run(ClientstepWindowTwins twins) throws Exception {
    Path out = Files.createTempDirectory(twins.out, "click-latency-");
    Path script = out.resolve("title.script");
    Files.writeString(script, "client-script 1\nseed 0\nworld flat\nrender frames\nrand-seed 0\ndist-seed 0\n"
        + "math-seed 0\nentity-seed 0\ncontainer-seed 0\ndisplay-seed 0\ndifficulty 1\nticks 24\n"
        + "digest-every 1\nentity-radius 1\n");
    for (String arm : List.of("control-1", "click-1", "click-2", "control-2")) {
      Path directory = Files.createDirectory(out.resolve(arm));
      Path trace = directory.resolve("latency.trace");
      try (var display = new ClientstepWindowDisplay(out)) {
        String mode = arm.startsWith("control") ? "control" : "click";
        Process process = twins.launch(display, "official", script, trace, directory, mode);
        if (!process.waitFor(240, TimeUnit.SECONDS)) {
          process.destroyForcibly().waitFor();
          throw new IllegalStateException("click measurement timed out in " + directory);
        }
        String log = Files.readString(directory.resolve("latency.trace.log"));
        ClientstepWorkspace.require(process.exitValue() == 0, "click run failed in " + directory + "\n"
            + log.substring(Math.max(0, log.length() - 4000)));
        ClientstepWorkspace.require(log.contains("CLIENTSTEP_WINDOW=display:" + display.display + ",created:true")
            && log.contains("/jars/minecraft.jar!/net/minecraft/client/Minecraft.class"),
            "missing official private-display proof");
      }
    }
    System.out.println("click measurement: " + out);
    Process report = new ProcessBuilder("python3", "-B", "oracles/client-simulation/measure_click.py", out.toString())
        .inheritIO().start();
    ClientstepWorkspace.require(report.waitFor() == 0, "click measurement comparison failed");
  }
}
