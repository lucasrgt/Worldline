import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Self-test for {@link ConflictMarkerCheck}. */
public final class ConflictMarkerCheckTest {
    private static final String START = "<<<" + "<<<<";
    private static final String SEP = "===" + "====";
    private static final String END = ">>>" + ">>>>";

    private ConflictMarkerCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Path.of("").toAbsolutePath().normalize();
        ConflictMarkerCheck.checkFiles(root, List.of(root.resolve("tools/toolchains/NOTICE")));
        accept("notice-banner", ("Product\n" + "=".repeat(47) + "\nCopyright\n"));
        accept("longer-equals-divider", "title\n========\nsection\n");
        accept("indented-equals", "  " + SEP + "\n");
        reject("start-with-branch", "ok\n" + START + " HEAD\nline\n", ":2:");
        reject("bare-start", START + "\n", ":1:");
        reject("separator-crlf", "ok\r\n" + SEP + "\r\n", ":2:");
        reject("end-with-branch", END + " branch-name\n", ":1:");
        reject("bare-end", "a\nb\n" + END, ":3:");
        byte[] binary = ("ok\n" + SEP + "\n\0binary").getBytes(StandardCharsets.UTF_8);
        ConflictMarkerCheck.checkText("binary.bin", binary);
        testDirectoryCheck();
        System.out.println("ConflictMarkerCheckTest: ok");
    }

    private static void testDirectoryCheck() throws IOException {
        Path temp = Files.createTempDirectory("conflict-marker-test");
        try {
            Path clean = temp.resolve("clean.txt");
            Path banner = temp.resolve("NOTICE");
            Files.writeString(clean, "alpha\nbeta\n", StandardCharsets.UTF_8);
            Files.writeString(banner, "Header\n" + "=".repeat(47) + "\nBody\n", StandardCharsets.UTF_8);
            int checked = ConflictMarkerCheck.checkFiles(temp, Arrays.asList(clean, banner));
            if (checked != 2) throw new IllegalStateException("expected 2 clean files, got " + checked);
            Path dirty = temp.resolve("dirty.txt");
            Files.writeString(dirty, "line\n" + START + " mine\n", StandardCharsets.UTF_8);
            boolean failed = false;
            try {
                ConflictMarkerCheck.checkFiles(temp, List.of(dirty));
            } catch (IllegalStateException expected) {
                failed = expected.getMessage().contains("dirty.txt:2:");
            }
            if (!failed) throw new IllegalStateException("expected dirty.txt rejection");
        } finally {
            SafeTreeDelete.delete(temp);
        }
    }

    private static void accept(String name, String text) throws IOException {
        try {
            ConflictMarkerCheck.checkText(name, text.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalStateException error) {
            throw new IllegalStateException("false positive on " + name + ": " + error.getMessage(), error);
        }
    }

    private static void reject(String name, String text, String expectedToken) throws IOException {
        try {
            ConflictMarkerCheck.checkText(name, text.getBytes(StandardCharsets.UTF_8));
        } catch (IllegalStateException expected) {
            if (!expected.getMessage().contains(expectedToken))
                throw new IllegalStateException("unexpected message for " + name + ": " + expected.getMessage());
            return;
        }
        throw new IllegalStateException("expected conflict marker rejection for " + name);
    }
}
