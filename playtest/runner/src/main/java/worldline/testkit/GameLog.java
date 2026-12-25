package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds in the log of a game why it stopped. */
final class GameLog {
    /** The harness names the log of the game that failed. */
    private static final Pattern SEE = Pattern.compile("\\(see (\\S+\\.log)\\)");
    private static final List<Pattern> ERRORS = List.of(
            Pattern.compile("^Exception in thread |_REFUSED |FormattedException"),
            Pattern.compile("(Exception|Error)\\b"));

    private GameLog() {
    }

    /** The first error and what caused it, or the last lines, without the notes of the harness. */
    static String cause(Path log) throws IOException {
        String text = ModLoadProof.strip(Files.readString(log, StandardCharsets.ISO_8859_1));
        List<String> lines = text.lines().filter(line -> !line.isBlank()
                && !line.matches("(LOCKSTEP|CLIENTSTEP)_AGENT_(UN)?LISTED.*")).toList();
        for (Pattern error : ERRORS) {
            for (int first = 0; first < lines.size(); first++) {
                if (error.matcher(lines.get(first)).find() && !lines.get(first).startsWith("WARNING: ")) {
                    return String.join("\n", lines.stream().skip(first)
                            .filter(line -> !line.startsWith("\tat ")).limit(8).toList());
                }
            }
        }
        return String.join("\n", lines.subList(Math.max(0, lines.size() - 12), lines.size()));
    }

    /** {@code message}, with the cause from the log it points to. */
    static String explain(String message) throws IOException {
        Matcher named = SEE.matcher(message);
        return !named.find() || !Files.isRegularFile(Path.of(named.group(1))) ? message
                : message + "\n" + cause(Path.of(named.group(1)));
    }
}
