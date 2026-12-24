import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Client lockstep oracle: runs a {@code client-script 1} through the mapped twin (RetroMCP
 * recompiled client) and the official twin (the same driver remapped onto the untouched client
 * JAR), each twice in fresh headless JVMs, and requires four byte-identical
 * {@code client-trace} files (level 1 to 5, the script's {@code trace} key; 1 to 3 for 1.2.5).
 * {@code --game b1.7.3} (the default) or {@code --game 1.2.5} picks the client; see
 * docs/reference/client-simulation.md.
 *
 * <p>This single-file JDK 21 entry point compiles {@code oracles/client-simulation/runner/*.java}
 * (plus {@code oracles/harness/HexDigest} and {@code SafeTreeDelete}) into
 * {@code .worldline/clientstep/runner} and dispatches to {@code ClientstepRunner}.
 *
 * <pre>
 * java oracles/client-simulation/ClientLockstep.java verify              # frozen evidence
 * java oracles/client-simulation/ClientLockstep.java freeze              # rewrite frozen hashes
 * java oracles/client-simulation/ClientLockstep.java verify:NAME         # one evidence script
 * java oracles/client-simulation/ClientLockstep.java freeze:NAME         # refreeze one script
 * java oracles/client-simulation/ClientLockstep.java NAME                # one evidence script, unchecked
 * java oracles/client-simulation/ClientLockstep.java generate-SEED[-TICKS] # generated inputs
 * CLIENTSTEP_SCRIPT=PATH java oracles/client-simulation/ClientLockstep.java run
 * CLIENTSTEP_COVERAGE=1 ...                                             # plus JaCoCo of the client JAR
 * java oracles/client-simulation/ClientLockstep.java window:NAME         # real window in a private X display
 * java oracles/client-simulation/ClientLockstep.java connect-verify       # evidence/connect, official server
 * java oracles/client-simulation/ClientLockstep.java verify --game 1.2.5  # the 1.2.5 client evidence
 * </pre>
 */
public final class ClientLockstep {
  private static final List<String> CASE_LEDGER = List.of("oracles/harness/CaseLedger.java",
      "oracles/harness/CaseKeys.java", "oracles/harness/CaseRun.java", "oracles/harness/CaseEvents.java",
      "oracles/harness/CaseStore.java", "oracles/harness/CaseCache.java", "oracles/harness/CaseDurations.java",
      "oracles/harness/CaseSuiteRun.java", "oracles/harness/ManifestCaseKeys.java",
      "oracles/harness/CaseDependencies.java", "oracles/harness/CaseSelection.java",
      "oracles/harness/HarnessLayout.java", "oracles/harness/CaseSides.java");

  private ClientLockstep() {
  }

  public static void main(String[] arguments) {
    try {
      if (Runtime.version().feature() != 21)
        throw new IllegalStateException("the client lockstep is pinned to JDK 21 (HashMap order)");
      List<String> rest = new ArrayList<>(Arrays.asList(arguments));
      boolean fast = rest.remove("--fast") || "fast".equals(System.getenv("WORLDLINE_VERIFY"));
      if (fast && !rest.stream().anyMatch(word -> word.matches("(connect-|window-|seams-)?verify([:-].+)?")))
        throw new IllegalArgumentException(String.join(" ", rest) + " refuses WORLDLINE_VERIFY=fast (verify only)");
      Path root = Path.of("").toAbsolutePath().normalize();
      if (!Files.isDirectory(root.resolve("oracles/client-simulation/runner")))
        throw new IllegalStateException("run from the Worldline repository root");
      Path classes = compileRunner(root);
      if (rest.size() == 1 && "--compile-only".equals(rest.get(0)))
        return;
      List<String> command = new ArrayList<>(List.of(javaTool("java"), "-Xmx1g", "-Djava.awt.headless=true"));
      Path runnerLog = root.resolve(".worldline/class-logs/client-runner.log");
      if ("record".equals(System.getenv("WORLDLINE_CASE_DEPENDENCIES"))) { // the runner's own classes join each case
        Files.createDirectories(runnerLog.getParent());
        Files.deleteIfExists(runnerLog);
        command.add("-Xlog:class+load=info:file=" + runnerLog);
      }
      command.addAll(List.of("-cp", classes.toString(), "ClientstepRunner"));
      command.addAll(rest);
      ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
      Map<String, String> environment = builder.environment();
      environment.remove("DISPLAY");
      environment.remove("WAYLAND_DISPLAY");
      environment.remove("XAUTHORITY");
      if (fast)
        environment.put("WORLDLINE_VERIFY", "fast");
      if ("record".equals(System.getenv("WORLDLINE_CASE_DEPENDENCIES")))
        environment.put("WORLDLINE_RUNNER_CLASS_LOG", runnerLog.toString());
      int exit = waitFor(builder.start(), timeoutSeconds());
      if (exit != 0)
        System.exit(exit);
    } catch (Exception error) {
      System.err.println("client lockstep failed: " + error.getMessage());
      System.exit(1);
    }
  }

  /**
   * The whole run's cap: {@code WORLDLINE_LOCKSTEP_TIMEOUT_SECONDS}, default four hours. Each case is
   * recorded in the ledger as it finishes, so a run stopped by the cap resumes with the cases it did not
   * finish; every game JVM keeps its own one-hour limit.
   */
  private static int timeoutSeconds() {
    String raw = System.getenv("WORLDLINE_LOCKSTEP_TIMEOUT_SECONDS");
    int value = raw == null || raw.isBlank() ? 14400 : Integer.parseInt(raw.trim());
    if (value < 60 || value > 172800)
      throw new IllegalArgumentException("WORLDLINE_LOCKSTEP_TIMEOUT_SECONDS must be 60 to 172800");
    return value;
  }

  /** Compiles the runner into a cleared flat class directory when its stamp is stale. */
  private static Path compileRunner(Path root) throws Exception {
    List<Path> sources = new ArrayList<>();
    try (Stream<Path> files = Files.list(root.resolve("oracles/client-simulation/runner"))) {
      files.filter(path -> path.toString().endsWith(".java")).sorted().forEach(sources::add);
    }
    sources.add(root.resolve("oracles/harness/HexDigest.java"));
    sources.add(root.resolve("oracles/harness/SafeTreeDelete.java"));
    sources.add(root.resolve("oracles/harness/BoundedSleep.java"));
    sources.add(root.resolve("oracles/harness/JvmThroughput.java"));
    sources.add(root.resolve("oracles/harness/CompileStamp.java"));
    sources.add(root.resolve("oracles/harness/SensitivityRun.java"));
    sources.add(root.resolve("oracles/harness/VerifyMode.java"));
    sources.add(root.resolve("oracles/harness/GameSlots.java"));
    sources.add(root.resolve("oracles/harness/VerifyReceipt.java"));
    sources.add(root.resolve("oracles/harness/TwinJava.java"));
    sources.add(root.resolve("oracles/harness/GameJdk.java"));
    sources.add(root.resolve("oracles/harness/ObservedHashes.java"));
    sources.add(root.resolve("oracles/harness/ModDescriptors.java"));
    sources.add(root.resolve("oracles/harness/FreezeProof.java"));
    for (String ledger : CASE_LEDGER) // the per-case ledger (CaseSuiteRun) and its dependencies
      sources.add(root.resolve(ledger));
    sources.add(root.resolve("oracles/server-simulation/ServerLockstepModConfig.java"));
    sources.add(root.resolve("oracles/server-simulation/ServerLockstepBridge.java"));
    Path output = root.resolve(".worldline/clientstep/runner");
    Path stamp = output.resolveSibling("runner.stamp");
    List<String> javac = new ArrayList<>(List.of(javaTool("javac"), "-J-Xmx1g", "-encoding", "UTF-8",
        "--release", "21", "-Xlint:all,-options,-serial", "-Werror", "-d", output.toString()));
    sources.forEach(source -> javac.add(source.toString()));
    // reuse the runner while the JDK, this file and every source are unchanged (sources by size and time)
    StringBuilder key = new StringBuilder(System.getProperty("java.home")).append('\n')
        .append(System.getProperty("java.vm.version")).append('\n').append(String.join(" ", javac)).append('\n');
    for (Path source : sources)
      key.append(Files.size(source)).append(' ').append(Files.getLastModifiedTime(source).toMillis()).append('\n');
    Path self = root.resolve("oracles/client-simulation/ClientLockstep.java");
    key.append(Files.size(self)).append(' ').append(Files.getLastModifiedTime(self).toMillis()).append('\n');
    if (Files.isRegularFile(stamp) && Files.readString(stamp).contentEquals(key)
        && Files.isRegularFile(output.resolve("ClientstepRunner.class")))
      return output;
    Files.deleteIfExists(stamp);
    clear(output);
    Files.createDirectories(output);
    int exit = waitFor(new ProcessBuilder(javac).directory(root.toFile()).inheritIO().start(), 180);
    if (exit != 0)
      throw new IllegalStateException("javac of the client lockstep runner exited " + exit);
    Files.writeString(stamp, key);
    return output;
  }

  /** The runner classes live in the default package, so the output is one flat directory. */
  private static void clear(Path output) throws IOException {
    if (!Files.exists(output))
      return;
    try (Stream<Path> files = Files.list(output)) {
      for (Path file : files.toList()) {
        if (!Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
          throw new IllegalStateException("unexpected entry in " + output + ": " + file);
        Files.delete(file);
      }
    }
  }

  private static int waitFor(Process process, int seconds) throws Exception {
    if (process.waitFor(seconds, TimeUnit.SECONDS))
      return process.exitValue();
    process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
        .forEach(ProcessHandle::destroyForcibly);
    process.destroyForcibly();
    throw new IllegalStateException("client lockstep timed out after " + seconds + "s");
  }

  private static String javaTool(String name) {
    return Path.of(System.getProperty("java.home"), "bin", name).toString();
  }
}
