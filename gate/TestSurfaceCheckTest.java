import java.util.List;
import java.util.Map;

/** Self-test for the unit-suite reachability of {@link TestSurfaceCheck}. */
public final class TestSurfaceCheckTest {
    private static final Map<String, String> SOURCES = Map.of(
            "a.ListedTest", "class ListedTest { public static void main(String[] a) { HelperTest.execute(); } }",
            "a.HelperTest", "class HelperTest { public static void main(String[] a) { NestedTest.execute(); } }",
            "a.NestedTest", "class NestedTest { public static void main(String[] a) { } }",
            "a.OrphanTest", "class OrphanTest { public static void main(String[] a) { } }",
            "b.OrphanTestSupport", "class OrphanTestSupport { static void help() { } }",
            "b.Fixture", "class Fixture { }");

    private TestSurfaceCheckTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        List<String> unreached = TestSurfaceCheck.unreached(List.of("a.ListedTest"), SOURCES);
        if (!unreached.equals(List.of("a.OrphanTest")))
            throw new IllegalStateException("expected the orphan test class alone, got " + unreached);
        if (!TestSurfaceCheck.unreached(List.of("a.ListedTest", "a.OrphanTest"), SOURCES).isEmpty())
            throw new IllegalStateException("a listed class was reported as unreached");
        fails(() -> TestSurfaceCheck.unreached(List.of("a.ListedTest", "a.RenamedTest"), SOURCES),
                "a listed suite without a source passed");
        fails(() -> TestSurfaceCheck.unreached(List.of("a.ListedTest", "a.ListedTest"), SOURCES),
                "a suite listed twice passed");
        System.out.println("  test surface self-test: passed");
    }

    private static void fails(Runnable check, String message) {
        try {
            check.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new IllegalStateException(message);
    }
}
