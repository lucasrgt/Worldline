import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Rejects git merge conflict markers across all non-binary tracked files in the repository. */
final class ConflictMarkerCheck {
    private static final String LEFT = "<<<" + "<<<<";
    private static final String LEFT_PREFIX = LEFT + " ";
    private static final String MIDDLE = "===" + "====";
    private static final String RIGHT = ">>>" + ">>>>";
    private static final String RIGHT_PREFIX = RIGHT + " ";

    private ConflictMarkerCheck() { }

    static void execute(Path root) throws IOException {
        List<Path> sorted = new ArrayList<>(SmokeTrackedFiles.read(root));
        Collections.sort(sorted);
        int checked = checkFiles(root, sorted);
        System.out.println("  conflict markers: " + checked + " tracked text files clean");
    }

    static int checkFiles(Path root, Collection<Path> files) throws IOException {
        int checked = 0;
        for (Path path : files) {
            if (!Files.isRegularFile(path)) continue;
            byte[] bytes = Files.readAllBytes(path);
            if (isBinary(bytes)) continue;
            checkText(root.relativize(path).toString(), bytes);
            checked++;
        }
        return checked;
    }

    static void checkText(String displayPath, byte[] bytes) throws IOException {
        if (isBinary(bytes)) return;
        String text = decodeUtf8(bytes);
        int start = 0;
        int lineNumber = 1;
        while (start <= text.length()) {
            int end = text.indexOf('\n', start);
            String raw = end < 0 ? text.substring(start) : text.substring(start, end);
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (isConflictMarkerLine(line))
                throw new IllegalStateException(
                        "git conflict marker in " + displayPath + ":" + lineNumber + ": " + line);
            if (end < 0) break;
            start = end + 1;
            lineNumber++;
        }
    }

    static boolean isConflictMarkerLine(String line) {
        return line.equals(LEFT) || line.startsWith(LEFT_PREFIX)
                || line.equals(MIDDLE)
                || line.equals(RIGHT) || line.startsWith(RIGHT_PREFIX);
    }

    private static boolean isBinary(byte[] bytes) {
        for (byte value : bytes) if (value == 0) return true;
        return false;
    }

    private static String decodeUtf8(byte[] bytes) throws CharacterCodingException {
        return StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPLACE)
                .onUnmappableCharacter(CodingErrorAction.REPLACE)
                .decode(ByteBuffer.wrap(bytes)).toString();
    }
}
