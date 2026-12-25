import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** A missing file, a missing heading and a repeated heading; code, web and site links are not checked. */
public final class DocsLinkCheckTest {
    private DocsLinkCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("worldline-docs-links-");
        try {
            Path page = root.resolve("page.md");
            Files.writeString(root.resolve("other.md"), "# Other\n\n## Trace (`v1`)\n\n## Trace (`v1`)\n");
            Files.writeString(page, String.join("\n", "# Page", "[a](other.md#trace-v1) [b](other.md#trace-v1-1)",
                    "[c](#page) [d](https://example.invalid/x) [e](/media/x.png \"X\") `[f](gone.md)`", "```",
                    "[g](gone.md)", "```", ""));
            require(problems(root, page).isEmpty(), "a good link was reported: " + problems(root, page));
            Files.writeString(page, "[a](gone.md)\n[b](other.md#trace-v1-2)\n[c](#page)\n");
            require(problems(root, page).equals(List.of("broken link in page.md: gone.md",
                    "broken link in page.md: other.md#trace-v1-2", "broken link in page.md: #page")),
                    "wrong problems: " + problems(root, page));
        } finally { SafeTreeDelete.delete(root); }
        System.out.println("  docs link self-test: passed");
    }

    private static List<String> problems(Path root, Path page) throws Exception {
        return new DocsLinkCheck().problems(root, List.of(page));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
