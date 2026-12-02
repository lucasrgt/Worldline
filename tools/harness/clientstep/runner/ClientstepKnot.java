import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Knot launch for client-simulation variants (Fabric/Babric + StationAPI): generates the
 * intermediary client twin from {@code classes/official} using {@code ClientstepIntermediaryRemap},
 * builds the StationAPI headless inline-reload agent when needed, and constructs the headless
 * {@code KnotClient} JVM command.
 */
final class ClientstepKnot {
  static final String TWIN = "intermediary";
  private static Path preparedMappings;
  private static Path stationApiAgent;

  private ClientstepKnot() {
  }

  static synchronized void prepare(ClientstepWorkspace w, Path classes, ClientstepVariant variant)
      throws Exception {
    Path mappings = variant.mappings();
    Path twinDir = classes.resolve(TWIN);
    if (!Files.isDirectory(twinDir) || !mappings.equals(preparedMappings)) {
      if (Files.exists(twinDir))
        w.delete(twinDir);
      String asm = ClientstepWorkspace.ASM;
      List<String> run = new ArrayList<String>();
      run.add(ClientstepWorkspace.java("java"));
      run.add("-Xmx1g");
      run.add("--add-exports");
      run.add(asm + "=ALL-UNNAMED");
      run.add("--add-exports");
      run.add(asm + ".commons=ALL-UNNAMED");
      run.add("-cp");
      run.add(classes.resolve("launcher").toString());
      run.add("ClientstepIntermediaryRemap");
      run.add(mappings.toString());
      run.add(w.workspace.resolve("jars/minecraft.jar").toString());
      run.add(classes.resolve("official").toString());
      run.add(twinDir.toString());
      w.run(run, 180);
      preparedMappings = mappings;
    }
    if (variant.hooks.equals("stationapi")
        && (stationApiAgent == null || !Files.isRegularFile(stationApiAgent))) {
      List<String> build = new ArrayList<String>();
      build.add(ClientstepWorkspace.java("java"));
      build.add("-Xmx1g");
      build.add(w.root.resolve("tools/harness/stationapi/StationApiAgentBuilder.java").toString());
      build.add(w.root.toString());
      Process process = new ProcessBuilder(build).directory(w.root.toFile())
          .redirectErrorStream(true).start();
      String output = readText(process.getInputStream());
      if (!process.waitFor(300, TimeUnit.SECONDS) || process.exitValue() != 0)
        throw new IllegalStateException("StationApiAgentBuilder failed:\n" + output);
      String[] lines = output.split("\n");
      for (int i = 0; i < lines.length; i++)
        if (lines[i].startsWith("agentJar="))
          stationApiAgent = Paths.get(lines[i].substring(9).trim());
      ClientstepWorkspace.require(stationApiAgent != null && Files.isRegularFile(stationApiAgent),
          "the StationAPI headless agent was not built");
    }
  }

  static List<String> command(ClientstepWorkspace w, Path classes, ClientstepVariant variant,
      Path agentJar, Path policy, Path script, Path trace, Path directory) {
    String asm = ClientstepWorkspace.ASM;
    List<String> cmd = new ArrayList<String>();
    cmd.add(ClientstepWorkspace.java("java"));
    cmd.add("-Xmx1g");
    cmd.add("--add-exports");
    cmd.add(asm + "=ALL-UNNAMED");
    cmd.add("--add-exports");
    cmd.add(asm + ".tree=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.util=ALL-UNNAMED");
    cmd.add("--add-opens");
    cmd.add("java.base/java.lang=ALL-UNNAMED");
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-Duser.home=" + directory);
    cmd.add("-Dclientstep.script=" + script);
    cmd.add("-Dclientstep.trace=" + trace);
    cmd.add("-Dclientstep.dir=" + directory);
    cmd.addAll(variant.jvmArgs);
    if (variant.hooks.equals("stationapi")) {
      Path bootstrap = stationApiAgent.resolveSibling("stationapi-bootstrap.jar");
      cmd.add("-Dworldline.stationapi.bootstrapJar=" + bootstrap);
      cmd.add("-javaagent:" + stationApiAgent);
      cmd.add("-XX:+UnlockExperimentalVMOptions");
      cmd.add("-XX:hashCode=2");
    }
    if ("1".equals(System.getenv("CLIENTSTEP_COLLECT")))
      cmd.add("-Dclientstep.collect=true");
    cmd.add("-javaagent:" + agentJar + "=" + policy);
    StringBuilder cp = new StringBuilder();
    cp.append(classes.resolve(TWIN)).append(File.pathSeparator)
        .append(classes.resolve("headless"));
    List<Path> extra = variant.classpath();
    for (int i = 0; i < extra.size(); i++)
      cp.append(File.pathSeparator).append(extra.get(i));
    cp.append(File.pathSeparator).append(w.workspace.resolve("jars/minecraft.jar"));
    cmd.add("-cp");
    cmd.add(cp.toString());
    cmd.add("net.fabricmc.loader.impl.launch.knot.KnotClient");
    cmd.add("--gameDir");
    cmd.add(directory.toString());
    return cmd;
  }

  private static String readText(InputStream in) throws Exception {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = in.read(buffer)) >= 0)
      out.write(buffer, 0, count);
    return new String(out.toByteArray(), StandardCharsets.UTF_8);
  }
}
