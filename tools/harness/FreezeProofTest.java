import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Self-test of FreezeProof in a private git repository: a case keeps its 4/4 proof only while its script,
 * the toolchain paths and its frozen hash are unchanged since the commit of its full receipt, with the
 * running harness JDK and the running game JDK (the twin JVM); a confirmed case chains to the commit of its
 * own 4/4 run.
 */
public final class FreezeProofTest {
  private static final String A = "a".repeat(64), B = "b".repeat(64);

  private FreezeProofTest() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 0)
      throw new IllegalArgumentException("no arguments expected");
    Path dir = Path.of("").toAbsolutePath().normalize().resolve(".worldline/freeze-proof-test");
    if (Files.exists(dir))
      SafeTreeDelete.delete(dir);
    Files.createDirectories(dir.resolve("artifacts"));
    Files.createDirectories(dir.resolve("receipts"));
    git(dir, "init", "-q");
    write(dir.resolve("artifacts/toolchain.properties"), "retromcp=1\n");
    write(dir.resolve("one.script"), "lockstep-script 2\n");
    write(dir.resolve("two.script"), "lockstep-script 2\n");
    git(dir, "add", "-A");
    git(dir, "commit", "-q", "-m", "base");
    String first = git(dir, "rev-parse", "HEAD");
    String jdk = System.getProperty("java.runtime.version");
    receipt(dir, "freeze", first, jdk, "case.one=" + A + "\ncase.two=" + A + "\n");
    List<String> toolchain = List.of("artifacts");
    FreezeProof proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(first.equals(proof.base("one", A, dir.resolve("one.script"))), "an unchanged case keeps its proof");
    require(proof.base("one", B, dir.resolve("one.script")) == null, "a different frozen hash runs 4/4");
    require(proof.base("three", A, dir.resolve("one.script")) == null, "a case without a receipt runs 4/4");
    write(dir.resolve("two.script"), "lockstep-script 2\nticks 5\n");
    require(proof.base("two", A, dir.resolve("two.script")) == null, "an uncommitted script edit runs 4/4");
    git(dir, "commit", "-q", "-am", "edit two");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(proof.base("two", A, dir.resolve("two.script")) == null, "a committed script edit runs 4/4");
    require(first.equals(proof.base("one", A, dir.resolve("one.script"))), "other cases keep their proof");
    String second = git(dir, "rev-parse", "HEAD");
    receipt(dir, "freeze", second, jdk, "case.one=" + A + "\ncase.two=" + A + "\nconfirmed.one=" + first + "\n");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(first.equals(proof.base("one", A, dir.resolve("one.script"))), "a confirmed case chains to its 4/4");
    require(second.equals(proof.base("two", A, dir.resolve("two.script"))), "a case run 4/4 is proven there");
    write(dir.resolve("artifacts/toolchain.properties"), "retromcp=2\n");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(proof.base("one", A, dir.resolve("one.script")) == null, "a toolchain change runs every case 4/4");
    require(proof.base("two", A, dir.resolve("two.script")) == null, "a toolchain change runs every case 4/4");
    git(dir, "checkout", "-q", "--", "artifacts");
    receipt(dir, "freeze", second, "8.0.0-other", "case.one=" + A + "\ncase.two=" + A + "\n");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(proof.base("one", A, dir.resolve("one.script")) == null, "another JDK's receipt proves nothing");
    String java8 = "1.8.0_514-b01";
    receipt(dir, "freeze", second, jdk, "game.jdk=" + java8 + "\ncase.one=" + A + "\n");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, jdk);
    require(proof.base("one", A, dir.resolve("one.script")) == null, "a game JDK change runs every case 4/4");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, java8);
    require(second.equals(proof.base("one", A, dir.resolve("one.script"))), "the same game JDK keeps its proof");
    receipt(dir, "freeze", second, jdk, "case.one=" + A + "\n");
    proof = FreezeProof.load(dir, dir.resolve("receipts"), toolchain, java8);
    require(proof.base("one", A, dir.resolve("one.script")) == null, "a receipt without game.jdk ran on the host"
        + " JDK and proves nothing for a JDK 8 twin");
    SafeTreeDelete.delete(dir);
    System.out.println("  freeze proof self-test: passed (12 decisions)");
  }

  private static void receipt(Path dir, String command, String commit, String jdk, String cases) throws Exception {
    write(dir.resolve("receipts/" + command + ".properties"), "schema=2\nmode=full\nresult=4/4 MATCH\ncommit="
        + commit + "\njdk=" + jdk + "\n" + cases);
  }

  private static void write(Path file, String text) throws Exception {
    Files.writeString(file, text, StandardCharsets.UTF_8);
  }

  private static String git(Path dir, String... arguments) throws Exception {
    List<String> command = new ArrayList<>(List.of("git", "-c", "user.name=t", "-c", "user.email=t@t", "-c",
        "commit.gpgsign=false", "-c", "core.hooksPath=/dev/null"));
    command.addAll(List.of(arguments));
    ProcessBuilder builder = new ProcessBuilder(command).directory(dir.toFile()).redirectErrorStream(true);
    builder.environment().keySet().removeIf(name -> name.startsWith("GIT_"));
    Process process = builder.start();
    String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
    require(process.waitFor() == 0, "git " + String.join(" ", arguments) + " failed: " + output);
    return output;
  }

  private static void require(boolean value, String message) {
    if (!value)
      throw new IllegalStateException("freeze proof self-test: " + message);
  }
}
