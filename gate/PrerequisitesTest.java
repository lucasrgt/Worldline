import java.util.List;

/** Self-test for the report of {@link Prerequisites}. */
public final class PrerequisitesTest {
    private PrerequisitesTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        List<Prerequisites.Check> checks = List.of(new Prerequisites.Check("python3", "ok", "Python 3.12.3", "-"),
                new Prerequisites.Check("tokei", "MISSING", "not on \"PATH\"", "source-policy"),
                new Prerequisites.Check("host", "note", "verified on Linux", "-"));
        List<String> lines = Prerequisites.lines(checks);
        require(lines.get(0).equals("  ok       python3: Python 3.12.3"), "wrong ok line: " + lines.get(0));
        require(lines.get(1).equals("  MISSING  tokei: not on \"PATH\" (needed by: source-policy)"),
                "wrong missing line: " + lines.get(1));
        require(!checks.get(2).missing() && checks.get(1).missing(), "a note must not count as missing");
        String json = Prerequisites.json(checks);
        require(json.startsWith("[{\"name\":\"python3\",\"state\":\"ok\"") && json.contains("not on \\\"PATH\\\""),
                "wrong json: " + json);
        List<Prerequisites.Check> real = Prerequisites.checks(java.nio.file.Path.of("").toAbsolutePath().normalize());
        require(real.stream().anyMatch(check -> check.name().equals("git history") && !check.missing()),
                "the repository's own history was reported as missing: " + Prerequisites.lines(real));
        System.out.println("  prerequisites self-test: passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
