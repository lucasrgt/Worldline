import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Resolves {@code WORLDLINE_TWIN_JAVA} (or {@code WORLDLINE_GAME_JAVA}) for game child processes
 * while keeping the harness on JDK 21, compiles RetroMCP mapped sources for {@code --release 8}
 * into scratch output when needed, and pre-rewrites game classes on JDK 21 for Java 8 twins. A custom
 * twin may freeze and write receipts only when it is the canonical game JDK ({@link GameJdk}).
 */
public final class TwinJava {
  public static final String ENV = "WORLDLINE_TWIN_JAVA";
  public static final String ALT_ENV = "WORLDLINE_GAME_JAVA";
  private static final String ASM = "java.base/jdk.internal.org.objectweb.asm";
  private static final Pattern VERSION_QUOTE = Pattern.compile("version \"([^\"]+)\"");
  private static final Pattern BUILD_TAG = Pattern.compile("\\(build ([^),]+)");

  private final Path executable;
  private final int major;
  private final String version;
  private final boolean custom;
  private final boolean canonical;

  private TwinJava(Path executable, int major, String version, boolean custom) {
    this.executable = executable;
    this.major = major;
    this.version = version;
    this.custom = custom;
    this.canonical = custom && GameJdk.isCanonical(Path.of("").toAbsolutePath(), version);
  }

  public static TwinJava resolve() throws Exception {
    String raw = System.getenv(ENV);
    if (raw == null || raw.isBlank()) raw = System.getenv(ALT_ENV);
    if (raw == null || raw.isBlank()) {
      return new TwinJava(harnessTool("java"), Runtime.version().feature(),
          System.getProperty("java.runtime.version", Runtime.version().toString()), false);
    }
    Path candidate = Path.of(raw.trim()).toAbsolutePath().normalize();
    Path bin = Files.isDirectory(candidate) ? candidate.resolve("bin").resolve(exeName("java")) : candidate;
    if (!Files.isRegularFile(bin) || !Files.isExecutable(bin))
      throw new IllegalStateException(ENV + " does not name an executable java binary: " + bin);
    String ver = parseVersion(runHost(Path.of("").toAbsolutePath(),
        List.of(bin.toString(), "-Xmx1g", "-version"), 30));
    return new TwinJava(bin, parseMajor(ver), ver, true);
  }

  public String executable() { return executable.toString(); }
  public int major() { return major; }
  public String version() { return version; }
  public boolean isModular() { return major >= 9; }
  public boolean isCustom() { return custom; }
  /** The canonical game JDK of toolchains/artifacts/game-jdk.properties (GameJdk). */
  public boolean isCanonical() { return canonical; }
  /** Whether a run may freeze and write receipts: the harness JDK 21 or the canonical game JDK. */
  public boolean recordsEvidence() { return !custom || canonical; }

  public Path javac() {
    Path parent = executable.getParent();
    Path candidate = parent == null ? null : parent.resolve(exeName("javac"));
    return candidate != null && Files.isRegularFile(candidate) && Files.isExecutable(candidate) ? candidate : null;
  }

  public boolean declareIfBelow(String domain, int minMajor, boolean failClosed, String reason) {
    if (major >= minMajor) return false;
    String line = "WORLDLINE_JDK_REQUIREMENT domain=" + domain + " required_min_jdk=" + minMajor
        + " actual_jdk=" + major + " version=" + version + " status=DECLARED_INCOMPATIBLE reason=" + reason;
    if (failClosed) throw new IllegalStateException(line);
    System.out.println(line);
    return true;
  }

  public static void stripDisplay(ProcessBuilder builder) {
    Map<String, String> env = builder.environment();
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
  }

  public Path writeServerLauncher(Path script, Path serverJar, List<String> jvmFlags) throws IOException {
    Files.createDirectories(script.toAbsolutePath().normalize().getParent());
    StringBuilder flags = new StringBuilder();
    for (String flag : jvmFlags) flags.append(" '").append(flag.replace("'", "'\\''")).append('\'');
    String body = "#!/bin/sh\nunset DISPLAY WAYLAND_DISPLAY XAUTHORITY\nexec '"
        + executable().replace("'", "'\\''") + "'" + flags + " -Djava.awt.headless=true -Xms64m -Xmx1g -jar '"
        + serverJar.toAbsolutePath().normalize().toString().replace("'", "'\\''") + "' nogui\n";
    Files.writeString(script, body, StandardCharsets.UTF_8);
    if (!script.toFile().setExecutable(true))
      throw new IllegalStateException("could not mark executable: " + script);
    return script;
  }

  public static String normalizeJdkHeader(String text) {
    return normalizeJdkHeader(text, "21");
  }

  /** {@code text} with its {@code jdk N} trace header lines set to {@code jdk MAJOR}. */
  public static String normalizeJdkHeader(String text, String major) {
    StringBuilder out = new StringBuilder(text.length());
    for (String line : text.split("\n", -1)) {
      if (out.length() > 0) out.append('\n');
      out.append(line.startsWith("jdk ") ? "jdk " + major : line);
    }
    return out.toString();
  }

