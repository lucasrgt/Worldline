import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs one script through both twins, twice each, in fresh headless JVMs and requires four
 * byte-identical trace files. At most two game JVMs run at once, each bounded to {@code -Xmx1g}.
 */
final class ClientstepTwins {
  private static final String[] TWINS = {"mapped", "official"};
  private static final String HEADLESS =
      "CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false";
  private final ClientstepWorkspace w;
  private final Path classes;

  ClientstepTwins(ClientstepWorkspace workspace, Path classes) {
    w = workspace;
    this.classes = classes;
  }

  String agree(Path script) throws Exception {
    String name = ClientstepWorkspace.stem(script);
    List<Path> traces = new ArrayList<Path>();
    List<Path> directories = new ArrayList<Path>();
    for (String twin : TWINS) {
      List<Process> pair = new ArrayList<Process>();
      for (int run = 1; run <= 2; run++) {
        Path directory = w.out.resolve("runs/" + name + "-" + twin + "-" + run);
        if (Files.exists(directory)) {
          w.delete(directory);
        }
        Files.createDirectories(directory);
        directories.add(directory);
        Path trace = w.out.resolve(name + "-" + twin + "-" + run + ".trace");
        Files.deleteIfExists(trace);
        traces.add(trace);
        boolean agent = w.coverage && twin.equals("official") && run == 1;
        pair.add(launch(twin, script, trace, directory, agent ? name : null));
      }
      for (int index = 0; index < 2; index++) {
        Process process = pair.get(index);
        Path log = log(traces.get(traces.size() - 2 + index));
        if (!process.waitFor(3600, TimeUnit.SECONDS)) {
          for (Process p : pair) {
            p.destroyForcibly();
          }
          throw new IllegalStateException("client twin timed out: " + log);
        }
        ClientstepWorkspace.require(process.exitValue() == 0,
            "client twin failed: " + tail(log));
        String output = ClientstepWorkspace.readUtf8(log);
        ClientstepWorkspace.require(output.contains(HEADLESS),
            "headless proof is absent from " + log);
        String source = twin.equals("mapped")
            ? "/minecraft/bin/net/minecraft/client/Minecraft.class"
            : w.game.officialSourceMarker;
        ClientstepWorkspace.require(output.contains("CLIENTSTEP_CLIENT_SOURCE=")
            && output.replace('\\', '/').contains(source),
            "wrong Minecraft class source in " + log);
      }
    }
    for (Path trace : traces) {
      ClientstepWorkspace.require(ClientstepWorkspace.sameBytes(traces.get(0), trace),
          "client traces differ: " + traces.get(0) + " vs " + trace
              + " (first line " + firstDifference(traces.get(0), trace) + ")");
    }
    String sha = HexDigest.sha256Hex(Files.readAllBytes(traces.get(0)));
    Files.move(traces.get(0), w.out.resolve(name + ".trace"),
        StandardCopyOption.REPLACE_EXISTING);
    for (Path trace : traces) {
      Files.deleteIfExists(trace);
      Files.deleteIfExists(log(trace));
    }
    for (Path directory : directories) {
      w.delete(directory);
    }
    return sha;
  }

  private Process launch(String twin, Path script, Path trace, Path directory, String agent)
      throws Exception {
    String sep = File.pathSeparator;
    boolean mapped = twin.equals("mapped");
    String game = mapped
        ? classes.resolve("mapped") + sep + classes.resolve("headless") + sep
            + w.workspace.resolve("minecraft/bin") + sep + classes.resolve("resources")
        : classes.resolve("official") + sep + classes.resolve("headless") + sep
            + w.officialJar();
    String asm = ClientstepWorkspace.ASM;
    List<String> command = new ArrayList<String>(Arrays.asList(
        ClientstepWorkspace.java("java"),
        "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".tree=ALL-UNNAMED",
        "--add-opens", "java.base/java.util=ALL-UNNAMED",
        "--add-opens", "java.base/java.lang=ALL-UNNAMED",
        "-Djava.awt.headless=true",
        "-Dclientstep.game=" + w.game.id,
        "-Duser.home=" + directory,
        "-Xmx1g"));
    if (agent != null) {
      Path dump = w.out.resolve("coverage/classes");
      Files.createDirectories(dump);
      command.add("-javaagent:" + w.jacoco("agent") + "=destfile="
          + w.out.resolve("coverage/" + agent + ".exec")
          + ",append=false,inclnolocationclasses=true,includes=*,excludes=Clientstep*:org.lwjgl.*");
      command.add("-Dclientstep.dump=" + dump);
    }
    command.addAll(Arrays.asList(
        "-cp", classes.resolve("launcher").toString(),
        "ClientstepLauncher",
        mapped ? "net/minecraft/src/" : "-",
        game,
        mapped ? "net.minecraft.src.ClientstepMain" : "ClientstepMain",
        script.toString(), trace.toString(), directory.toString()));
    ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
        .redirectErrorStream(true).redirectOutput(log(trace).toFile());
    Map<String, String> environment = builder.environment();
    environment.remove("DISPLAY");
    environment.remove("WAYLAND_DISPLAY");
    environment.remove("XAUTHORITY");
    return builder.start();
  }

  private static Path log(Path trace) {
    return trace.resolveSibling(trace.getFileName() + ".log");
  }

  private static String tail(Path log) throws IOException {
    List<String> lines = Files.readAllLines(log);
    List<String> slice = lines.subList(Math.max(0, lines.size() - 20), lines.size());
    StringBuilder sb = new StringBuilder().append(log);
    for (String line : slice) {
      sb.append('\n').append(line);
    }
    return sb.toString();
  }

  private static String firstDifference(Path left, Path right) throws IOException {
    List<String> a = Files.readAllLines(left);
    List<String> b = Files.readAllLines(right);
    int limit = Math.min(a.size(), b.size());
    for (int index = 0; index < limit; index++) {
      if (!a.get(index).equals(b.get(index))) {
        return (index + 1) + ": " + a.get(index) + " | " + b.get(index);
      }
    }
    return (limit + 1) + ": length";
  }
}
