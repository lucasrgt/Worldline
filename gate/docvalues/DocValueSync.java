import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Synchronizes and verifies inline doc-value HTML markers against computed repository sources. */
final class DocValueSync {
    private static final String OPEN_TAG = "<!-- worldline:value";
    private static final String CLOSE_TAG = "<!-- /worldline:value -->";
    private static final String CLOSE_PREFIX = "<!-- /worldline:value";
    private static final Pattern OPEN_EXACT =
            Pattern.compile("^<!-- worldline:value ([A-Za-z0-9._+-]+) -->");
    private static final Pattern FENCE = Pattern.compile("^\\s{0,3}(`{3,}|~{3,})(.*)$");
    private static final List<String> ROOT_DOCS = List.of(
            "README.md", "AGENTS.md", "CHANGELOG.md", "CONTRIBUTING.md");
    private static final List<String> DOC_DIRS = List.of(
            "docs", "docs/reference", "docs/reference/server-simulation", "docs/reference/client-simulation",
            "docs/reference/playtest/api-reference", "docs/concepts", "docs/guides", "gate/architecture");

    private DocValueSync() { }

    static Result execute(Path root) throws IOException {
        return run(root, false);
    }

    static Result write(Path root) throws IOException {
        return run(root, true);
    }

    static void print(Path root) throws IOException {
        DocValueCatalog.compute(root).forEach((k, v) -> System.out.println(k + "=" + v));
    }

    static Result run(Path root, boolean writeMode) throws IOException {
        return runWithCatalog(root, DocValueCatalog.compute(root), writeMode);
    }

    static Result runWithCatalog(Path root, Map<String, String> catalog, boolean writeMode)
            throws IOException {
        List<Path> files = collectDocFiles(root);
        List<String> problems = new ArrayList<>();
        Map<Path, String> pendingWrites = new java.util.LinkedHashMap<>();
        int totalMarkers = 0, updatedMarkers = 0, updatedFiles = 0;
        for (Path file : files) {
            String rel = root.relativize(file).toString().replace('\\', '/');
            String original = Files.readString(file, StandardCharsets.UTF_8);
            FileResult res = processFile(rel, original, catalog, writeMode, problems);
            totalMarkers += res.markers;
            updatedMarkers += res.changed;
            if (writeMode && !res.updated.equals(original)) {
                pendingWrites.put(file, res.updated);
                updatedFiles++;
            }
        }
        if (!problems.isEmpty()) {
            throw new IllegalStateException(String.join("\n", problems));
        }
        for (Map.Entry<Path, String> entry : pendingWrites.entrySet()) {
            Files.writeString(entry.getKey(), entry.getValue(), StandardCharsets.UTF_8);
        }
        if (writeMode) {
            System.out.println("  doc-values: wrote " + updatedMarkers + " updated marker(s) across "
                    + updatedFiles + " file(s) (" + totalMarkers + " total markers, "
                    + catalog.size() + " keys)");
        } else {
            System.out.println("  doc-values: " + totalMarkers + " markers verified ("
                    + catalog.size() + " keys across " + files.size() + " docs)");
        }
        return new Result(catalog.size(), totalMarkers, updatedMarkers, updatedFiles, files.size());
    }

