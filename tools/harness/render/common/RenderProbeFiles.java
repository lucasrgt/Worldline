import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Probe ops for the files the client reads and writes: {@code options.txt}, directory listings
 * with sizes and hashes, {@code Minecraft.getAppDir} per OS name, {@code ScreenShotHelper} names,
 * the local {@code resources/} install walk, and a {@code LoadingScreenRenderer} frame.
 */
final class RenderProbeFiles {
  private final RenderProbe probe;
  boolean replacesFrame;

  RenderProbeFiles(RenderProbe probe) {
    this.probe = probe;
  }

  boolean apply(String[] op) throws Exception {
    switch (op[0]) {
      case "options": options(); break;
      case "files": files(op[1]); break;
      case "touch": touch(op[1]); break;
      case "home": probe.names.set(null, RenderProbe.MC, "minecraftDir", probe.runDir.toFile()); break;
      case "delete": Files.delete(probe.runDir.resolve(op[1])); break;
      case "app-dir":
        appDir(String.join(" ", java.util.Arrays.copyOfRange(op, 1, op.length)));
        break;
      case "resources": resources(); break;
      case "screenshot": screenshot(); break;
      case "loading":
        loading(Integer.parseInt(op[1]), String.join(" ",
            java.util.Arrays.copyOfRange(op, 2, op.length)));
        break;
      default:
        return false;
    }
    return true;
  }

  /** The bytes {@code GameSettings.saveOptions} last wrote, hashed and line by line. */
  private void options() throws Exception {
    Path file = probe.runDir.resolve("options.txt");
    if (!Files.exists(file)) {
      probe.lines.add("file options.txt missing");
      return;
    }
    byte[] bytes = Files.readAllBytes(file);
    probe.lines.add("file options.txt size=" + bytes.length + " sha256=" + HexDigest.sha256Hex(bytes));
    for (String line : new String(bytes, StandardCharsets.UTF_8).split("\n", -1)) {
      probe.lines.add("options " + line.replace("\r", "\\r"));
    }
  }

  /** Every file and directory under {@code dir} (relative to the run directory), sorted. */
  private void files(String dir) throws Exception {
    Path base = probe.runDir.resolve(dir);
    if (!Files.exists(base)) {
      probe.lines.add("files " + dir + " missing");
      return;
    }
    List<String> out = new ArrayList<>();
    list(base, 0, out);
    probe.lines.addAll(out);
  }

  /** Depth-first, sorted, at most four levels: the client folders the probes list are shallow. */
  private void list(Path path, int depth, List<String> out) throws Exception {
    String rel = probe.runDir.relativize(path).toString().replace(File.separatorChar, '/');
    if (!Files.isDirectory(path)) {
      byte[] bytes = Files.readAllBytes(path);
      out.add("files file " + rel + " size=" + bytes.length + " sha256="
          + HexDigest.sha256Hex(bytes));
      return;
    }
    out.add("files dir " + rel);
    if (depth >= 4) {
      throw new IllegalStateException("probe files: deeper than four levels: " + rel);
    }
    try (Stream<Path> children = Files.list(path)) {
      List<Path> sorted = new ArrayList<>();
      children.sorted().forEach(sorted::add);
      for (Path child : sorted) {
        list(child, depth + 1, out);
      }
    }
  }

  /** An empty first-party file, so the client finds a path it scans for (never game art). */
  private void touch(String rel) throws Exception {
    Path path = probe.runDir.resolve(rel);
    Files.createDirectories(path.getParent());
    Files.write(path, new byte[0]);
  }

  /** {@code Minecraft.getAppDir("minecraft")} with {@code os.name} and {@code user.home} set. */
  private void appDir(String osName) throws Exception {
    String oldOs = System.getProperty("os.name");
    String oldHome = System.getProperty("user.home");
    Path home = probe.runDir.resolve("home-" + osName.replace(' ', '_'));
    Files.createDirectories(home);
    System.setProperty("os.name", osName);
    System.setProperty("user.home", home.toString());
    try {
      File dir = (File) probe.names.call(null, RenderProbe.MC, "getAppDir",
          "(Ljava/lang/String;)Ljava/io/File;", "minecraft");
      String rel = home.relativize(dir.toPath()).toString();
      boolean appData = System.getenv("APPDATA") != null;
      probe.lines.add("app-dir os=\"" + osName + "\" dir=~/" + rel + " exists="
          + RenderProbe.bit(dir.isDirectory()) + " appdata-env=" + RenderProbe.bit(appData));
    } finally {
      System.setProperty("os.name", oldOs);
      System.setProperty("user.home", oldHome);
    }
  }