  public static Path compileMappedRelease8(Path root, String game, Path outDir, boolean client) throws Exception {
    return compileMappedRelease8(root, game, outDir, client, List.of());
  }

  public static Path compileMappedRelease8(Path root, String game, Path outDir, boolean client,
      List<Path> extraCp) throws Exception {
    Path workspace = root.resolve("local/workspaces").resolve(game);
    Path srcDir = workspace.resolve(client ? "minecraft/src" : "minecraft_server/src");
    if (!Files.isDirectory(srcDir)) throw new IllegalStateException("mapped sources missing under " + srcDir);
    List<Path> sources = new ArrayList<>();
    for (Path p : collectRegularFiles(srcDir)) if (p.toString().endsWith(".java")) sources.add(p);
    Path stamp = outDir.resolve(".mapped-r8.stamp");
    StringBuilder keyBuf = new StringBuilder(srcDir.toString()).append('\n');
    for (Path extra : extraCp) keyBuf.append("cp:").append(extra).append('\n');
    for (Path p : sources) appendMeta(keyBuf, p);
    String key = keyBuf.toString();
    if (Files.isRegularFile(stamp) && Files.readString(stamp, StandardCharsets.UTF_8).equals(key)) return outDir;
    Files.createDirectories(outDir);
    List<String> args = new ArrayList<>(List.of(
        "-encoding", "UTF-8", "--release", "8", "-nowarn", "-d", outDir.toString()));
    List<String> cp = new ArrayList<>();
    if (client) {
      for (Path p : collectRegularFiles(workspace.resolve("libraries")))
        if (p.toString().endsWith(".jar") && !p.toString().endsWith("-sources.jar")) cp.add(p.toString());
    }
    for (Path entry : extraCp) cp.add(entry.toString());
    if (!cp.isEmpty()) { args.add("-cp"); args.add(String.join(File.pathSeparator, cp)); }
    for (Path p : sources) args.add(p.toString());
    Path argFile = outDir.getParent().resolve(outDir.getFileName() + ".javac.args");
    Files.writeString(argFile, String.join("\n", args) + "\n", StandardCharsets.UTF_8);
    try {
      runHost(root, List.of(harnessTool("javac").toString(), "-J-Xmx1g", "@" + argFile), 300);
    } finally { Files.deleteIfExists(argFile); }
    Files.writeString(stamp, key, StandardCharsets.UTF_8);
    return outDir;
  }

  /** Pre-rewrites {@code source} into {@code target} on JDK 21 using {@code rewriterClass}. */
  public static Path runPreRewrite(Path root, Path rewriterCp, List<String> sysProps, String rewriterClass,
      String filter, Path source, Path target, String... extraArgs) throws Exception {
    Path stamp = target.resolveSibling(target.getFileName() + ".stamp");
    StringBuilder keyBuf = new StringBuilder(rewriterClass).append('|').append(filter).append('|')
        .append(sysProps).append('|').append(Arrays.toString(extraArgs)).append('\n');
    appendMeta(keyBuf, source);
    appendMeta(keyBuf, rewriterCp);
    String key = keyBuf.toString();
    if (Files.exists(target) && Files.isRegularFile(stamp)
        && Files.readString(stamp, StandardCharsets.UTF_8).equals(key)) return target;
    deleteIfPresent(target);
    Path selfCp = Path.of(TwinJava.class.getProtectionDomain().getCodeSource().getLocation().toURI());
    List<String> cmd = new ArrayList<>(List.of(harnessTool("java").toString(), "-Xmx1g",
        "--add-exports", ASM + "=ALL-UNNAMED", "--add-exports", ASM + ".tree=ALL-UNNAMED"));
    cmd.addAll(sysProps);
    cmd.addAll(List.of("-cp", selfCp + File.pathSeparator + rewriterCp, "TwinJava",
        rewriterClass, filter, source.toString(), target.toString()));
    cmd.addAll(Arrays.asList(extraArgs));
    runHost(root, cmd, 180);
    Files.writeString(stamp, key, StandardCharsets.UTF_8);
    return target;
  }

  public static void main(String[] args) throws Exception {
    if (args.length < 4) throw new IllegalArgumentException("usage: TwinJava REWRITER FILTER SRC DST [ARGS...]");
    Class<?> cls = Class.forName(args[0]);
    String[] extra = Arrays.copyOfRange(args, 4, args.length);
    boolean boolArg = extra.length == 2 && ("true".equals(extra[1]) || "false".equals(extra[1]));
    Method m = extra.length == 0 ? cls.getDeclaredMethod("rewrite", byte[].class)
        : cls.getDeclaredMethod("rewrite", byte[].class, String.class, boolArg ? boolean.class : String.class);
    m.setAccessible(true);
    Predicate<String> pred = "all".equals(args[1]) ? n -> true
        : "client".equals(args[1]) ? n -> !n.startsWith("org/lwjgl/") && !n.startsWith("paulscode/")
            && !n.startsWith("com/jcraft/")
        : n -> n.indexOf('/') < 0 || n.startsWith("net/minecraft/");
    preRewrite(Path.of(args[2]), Path.of(args[3]), pred, bytes -> {
      try {
        if (extra.length == 0) return (byte[]) m.invoke(null, (Object) bytes);
        return (byte[]) m.invoke(null, bytes, extra[0], boolArg ? Boolean.parseBoolean(extra[1]) : extra[1]);
      } catch (Exception e) { throw new IllegalStateException("pre-rewrite failed", e); }
    });
  }