    static List<Path> collectDocFiles(Path root) throws IOException {
        List<Path> out = new ArrayList<>();
        for (String name : ROOT_DOCS) {
            Path p = root.resolve(name);
            if (Files.isRegularFile(p)) {
                out.add(p);
            }
        }
        for (String dirName : DOC_DIRS) {
            Path dir = root.resolve(dirName);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".md"))
                        .sorted()
                        .forEach(out::add);
            }
        }
        out.sort((a, b) -> root.relativize(a).toString().replace('\\', '/')
                .compareTo(root.relativize(b).toString().replace('\\', '/')));
        return out;
    }

    private static FileResult processFile(String rel, String content, Map<String, String> catalog,
            boolean writeMode, List<String> problems) {
        boolean endsNl = content.endsWith("\n");
        String[] lines = content.split("\n", -1);
        int limit = endsNl ? lines.length - 1 : lines.length;
        StringBuilder rebuilt = new StringBuilder(content.length());
        char fenceChar = 0;
        int fenceLen = 0, markers = 0, changed = 0;
        for (int i = 0; i < limit; i++) {
            String line = lines[i];
            int lineNo = i + 1;
            Matcher fm = FENCE.matcher(line);
            if (fenceChar == 0 && fm.matches()) {
                String run = fm.group(1);
                char ch = run.charAt(0);
                if (ch != '`' || !fm.group(2).contains("`")) {
                    fenceChar = ch;
                    fenceLen = run.length();
                }
                appendLine(rebuilt, line, i < limit - 1 || endsNl);
                continue;
            }
            if (fenceChar != 0) {
                if (fm.matches()) {
                    String run = fm.group(1);
                    if (run.charAt(0) == fenceChar && run.length() >= fenceLen
                            && fm.group(2).isBlank()) {
                        fenceChar = 0;
                        fenceLen = 0;
                    }
                }
                appendLine(rebuilt, line, i < limit - 1 || endsNl);
                continue;
            }
            LineResult lr = processLine(rel, lineNo, line, catalog, writeMode, problems);
            markers += lr.markers;
            changed += lr.changed;
            appendLine(rebuilt, lr.line, i < limit - 1 || endsNl);
        }
        return new FileResult(rebuilt.toString(), markers, changed);
    }

    private static void appendLine(StringBuilder sb, String line, boolean newline) {
        sb.append(line);
        if (newline) {
            sb.append('\n');
        }
    }

    private static LineResult processLine(String rel, int lineNo, String line,
            Map<String, String> catalog, boolean writeMode, List<String> problems) {
        StringBuilder out = new StringBuilder(line.length());
        int pos = 0, len = line.length(), markers = 0, changed = 0;
        while (pos < len) {
            if (line.charAt(pos) == '`') {
                int tickEnd = pos;
                while (tickEnd < len && line.charAt(tickEnd) == '`') {
                    tickEnd++;
                }
                int close = findClosingTicks(line, tickEnd, tickEnd - pos);
                if (close >= 0) {
                    out.append(line, pos, close);
                    pos = close;
                    continue;
                }
                out.append(line, pos, tickEnd);
                pos = tickEnd;
                continue;
            }
            if (line.startsWith(OPEN_TAG, pos) && boundaryAfterTag(line, pos + OPEN_TAG.length())) {
                Matcher om = OPEN_EXACT.matcher(line.substring(pos));
                if (!om.find()) {
                    problems.add(rel + ":" + lineNo + ": malformed worldline:value open marker");
                    out.append(line, pos, len);
                    break;
                }
                String key = om.group(1);
                int valStart = pos + om.end();
                int closeIdx = line.indexOf(CLOSE_TAG, valStart);
                if (closeIdx < 0) {
                    problems.add(rel + ":" + lineNo
                            + ": unclosed worldline:value marker for key '" + key + "'");
                    out.append(line, pos, len);
                    break;
                }
                int nested = line.indexOf(OPEN_TAG, valStart);
                if (nested >= 0 && nested < closeIdx) {
                    problems.add(rel + ":" + lineNo
                            + ": nested worldline:value marker inside key '" + key + "'");
                    out.append(line, pos, len);
                    break;
                }
                String actual = line.substring(valStart, closeIdx);
                String expected = catalog.get(key);
                markers++;
                if (expected == null) {
                    problems.add(rel + ":" + lineNo + ": unknown doc-value key '" + key + "'");
                    out.append(line, pos, closeIdx + CLOSE_TAG.length());
                } else if (!expected.equals(actual)) {
                    if (writeMode) {
                        out.append(line, pos, valStart).append(expected).append(CLOSE_TAG);
                        changed++;
                    } else {
                        problems.add(rel + ":" + lineNo + ": key '" + key + "' expected '"
                                + expected + "' but found '" + actual + "'");
                        out.append(line, pos, closeIdx + CLOSE_TAG.length());
                    }
                } else {
                    out.append(line, pos, closeIdx + CLOSE_TAG.length());
                }
                pos = closeIdx + CLOSE_TAG.length();
                continue;
            }
            if (line.startsWith(CLOSE_PREFIX, pos)) {
                problems.add(rel + ":" + lineNo
                        + ": unexpected closing worldline:value marker");
                out.append(line, pos, len);
                break;
            }
            out.append(line.charAt(pos));
            pos++;
        }
        return new LineResult(out.toString(), markers, changed);
    }

    private static boolean boundaryAfterTag(String line, int index) {
        if (index >= line.length()) {
            return true;
        }
        char ch = line.charAt(index);
        return Character.isWhitespace(ch) || ch == '-' || ch == '>';
    }

    private static int findClosingTicks(String line, int from, int width) {
        int i = from, len = line.length();
        while (i < len) {
            if (line.charAt(i) == '`') {
                int j = i;
                while (j < len && line.charAt(j) == '`') {
                    j++;
                }
                if (j - i == width) {
                    return j;
                }
                i = j;
            } else {
                i++;
            }
        }
        return -1;
    }

    record Result(int keys, int markers, int updatedMarkers, int updatedFiles, int files) { }
    private record FileResult(String updated, int markers, int changed) { }
    private record LineResult(String line, int markers, int changed) { }
}
