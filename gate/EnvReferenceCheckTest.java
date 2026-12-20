import java.util.List;
import java.util.Set;

/**
 * Self-test for {@link EnvReferenceCheck}. The check scans this file too, so a name it invents is joined
 * from two parts and never stands here as a whole string literal.
 */
public final class EnvReferenceCheckTest {
    private static final String PREFIX = "WORLDLINE_";
    private static final String SLOTS = PREFIX + "SLOTS", MARKER = PREFIX + "MARKER", NEW = PREFIX + "NEW";
    private static final String PAGE = String.join("\n",
            "| Variable | Default | Effect | Read by |",
            "| --- | --- | --- | --- |",
            "| `WORLDLINE_SLOTS` | `8` | Number of slots. Not `WORLDLINE_OTHER`. | `GameSlots.java` |",
            "",
            "- `WORLDLINE_MARKER`: a line a tool prints.",
            "");

    private EnvReferenceCheckTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Set<String> names = EnvReferenceCheck.literals("String a = System.getenv(\"WORLDLINE_SLOTS\");\n"
                + "// \"WORLDLINE_MARKER\"\nout.println(\"WORLDLINE_RESULT=PASS\"); x(\"worldline_lower\");");
        require(names.equals(Set.of(SLOTS, MARKER)), "wrong literals: " + names);
        require(EnvReferenceCheck.problems(names, PAGE).isEmpty(), "a page in step with the code failed");
        List<String> missing = EnvReferenceCheck.problems(Set.of(SLOTS, NEW), PAGE);
        require(missing.size() == 2 && missing.get(0).endsWith("has no entry for " + NEW)
                && missing.get(1).endsWith("lists " + MARKER + ", which no code names"), "wrong: " + missing);
        List<String> twice = EnvReferenceCheck.problems(names, PAGE + "| `WORLDLINE_SLOTS` | again |\n");
        require(twice.size() == 1 && twice.get(0).endsWith("lists WORLDLINE_SLOTS 2 times"), "wrong: " + twice);
        System.out.println("  environment reference self-test: passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