  public static void preRewrite(Path source, Path target, Predicate<String> shouldRewrite,
      UnaryOperator<byte[]> transform) throws IOException {
    if (Files.isRegularFile(source)) {
      Files.createDirectories(target.toAbsolutePath().getParent());
      try (ZipInputStream in = new ZipInputStream(Files.newInputStream(source));
          ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
        for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
          String name = e.getName();
          if (e.isDirectory() || name.contains("..")) continue;
          byte[] bytes = in.readAllBytes();
          if (name.endsWith(".class") && shouldRewrite.test(name.substring(0, name.length() - 6)))
            bytes = transform.apply(bytes);
          ZipEntry copy = new ZipEntry(name);
          copy.setTime(0L);
          out.putNextEntry(copy);
          out.write(bytes);
          out.closeEntry();
        }
      }
      return;
    }
    Files.createDirectories(target);
    Path realSrc = source.toRealPath();
    for (Path file : collectRegularFiles(realSrc)) {
      String rel = realSrc.relativize(file).toString().replace('\\', '/');
      byte[] bytes = Files.readAllBytes(file);
      if (rel.endsWith(".class") && shouldRewrite.test(rel.substring(0, rel.length() - 6)))
        bytes = transform.apply(bytes);
      Path dest = target.resolve(rel);
      Files.createDirectories(dest.getParent());
      Files.write(dest, bytes);
    }
  }

  private static void appendMeta(StringBuilder sb, Path path) throws IOException {
    if (Files.isRegularFile(path)) {
      sb.append(path.getFileName()).append(':').append(Files.size(path)).append(':')
          .append(Files.getLastModifiedTime(path).toMillis()).append('\n');
    } else if (Files.isDirectory(path)) {
      for (Path f : collectRegularFiles(path))
        sb.append(f.getFileName()).append(':').append(Files.size(f)).append(':')
            .append(Files.getLastModifiedTime(f).toMillis()).append('\n');
    }
  }

  private static void deleteIfPresent(Path path) throws IOException {
    if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) return;
    if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
      try (DirectoryStream<Path> ds = Files.newDirectoryStream(path)) {
        for (Path child : ds) deleteIfPresent(child);
      }
    }
    Files.deleteIfExists(path);
  }

  private static List<Path> collectRegularFiles(Path dir) throws IOException {
    List<Path> out = new ArrayList<>();
    if (Files.exists(dir)) walkNoFollow(dir.toRealPath(), out);
    out.sort(Comparator.naturalOrder());
    return out;
  }

  private static void walkNoFollow(Path current, List<Path> out) throws IOException {
    if (!Files.exists(current, LinkOption.NOFOLLOW_LINKS)) return;
    BasicFileAttributes attrs = Files.readAttributes(current, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
    if (attrs.isSymbolicLink() || attrs.isOther()) return;
    if (attrs.isRegularFile()) out.add(current);
    else if (attrs.isDirectory()) {
      try (DirectoryStream<Path> children = Files.newDirectoryStream(current)) {
        for (Path child : children) walkNoFollow(child, out);
      }
    }
  }

  private static String runHost(Path root, List<String> cmd, int seconds) throws Exception {
    ProcessBuilder pb = new ProcessBuilder(cmd).directory(root.toFile()).redirectErrorStream(true);
    stripDisplay(pb);
    Process process = pb.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
    if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
      process.destroyForcibly();
      throw new IllegalStateException("timed out after " + seconds + "s: " + cmd.get(0));
    }
    if (process.exitValue() != 0)
      throw new IllegalStateException(cmd.get(0) + " exited " + process.exitValue() + ":\n" + output);
    return output;
  }

  private static String parseVersion(String output) {
    Matcher build = BUILD_TAG.matcher(output);
    if (build.find()) return build.group(1).trim();
    Matcher quote = VERSION_QUOTE.matcher(output);
    if (quote.find()) return quote.group(1).trim();
    throw new IllegalStateException("could not parse JDK version from:\n" + output);
  }

  private static int parseMajor(String version) {
    String value = version.startsWith("1.") ? version.substring(2) : version;
    int end = 0;
    while (end < value.length() && Character.isDigit(value.charAt(end))) end++;
    if (end == 0) throw new IllegalStateException("could not parse JDK major from: " + version);
    return Integer.parseInt(value.substring(0, end));
  }

  private static Path harnessTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", exeName(name));
  }

  private static String exeName(String name) {
    return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win") ? name + ".exe" : name;
  }
}
