import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Self-test for {@link TestInputs} and the undeclared-input check of {@link TestSurfaceCheck}. */
public final class TestInputsTest {
    private TestInputsTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Files.createTempDirectory("worldline-test-inputs-");
        try {
            Files.createDirectories(root.resolve("gate/quality"));
            Files.createDirectories(root.resolve("docs/pages"));
            Files.writeString(root.resolve("docs/pages/a.md"), "one\n", StandardCharsets.UTF_8);
            Files.writeString(root.resolve("docs/keys.md"), "keys\n", StandardCharsets.UTF_8);
            Files.writeString(root.resolve(TestInputs.FILE), "schema=1\na.DocTest=docs/keys.md,docs/pages\n",
                    StandardCharsets.UTF_8);
            TestInputs inputs = TestInputs.load(root);
            require(inputs.suites().equals(List.of("a.DocTest")) && inputs.of("a.OtherTest").isEmpty(),
                    "wrong suites");
            require(inputs.covers("a.DocTest", "docs/keys.md") && inputs.covers("a.DocTest", "docs/pages/a.md")
                    && !inputs.covers("a.DocTest", "docs/pages-old/a.md")
                    && !inputs.covers("a.OtherTest", "docs/keys.md"), "wrong cover");
            String before = inputs.digest("a.DocTest"), none = inputs.digest("a.OtherTest");
            require(before.equals(inputs.digest("a.DocTest")) && !before.equals(none), "the digest is not stable");
            Files.writeString(root.resolve("docs/pages/a.md"), "two\n", StandardCharsets.UTF_8);
            require(!before.equals(inputs.digest("a.DocTest")), "an edited input kept the digest");
            Map<String, String> sources = Map.of(
                    "a.DocTest", "class DocTest { String page = \"docs/keys.md\"; Helper h; }",
                    "a.Helper", "class Helper { String other = \"docs/pages/a.md\"; String no = \"docs/no.md\"; }",
                    "a.OtherTest", "class OtherTest { String page = \"docs/keys.md\"; }");
            Set<String> paths = Set.of("docs", "docs/keys.md", "docs/pages", "docs/pages/a.md");
            List<String> undeclared = TestSurfaceCheck.undeclared(List.of("a.DocTest", "a.OtherTest"), sources, paths,
                    inputs);
            require(undeclared.equals(List.of("a.OtherTest: docs/keys.md")), "wrong undeclared: " + undeclared);
            Files.delete(root.resolve("docs/keys.md"));
            boolean failed = false;
            try { inputs.digest("a.DocTest"); } catch (IllegalStateException expected) { failed = true; }
            require(failed, "a missing declared input passed");
        } finally {
            SafeTreeDelete.delete(root);
        }
        System.out.println("  test inputs self-test: passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
