import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Positive and fail-closed self-tests for {@link HarnessRelease8Check}. */
public final class HarnessRelease8CheckTest {
  private HarnessRelease8CheckTest() {
  }

  public static void main(String[] arguments) throws Exception {
    if (arguments.length != 0) {
      throw new IllegalArgumentException("no arguments expected");
    }
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    Path temp = Files.createTempDirectory("worldline-r8-check-test-");
    try {
      Path ok = write(temp, "Ok.java",
          "final class Ok { int f(int x) { switch (x) { case 1: return 2; default: return 3; } } }\n");
      HarnessRelease8Check.parseRelease8(compiler, temp, "ok", List.of(ok));
      HarnessRelease8Check.compileRelease8(
          compiler, temp, "ok", List.of(ok), List.of(), temp.resolve("out-ok"));

      Path rec = write(temp, "BadRecord.java", "record BadRecord(int x) {}\n");
      expectFail(() -> HarnessRelease8Check.parseRelease8(compiler, temp, "rec", List.of(rec)));

      Path varSrc = write(temp, "BadVar.java", "class BadVar { void f() { var x = 1; } }\n");
      expectFail(() -> HarnessRelease8Check.parseRelease8(compiler, temp, "var", List.of(varSrc)));

      Path sw = write(temp, "BadSwitch.java",
          "class BadSwitch { int f(int x) { return switch (x) { default -> 1; }; } }\n");
      expectFail(() -> HarnessRelease8Check.parseRelease8(compiler, temp, "sw", List.of(sw)));

      Path pat = write(temp, "BadPat.java",
          "class BadPat { int f(Object o) { return o instanceof String s ? s.length() : 0; } }\n");
      expectFail(() -> HarnessRelease8Check.parseRelease8(compiler, temp, "pat", List.of(pat)));

      Path api = write(temp, "BadApi.java",
          "import java.util.List; class BadApi { Object f() { return List.of(1); } }\n");
      expectFail(() -> HarnessRelease8Check.compileRelease8(
          compiler, temp, "api", List.of(api), List.of(), temp.resolve("out-api")));
    } finally {
      SafeTreeDelete.delete(temp);
    }
    System.out.println("  harness release-8 self-test: passed");
  }

  private static Path write(Path dir, String name, String content) throws Exception {
    Path file = dir.resolve(name);
    Files.writeString(file, content, StandardCharsets.UTF_8);
    return file;
  }

  private static void expectFail(Action action) {
    try {
      action.run();
    } catch (Exception expected) {
      return;
    }
    throw new IllegalStateException("expected release-8 check to fail");
  }

  @FunctionalInterface
  private interface Action {
    void run() throws Exception;
  }
}
