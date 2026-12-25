package worldline.testkit;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Traces kept between runs, compressed, so the official game records each of them once. */
final class FrozenTraceStore {
    private FrozenTraceStore() {
    }

    /** The kept trace, or null when there is none or the file is damaged. */
    static String read(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try (InputStream in = new GZIPInputStream(Files.newInputStream(file))) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException damaged) {
            return null;
        }
    }

    static void write(Path file, String trace) throws IOException {
        Files.createDirectories(file.getParent());
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(file))) {
            out.write(trace.getBytes(StandardCharsets.UTF_8));
        }
    }
}