  /** {@code ThreadDownloadResources.reloadResources}: the local walk, no download thread. */
  private void resources() throws Exception {
    Object mcDir = probe.names.get(probe.mc, RenderProbe.MC, "mcDataDir");
    Class<?> type = probe.names.cls("net/minecraft/src/ThreadDownloadResources");
    Object thread = type.getConstructor(File.class, probe.names.cls(RenderProbe.MC))
        .newInstance(mcDir, probe.mc);
    probe.names.call(thread, "net/minecraft/src/ThreadDownloadResources", "reloadResources",
        "()V");
    Object sound = probe.names.get(probe.mc, RenderProbe.MC, "sndManager");
    for (String pool : java.util.Arrays.asList("soundPoolSounds", "soundPoolStreaming",
        "soundPoolMusic")) {
      dumpPool(pool, probe.names.get(sound, "net/minecraft/src/SoundManager", pool));
    }
  }

  private void dumpPool(String label, Object pool) {
    String owner = "net/minecraft/src/SoundPool";
    Map<?, ?> byName = (Map<?, ?>) probe.names.get(pool, owner, "nameToSoundPoolEntriesMapping");
    probe.lines.add("pool " + label + " entries=" + probe.names.get(pool, owner,
        "numberOfSoundPoolEntries") + " names=" + byName.size());
    Map<String, List<String>> sorted = new TreeMap<>();
    for (Map.Entry<?, ?> entry : byName.entrySet()) {
      List<String> files = new ArrayList<>();
      for (Object value : (List<?>) entry.getValue()) {
        files.add((String) probe.names.get(value, "net/minecraft/src/SoundPoolEntry", "soundName"));
      }
      files.sort(null);
      sorted.put((String) entry.getKey(), files);
    }
    sorted.forEach((name, files) -> probe.lines.add("pool " + label + " " + name + " " + files));
  }

  /** F2: {@code ScreenShotHelper.saveScreenshot(mcDataDir, w, h)}, name and size only. */
  private void screenshot() throws Exception {
    Object mcDir = probe.names.get(probe.mc, RenderProbe.MC, "mcDataDir");
    String message = (String) probe.names.call(null, "net/minecraft/src/ScreenShotHelper",
        "saveScreenshot", "(Ljava/io/File;II)Ljava/lang/String;", mcDir, RenderGame.WIDTH,
        RenderGame.HEIGHT);
    probe.lines.add("screenshot message=\"" + message + "\"");
    try (Stream<Path> list = Files.list(probe.runDir.resolve("screenshots"))) {
      List<Path> sorted = new ArrayList<>();
      list.sorted().forEach(sorted::add);
      for (Path png : sorted) {
        java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(png.toFile());
        probe.lines.add("screenshot file screenshots/" + png.getFileName() + " png="
            + image.getWidth() + "x" + image.getHeight());
      }
    }
  }

  /** A loading screen frame: title, message, then the progress bar one virtual tick later. */
  private void loading(int percent, String text) {
    String[] parts = text.split("\\|", 2);
    Object screen = probe.names.get(probe.mc, RenderProbe.MC, "loadingScreen");
    String owner = "net/minecraft/src/LoadingScreenRenderer";
    probe.names.call(screen, owner, "printText", "(Ljava/lang/String;)V", parts[0]);
    probe.names.call(screen, owner, "displayLoadingString", "(Ljava/lang/String;)V",
        parts.length > 1 ? parts[1] : "");
    RenderClock.advanceTick();
    probe.names.call(screen, owner, "setLoadingProgress", "(I)V", percent);
    probe.lines.add("loading title=\"" + parts[0] + "\" progress=" + percent);
    replacesFrame = true;
  }
}
