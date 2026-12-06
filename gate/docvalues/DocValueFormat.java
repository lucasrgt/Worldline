import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/** Shared formatting and input-reading helpers for deterministic doc-value generation. */
final class DocValueFormat {
    private DocValueFormat() { }

    static String plain(long n) {
        return Long.toString(n);
    }

    static String comma(long n) {
        return String.format(Locale.US, "%,d", n);
    }

    static String ratio(long a, long b) {
        return comma(a) + " / " + comma(b);
    }

    static String ratioPlain(long a, long b) {
        return a + "/" + b;
    }

    static String pct1(long a, long b) {
        if (b == 0) {
            return "n/a";
        }
        return String.format(Locale.US, "%.1f%%", Double.valueOf(a * 100.0 / b));
    }

    static String pct2(long a, long b) {
        if (b == 0) {
            return "n/a";
        }
        return String.format(Locale.US, "%.2f%%", Double.valueOf(a * 100.0 / b));
    }

    static String ratioPct1(long a, long b) {
        return ratio(a, b) + " (" + pct1(a, b) + ")";
    }

    static String ratioCompactPct1(long a, long b) {
        return comma(a) + " (" + pct1(a, b) + ")";
    }

    /** Computes signed 1-decimal percentage-point delta matching displayed 1dp percentages. */
    static String ppDiff1(long a, long reach, long raw) {
        if (reach == 0 || raw == 0) {
            return "n/a";
        }
        long diff = Math.round(a * 1000.0 / reach) - Math.round(a * 1000.0 / raw);
        return String.format(Locale.US, "%+.1fpp", Double.valueOf(diff / 10.0));
    }

    static long[] parseRatio(String value) {
        int slash = value.indexOf('/');
        if (slash < 0) {
            throw new IllegalArgumentException("Expected a/b ratio, got: " + value);
        }
        long a = Long.parseLong(value.substring(0, slash).trim());
        long b = Long.parseLong(value.substring(slash + 1).trim());
        return new long[] {a, b};
    }

    static List<String[]> readTsv(Path path, boolean skipHeader) throws IOException {
        List<String[]> rows = new ArrayList<>();
        boolean headerSeen = !skipHeader;
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            if (!headerSeen) {
                headerSeen = true;
                continue;
            }
            rows.add(line.split("\t", -1));
        }
        return rows;
    }

    static String[] readTsvHeader(Path path) throws IOException {
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (!line.isBlank() && !line.startsWith("#")) {
                return line.split("\t", -1);
            }
        }
        throw new IOException("No header in " + path);
    }

    static List<String> readNonCommentLines(Path path) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                lines.add(trimmed);
            }
        }
        return lines;
    }

    static Properties loadProps(Path path) throws IOException {
        return StrictProperties.load(path);
    }

    static List<String> splitCsv(String value) {
        List<String> out = new ArrayList<>();
        if (value == null || value.isBlank()) {
            return out;
        }
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                out.add(trimmed);
            }
        }
        return out;
    }

    static int countFiles(Path dir, String suffix) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return (int) stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(suffix))
                    .count();
        }
    }

    static void put(Map<String, String> out, String key, String value) {
        String prior = out.putIfAbsent(key, value);
        if (prior != null) {
            throw new IllegalStateException("Duplicate doc-value key: " + key);
        }
    }
}
