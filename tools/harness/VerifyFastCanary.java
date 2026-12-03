import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * The live half of the verify-fast self-test, run by {@code Gate.java --changed} before any selected
 * oracle: copies the smallest server lockstep case (m1-world) into
 * {@code .worldline/verify-fast-canary/}, changes one hex digit of its frozen hash in that copy, and
 * requires a fast verify of the copy ({@link VerifyMode#EVIDENCE_ENV}) to fail with a divergence. It
 * costs one official game process. The repository's own evidence is only read.
 */
final class VerifyFastCanary {
  static final String CASE = "m1-world";

  private VerifyFastCanary() {
  }

  static void run(Path root) throws Exception {
    Path source = root.resolve(ServerLockstep.EVIDENCE), copy = root.resolve(".worldline/verify-fast-canary");
    if (Files.exists(copy))
      SafeTreeDelete.delete(copy);
    Files.createDirectories(copy);
    for (String suffix : List.of(".script", ".sha256", ".trace"))
      if (Files.isRegularFile(source.resolve(CASE + suffix)))
        Files.copy(source.resolve(CASE + suffix), copy.resolve(CASE + suffix));
    String frozen = Files.readString(copy.resolve(CASE + ".sha256"), StandardCharsets.UTF_8);
    char first = frozen.charAt(0);
    Files.writeString(copy.resolve(CASE + ".sha256"), (first == '0' ? '1' : '0') + frozen.substring(1),
        StandardCharsets.UTF_8);
    Path log = root.resolve(".worldline/verify-fast-canary.log");
    ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
        "-Xmx1g", "tools/harness/Gate.java", "--server-lockstep", "verify", "--fast").directory(root.toFile())
        .redirectErrorStream(true).redirectOutput(log.toFile());
    builder.environment().put(VerifyMode.ENV, "fast");
    builder.environment().put(VerifyMode.EVIDENCE_ENV, copy.toString());
    GameJdk.load(root).selectTwin(root, "vanilla/server-simulation", builder.environment());
    builder.environment().remove("DISPLAY");
    builder.environment().remove("WAYLAND_DISPLAY");
    Process process = builder.start();
    if (!process.waitFor(1800, TimeUnit.SECONDS)) {
      process.descendants().forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException("verify-fast canary timed out; see " + log);
    }
    String output = Files.readString(log, StandardCharsets.UTF_8);
    if (process.exitValue() == 0 || !output.contains(CASE + " diverged from its frozen sha256"))
      throw new IllegalStateException("verify-fast accepted a mutated frozen hash; see " + log);
    SafeTreeDelete.delete(copy);
    System.out.println("verify-fast canary: a one-byte change to the frozen " + CASE + " hash FAILS, as required");
  }
}
