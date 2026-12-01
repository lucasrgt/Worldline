import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class ServerLockstepSpawn {
  /** Starts one official twin process on a script, as ServerLockstep.launch does. */
  interface Launcher {
    Process launch(Path script, Path trace, Path world) throws IOException;
  }

  private ServerLockstepSpawn() {
  }

  /** Rewrites a generated script file with its level.dat spawn. */
  static void add(Path file, Path out, Launcher launcher) throws Exception {
    Files.writeString(file, withSpawn(out, Files.readString(file), launcher), StandardCharsets.UTF_8);
  }

  /**
   * Adds the level.dat spawn a generated script needs when its time or weather is not a new
   * world's (LockstepScript): the spawn the same seeds give a new world, read from the trace of one
   * official run of the script without its level.dat keys, inputs or ticks. The script then starts
   * as a server would after creating that world, stopping, and having level.dat edited.
   */
  static String withSpawn(Path out, String text, Launcher launcher) throws Exception {
    List<String> lines = List.of(text.split("\n", -1));
    boolean levelDat = lines.stream().anyMatch(line -> line.startsWith("rain ") || line.startsWith("thunder ")
        || line.startsWith("time ") && !line.trim().equals("time 0"));
    if (!levelDat || lines.stream().anyMatch(line -> line.startsWith("spawn ")))
      return text;
    StringBuilder probe = new StringBuilder();
    for (String line : lines) {
      if (line.startsWith("lockstep-script 3"))
        line = "lockstep-script 2"; // the vanilla twin: no loader or mod lines
      if (line.startsWith("@ ") || line.startsWith("time ") || line.startsWith("rain ") || line.startsWith("thunder ")
          || line.startsWith("loader ") || line.startsWith("mod ") || line.startsWith("mod-"))
        continue;
      probe.append(line.startsWith("ticks ") ? "ticks 0" : line).append('\n');
    }
    Path script = out.resolve("spawn-probe.script"), trace = out.resolve("spawn-probe.trace");
    Path world = out.resolve("runs/spawn-probe");
    if (Files.exists(world))
      SafeTreeDelete.delete(world);
    Files.createDirectories(world);
    Files.writeString(script, probe, StandardCharsets.UTF_8);
    ServerLockstepProcesses.finish(List.of(launcher.launch(script, trace, world)), List.of(trace), 0);
    String spawn = Files.readAllLines(trace).stream().filter(line -> line.startsWith("spawn ")).findFirst()
        .orElseThrow(() -> new IllegalStateException("the spawn probe wrote no spawn line"));
    SafeTreeDelete.delete(world);
    StringBuilder result = new StringBuilder();
    boolean added = false;
    for (int index = 0; index < lines.size(); index++) {
      String line = lines.get(index);
      if (!added && (line.startsWith("time ") || line.startsWith("rain ") || line.startsWith("thunder "))) {
        result.append(spawn).append('\n');
        added = true;
      }
      result.append(line).append(index + 1 < lines.size() ? "\n" : "");
    }
    return result.toString();
  }
}
