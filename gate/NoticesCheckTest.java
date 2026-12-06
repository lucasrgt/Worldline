import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Isolated positive and fail-closed checks for NoticesCheck. */
public final class NoticesCheckTest {
    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Files.createTempDirectory("worldline-notices-check-").toAbsolutePath();
        try {
            fixture(root);
            List<String> ok = NoticesCheck.check(root, root.resolve(".worldline/dist"));
            require(ok.isEmpty(), "expected clean notices fixture, got: " + ok);

            String originalNotices = Files.readString(root.resolve("THIRD_PARTY_NOTICES.md"), StandardCharsets.UTF_8);
            String droppedRow = originalNotices.replace(
                    "| mod-a | MIT | `https://example.invalid/mod-a.jar` |\n", "");
            Files.writeString(root.resolve("THIRD_PARTY_NOTICES.md"), droppedRow, StandardCharsets.UTF_8);
            List<String> missingUrl = NoticesCheck.check(root, root.resolve(".worldline/dist"));
            require(missingUrl.stream().anyMatch(m -> m.contains("https://example.invalid/mod-a.jar")),
                    "expected missing mod URL failure, got: " + missingUrl);
            Files.writeString(root.resolve("THIRD_PARTY_NOTICES.md"), originalNotices, StandardCharsets.UTF_8);

            Path badZip = root.resolve(".worldline/dist/cli/broken.zip");
            writeZip(badZip, false);
            List<String> missingZipNotice = NoticesCheck.check(root, root.resolve(".worldline/dist"));
            require(missingZipNotice.stream().anyMatch(m -> m.contains("THIRD_PARTY_NOTICES.md")),
                    "expected missing zip notice failure, got: " + missingZipNotice);
        } finally {
            SafeTreeDelete.delete(root);
        }
        System.out.println("  notices self-test: passed");
    }

    private static void fixture(Path root) throws IOException {
        write(root, "THIRD_PARTY_NOTICES.md", "# Notices\n\n| Item | License | URL |\n| --- | --- | --- |\n"
                + "| game | Proprietary | `https://example.invalid/client.jar` |\n"
                + "| loader | Apache-2.0 | `https://example.invalid/loader.jar` |\n"
                + "| mod-a | MIT | `https://example.invalid/mod-a.jar` |\n"
                + "| tc | MIT | `https://example.invalid/tc.tar.gz` |\n"
                + "| map | CC0-1.0 | `https://example.invalid/map.jar` |\n");
        write(root, "games/b1.7.3/artifacts/game.properties", "url=https://example.invalid/client.jar\n");
        write(root, "loaders/artifacts/loader.properties", "url=https://example.invalid/loader.jar\n");
        write(root, "loaders/mods/mod-a.properties", "url=https://example.invalid/mod-a.jar\n");
        write(root, "toolchains/artifacts/tc.properties", "url=https://example.invalid/tc.tar.gz\n");
        write(root, "games/b1.7.3/mappings/map.properties", "url=https://example.invalid/map.jar\n");
        writeZip(root.resolve(".worldline/dist/cli/ok.zip"), true);
    }

    private static void writeZip(Path path, boolean includeNotices) throws IOException {
        Files.createDirectories(path.getParent());
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(path))) {
            out.putNextEntry(new ZipEntry("LICENSE"));
            out.write("MIT\n".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            if (includeNotices) {
                out.putNextEntry(new ZipEntry("THIRD_PARTY_NOTICES.md"));
                out.write("# Notices\n".getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
    }

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
