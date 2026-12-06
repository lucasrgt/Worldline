import java.io.*;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.*;
/** Repeats the official twelve-versus-thirteen piston boundary in fresh worlds. */
public final class PistonPushLimitCycle {
  private static final String ID = "m147-piston-push-limit";
  private final Path root = Paths.get("").toAbsolutePath().normalize(),
                     smoke = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(ID),
                     scenario = root.resolve("oracles/protocol/scenarios").resolve(ID),
                     build = root.resolve(".worldline/smokes").resolve(ID);
  private final Properties config = new Properties(), artifact = new Properties();
  public static void main(String[] a) {
    if (!Arrays.equals(a, new String[] {ID})) {
      System.err.println("usage: java oracles/protocol/runners/PistonPushLimitCycle.java " + ID);
      System.exit(2);
    }
    try {
      new PistonPushLimitCycle().execute();
    } catch (Exception e) {
      System.err.println("piston push limit failed: " + e.getMessage());
      System.exit(1);
    }
  }
  private void execute() throws Exception {
    load(smoke.resolve("smoke.properties"), config);
    load(root.resolve("games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties"), artifact);
    require(ID.equals(value(config, "id"))
            && value(config, "server.jar.sha256").equals(value(artifact, "expected.sha256")),
        "descriptor drift");
    Path official = root.resolve(value(artifact, "local.path")).normalize();
    verifyArtifact(official);
    recreate(build);
    Path classes = compile();
    Pair first = pair(classes, official, "first"), second = pair(classes, official, "second");
    require(first.signal.equals(second.signal) && first.trace.equals(second.trace)
            && first.signature.equals(second.signature),
        "fresh limit pairs diverged");
    String expected = value(config, "expected.signature");
    if (expected.equals("pending") || Boolean.getBoolean("worldline.m147.diagnostic")) {
      System.out.println("M147 piston push limit diagnostic passed; qualification not attempted");
      System.out.println("  " + first.signal);
      System.out.println("  trace: " + first.trace);
      System.out.println("  signature: " + first.signature);
      return;
    }
    require(
        first.signal.equals(value(config, "expected.signal")) && first.signature.equals(expected),
        "M147 frozen evidence drift");
    Files.writeString(build.resolve("evidence.txt"),
        "id=" + ID + "\nservers=4\nclients=8\nfirst=" + first.signal + "\nsecond=" + second.signal
            + "\ntrace=" + first.trace + "\nsignature=" + first.signature + "\n",
        StandardCharsets.UTF_8);
    System.out.println("M147 piston push limit passed");
    System.out.println("  " + first.signal);
    System.out.println("  signature: " + first.signature);
  }
  private Pair pair(Path classes, Path official, String name) throws Exception {
    String capacity = run(
               classes, official, build.resolve(name + "-12"), value(config, "capacity.blocks")),
           rejected = run(
               classes, official, build.resolve(name + "-13"), value(config, "rejected.blocks"));
    String signal = "capacity{" + capacity + "},overlimit{" + rejected + "}",
           trace = "v1|server=official-b1.7.3|seed=" + value(config, "seed")
        + "|fixture=up-piston33+alternating-stone1-cobble4+lever69|settle="
        + value(config, "fixture.settle.ticks") + "+" + value(config, "signal.settle.ticks")
        + "ticks|cause=packet15-lever-activate|effect=official-piston-limit-12-accept-13-reject|observation=fresh-login-packet51|"
        + signal + "|disconnect=clean";
    return new Pair(signal, trace, sha(trace));
  }
  private String run(Path classes, Path official, Path workspace, String count) throws Exception {
    String output = capture(root,
        Arrays.asList("java", "-classpath", classpath(classes),
            "worldline.smoke.pistonlimitb173.PistonPushLimitSmoke", official.toString(),
            workspace.toString(), Integer.toString(freePort()), value(config, "seed"),
            value(config, "username") + count, value(config, "target.chunk.x"),
            value(config, "target.chunk.z"), value(config, "fixture.settle.ticks"),
            value(config, "signal.settle.ticks"), count));
    return line(output, "WORLDLINE_M147_COMPONENT=");
  }
  private Path compile() throws Exception {
    Path output = build.resolve("adapter-classes");
    Files.createDirectories(output);
    List<String> command = new ArrayList<>(
        Arrays.asList("javac", "-encoding", "UTF-8", "--release", "8", "-Xlint:all,-options",
            "-Werror", "-classpath", classpath(output), "-d", output.toString()));
    command.addAll(javaFiles(root.resolve("playtest/await/src/main/java")));
    command.addAll(javaFiles(root.resolve("games/b1.7.3/adapters/server/src/main/java")));
    command.addAll(javaFiles(scenario.resolve("src")));
    capture(root, command);
    return output;
  }
  private void verifyArtifact(Path p) throws Exception {
    SmokeSupport.verifyArtifact(p, artifact);
  }
  private List<String> javaFiles(Path s) throws IOException {
    return SmokeSupport.javaFiles(s);
  }
  private String capture(Path d, List<String> c) throws Exception {
    return SmokeSupport.capture(d, c);
  }
  private void recreate(Path t) throws IOException {
    SmokeSupport.recreate(root, t);
  }
  private void load(Path p, Properties t) throws IOException {
    SmokeSupport.load(p, t);
  }
  private String value(Properties p, String k) {
    return SmokeSupport.value(p, k);
  }
  private String digest(Path p, String a) throws Exception {
    return SmokeSupport.digest(p, a);
  }
  private String sha(String s) throws Exception {
    return HexFormat.of().formatHex(
        MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
  }
  private int freePort() throws IOException {
    return SmokeSupport.freePort();
  }
  private String classpath(Path classes) {
    return classes + System.getProperty("path.separator") + product("api")
        + System.getProperty("path.separator") + product("testapi");
  }
  private Path product(String n) {
    return SmokeSupport.product(root, n);
  }
  private String separator() {
    return System.getProperty("path.separator");
  }
  private String line(String o, String p) {
    return SmokeSupport.line(o, p);
  }
  private static void require(boolean v, String m) {
    if (!v)
      throw new IllegalStateException(m);
  }
  private static final class Pair {
    final String signal, trace, signature;
    Pair(String s, String t, String h) {
      signal = s;
      trace = t;
      signature = h;
    }
  }
}
