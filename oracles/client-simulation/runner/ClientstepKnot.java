import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Knot launch for client-simulation variants (Babric/StationAPI and Ornithe/Calamus gen2):
 * generates a per-variant content-keyed intermediary twin from {@code classes/official} using
 * {@code ClientstepIntermediaryRemap}, builds the StationAPI headless inline-reload agent when
 * needed, and constructs the headless {@code KnotClient} JVM command.
 */
final class ClientstepKnot {
  static final String TWIN = "intermediary";
  private static final String COMPLETE = ".complete";
  private static final Map<Path, Path> TWIN_DIRS = new ConcurrentHashMap<Path, Path>();
  private static Path stationApiAgent;

  private ClientstepKnot() {
  }

  static synchronized void prepare(ClientstepWorkspace w, Path classes, ClientstepVariant variant)
      throws Exception {
    Path mappings = variant.mappings();
    Path official = w.game.officialJar(w.root);
    Path twinDir = twinDir(w.root, classes, mappings, official);
    if (!Files.isRegularFile(twinDir.resolve(COMPLETE))) {
      Files.createDirectories(classes);
      try (FileChannel channel = FileChannel.open(classes.resolve(TWIN + ".lock"),
          StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
        FileLock lock = channel.lock();
        try {
          if (!Files.isRegularFile(twinDir.resolve(COMPLETE)))
            remap(w, classes, mappings, official, twinDir);
        } finally {
          lock.release();
        }
      }
    }
    TWIN_DIRS.put(mappings, twinDir);
    if (variant.hooks.equals("stationapi")
        && (stationApiAgent == null || !Files.isRegularFile(stationApiAgent))) {
      List<String> build = new ArrayList<String>();
      build.add(ClientstepWorkspace.java("java"));
      build.add("-Xmx1g");
      build.add(w.root.resolve("loaders/stationapi/headless/StationApiAgentBuilder.java").toString());
      build.add(w.root.toString());
      Process process = new ProcessBuilder(build).directory(w.root.toFile())
          .redirectErrorStream(true).start();
      String output = new String(
          ClientstepWorkspace.readAll(process.getInputStream()), StandardCharsets.UTF_8);
      if (!process.waitFor(300, TimeUnit.SECONDS) || process.exitValue() != 0)
        throw new IllegalStateException("StationApiAgentBuilder failed:\n" + output);
      for (String line : output.split("\n"))
        if (line.startsWith("agentJar="))
          stationApiAgent = Paths.get(line.substring(9).trim());
      ClientstepWorkspace.require(stationApiAgent != null && Files.isRegularFile(stationApiAgent),
          "the StationAPI headless agent was not built");
    }
  }

  static Path preparedTwin(ClientstepVariant variant) {
    Path twinDir = TWIN_DIRS.get(variant.mappings());
    ClientstepWorkspace.require(twinDir != null,
        "intermediary client twin was not prepared for " + variant.mappings());
    return twinDir;
  }

  static List<String> command(ClientstepWorkspace w, Path classes, ClientstepVariant variant,
      Path agentJar, Path policy, Path script, Path trace, Path directory) throws Exception {
    String asm = ClientstepWorkspace.ASM;
    List<String> cmd = new ArrayList<String>();
    cmd.add(w.twin.executable());
    cmd.add("-Xmx1g");
    if (w.twin.isModular()) {
      cmd.add("--add-exports");
      cmd.add(asm + "=ALL-UNNAMED");
      cmd.add("--add-exports");
      cmd.add(asm + ".tree=ALL-UNNAMED");
      cmd.add("--add-opens");
      cmd.add("java.base/java.util=ALL-UNNAMED");
      cmd.add("--add-opens");
      cmd.add("java.base/java.lang=ALL-UNNAMED");
    }
    cmd.add("-Djava.awt.headless=true");
    cmd.add("-Dclientstep.game=" + w.game.id);
    cmd.add("-Duser.home=" + directory);
    cmd.add("-Dclientstep.script=" + script);
    cmd.add("-Dclientstep.trace=" + trace);
    cmd.add("-Dclientstep.dir=" + directory);
    cmd.addAll(w.game.jvmOptions());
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
    cp.append(preparedTwin(variant)).append(File.pathSeparator)
        .append(classes.resolve("headless"));
    List<Path> extra = variant.classpath();
    for (int i = 0; i < extra.size(); i++)
      cp.append(File.pathSeparator).append(extra.get(i));
    cp.append(File.pathSeparator).append(w.game.officialJar(w.root));
    cmd.add("-cp");
    cmd.add(cp.toString());
    String host = "net.fabricmc.loader.impl.launch.knot.KnotClient";
    if (variant.bridge != null)
      cmd.addAll(variant.bridge.launch(directory, variant.archive(variant.bridge.mappings), host));
    else
      cmd.add(host);
    cmd.add("--gameDir");
    cmd.add(directory.toString());
    return cmd;
  }

  private static Path twinDir(Path root, Path classes, Path mappings, Path official)
      throws IOException {
    MessageDigest digest = HexDigest.sha256();
    Path[] inputs = new Path[] {
        mappings, official,
        root.resolve("oracles/client-simulation/launcher/ClientstepIntermediaryRemap.java"),
        classes.resolveSibling(classes.getFileName() + ".stamp")
    };
    for (Path file : inputs) {
      if (Files.isRegularFile(file))
        digest.update(Files.readAllBytes(file));
      digest.update((byte) 0);
    }
    return classes.resolve(TWIN + "-" + HexDigest.hex(digest.digest()).substring(0, 16));
  }

  private static void remap(ClientstepWorkspace w, Path classes, Path mappings, Path official,
      Path twinDir) throws Exception {
    Path staging = classes.resolve(twinDir.getFileName() + ".staging");
    if (Files.exists(staging))
      w.delete(staging);
    if (Files.exists(twinDir))
      w.delete(twinDir);
    String asm = ClientstepWorkspace.ASM;
    List<String> run = List.of(
        ClientstepWorkspace.java("java"), "-Xmx1g",
        "--add-exports", asm + "=ALL-UNNAMED",
        "--add-exports", asm + ".commons=ALL-UNNAMED",
        "-cp", classes.resolve("launcher").toString(),
        "ClientstepIntermediaryRemap",
        mappings.toString(), official.toString(),
        classes.resolve("official").toString(), staging.toString());
    w.run(run, 180);
    Files.writeString(staging.resolve(COMPLETE), mappings + "\n", StandardCharsets.UTF_8);
    Files.move(staging, twinDir, StandardCopyOption.ATOMIC_MOVE);
  }

  /** The game's agent policy lines for a variant process: in intermediary names under Knot. */
  static List<String> policy(ClientstepGame game, ClientstepVariant variant) throws IOException {
    List<String> official = game.policyLines();
    if (official.isEmpty() || !variant.launch.equals("knot"))
      return official;
    Map<String, String> classes = new java.util.HashMap<String, String>();
    Map<String, String> fields = new java.util.HashMap<String, String>();
    String owner = null;
    int cCol = -1, mCol = -1;
    try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(variant.mappings().toFile())) {
      String text = new String(
          zip.getInputStream(zip.getEntry("mappings/mappings.tiny")).readAllBytes(),
          StandardCharsets.UTF_8);
      for (String line : text.split("\n")) {
        String[] p = line.split("\t", -1);
        if (cCol < 0) {
          List<String> ns = List.of(p).subList(3, p.length);
          int idx = ns.indexOf("clientOfficial");
          if (idx < 0)
            idx = ns.indexOf("official");
          ClientstepWorkspace.require(idx > 0,
              variant.mappings() + " has no clientOfficial namespace");
          cCol = 1 + idx;
          mCol = 3 + idx;
        } else if ("c".equals(p[0])) {
          owner = p.length > cCol && !p[cCol].isEmpty() ? p[cCol] : null;
          if (owner != null)
            classes.put(owner, p[1]);
        } else if (owner != null && p.length > mCol && p[0].isEmpty()
            && "f".equals(p[1]) && !p[mCol].isEmpty()) {
          fields.put(owner + "#" + p[mCol], p[3]);
        }
      }
    }
    List<String> out = new ArrayList<String>();
    for (String line : official) {
      String[] word = line.split(" ");
      ClientstepWorkspace.require("comparable".equals(word[0]) && word.length == 4,
          "unsupported client game policy line: " + line);
      String mappedOwner = classes.get(word[1]);
      String x = fields.get(word[1] + "#" + word[2]);
      String z = fields.get(word[1] + "#" + word[3]);
      ClientstepWorkspace.require(mappedOwner != null && x != null && z != null,
          "missing intermediary names for " + line + " in " + variant.mappings());
      out.add("comparable " + mappedOwner + " " + x + " " + z);
    }
    return out;
  }
}
