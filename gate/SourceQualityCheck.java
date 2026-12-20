import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Enforces repository text hygiene and prevents legacy physical-line debt from growing. */
final class SourceQualityCheck {
    /** Policy label to the directories it covers; the ratchet keys use the label. */
    private static final Map<String, List<String>> SCOPES = new LinkedHashMap<>();
    static {
        SCOPES.put("modules", List.of("platform", "modules", "playtest/api", "playtest/model", "playtest/runner",
                "playtest/await"));
        SCOPES.put("harness", HarnessLayout.HARNESS);
        SCOPES.put("loaders", List.of("loaders/tools"));
        SCOPES.put("runners", List.of(SmokeStatementBudget.RUNNERS));
        SCOPES.put("smokes", List.of(SmokeStatementBudget.SCENARIOS));
        SCOPES.put("adapters", HarnessLayout.ADAPTERS);
    }
    private final Path root;
    private final Properties policy = new Properties();

    SourceQualityCheck(Path root) { this.root = root; }

    void execute() throws IOException {
        try (Reader reader = Files.newBufferedReader(root.resolve("gate/quality/source-policy.properties"),
                StandardCharsets.UTF_8)) { policy.load(reader); }
        int width = integer("line.width");
        for (Map.Entry<String, List<String>> scope : SCOPES.entrySet())
            inspect(scope.getKey(), scope.getValue(), width);
        inspectFlakinessDebt();
        try {
            new SmokeStatementBudget(root).execute();
            TestSurfaceCheck.execute(root);
            DuplicatePatternCheck.execute(root);
            JdkPinCheck.execute(root);
            WorkflowCheck.execute(root);
        }
        catch (IOException error) { throw error; }
        catch (Exception error) { throw new IllegalStateException(error); }
        inspectRepositoryText();
        requireText(".editorconfig", "end_of_line = lf");
        requireText(".editorconfig", "trim_trailing_whitespace = true");
        requireText(".gitattributes", "* text=auto eol=lf");
        System.out.println("  source quality: whitespace clean; physical-line debt did not grow");
    }

    private void inspectFlakinessDebt() throws IOException {
        Pattern fixedWait = Pattern.compile(
                "sustainTicks\\([^\\)]*\\)[\\s\\S]{0,160}?require\\(");
        int fixedWaitFiles = countFiles(root.resolve(SmokeStatementBudget.SCENARIOS),
                source -> fixedWait.matcher(source).find());
        int eofRetryFiles = countFiles(root.resolve(SmokeStatementBudget.RUNNERS), source ->
                source.contains("Thread.sleep(5000") && source.matches("(?s).*eof\\(.*"));
        int eofHelperFiles = countFiles(root.resolve(SmokeStatementBudget.RUNNERS), source ->
                source.contains("private static boolean eof"));
        checkBaseline("smokes.fixed.tick.assertion.files", fixedWaitFiles);
        checkBaseline("runners.eof.retry.files", eofRetryFiles);
        checkBaseline("runners.eof.helper.files", eofHelperFiles);
        System.out.println("  flakiness debt: fixed-wait=" + fixedWaitFiles
                + "; EOF-retry=" + eofRetryFiles + "; EOF-helper=" + eofHelperFiles);
    }

    private int countFiles(Path directory, java.util.function.Predicate<String> predicate)
            throws IOException {
        int count = 0;
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".java")).toList())
                if (predicate.test(Files.readString(path, StandardCharsets.UTF_8))) count++;
        }
        return count;
    }

    private void inspectRepositoryText() throws IOException {
        try (Stream<Path> paths = SmokeTrackedFiles.read(root).stream()) {
            for (Path path : paths.filter(Files::isRegularFile).filter(this::maintainedText).toList()) {
                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                for (int index = 0; index < lines.size(); index++) {
                    String line = lines.get(index);
                    require(!line.endsWith(" ") && !line.endsWith("\t"),
                            root.relativize(path) + ":" + (index + 1) + " has trailing whitespace");
                }
                byte[] bytes = Files.readAllBytes(path);
                require(bytes.length == 0 || bytes[bytes.length - 1] == '\n',
                        root.relativize(path) + " lacks a final newline");
            }
        }
    }

    private boolean maintainedText(Path path) {
        Path relative = root.relativize(path);
        if (relative.getNameCount() == 0) return false;
        String first = relative.getName(0).toString();
        if (first.equals(".git") || first.equals(".worldline") || first.equals("local")) return false;
        String name = path.getFileName().toString();
        // Upstream metadata is frozen byte-for-byte by its SHA-256; it is not maintained text.
        if (relative.toString().replace('\\', '/').contains("/artifacts/") && name.endsWith(".json")) return false;
        return name.equals(".gitattributes") || name.equals(".editorconfig") || name.equals("AGENTS.md")
                || name.endsWith(".java") || name.endsWith(".md") || name.endsWith(".properties")
                || name.endsWith(".yml") || name.endsWith(".yaml") || name.endsWith(".json")
                || name.endsWith(".toml") || name.endsWith(".sh");
    }

    private void inspect(String scope, List<String> directories, int width) throws IOException {
        int[] counts = new int[3]; // long files, long lines, maximum line
        for (String name : directories) {
            // The modules scope spans modules/ (before the playtest step) and playtest/ (after it).
            if (!Files.isDirectory(root.resolve(name)) && scope.equals("modules")) continue;
            inspect(root.resolve(name), name, width, counts, scope.equals("harness"));
        }
        int longFiles = counts[0], longLines = counts[1], maximum = counts[2];
        checkBaseline(scope + ".long.files", longFiles);
        checkBaseline(scope + ".long.lines", longLines);
        checkBaseline(scope + ".max.line", maximum);
    }

    private void inspect(Path directory, String name, int width, int[] counts, boolean harness)
            throws IOException {
        require(Files.isDirectory(directory), "missing quality scope: " + name);
        try (Stream<Path> paths = Files.walk(directory)) {
            for (Path path : paths.filter(file -> file.toString().endsWith(".java")).toList()) {
                if (harness && !HarnessLayout.harness(root.relativize(path).toString().replace('\\', '/')))
                    continue;
                List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
                boolean longFile = false;
                for (int index = 0; index < lines.size(); index++) {
                    String line = lines.get(index);
                    require(!line.endsWith(" ") && !line.endsWith("\t"),
                            root.relativize(path) + ":" + (index + 1) + " has trailing whitespace");
                    require(!line.startsWith("\t"),
                            root.relativize(path) + ":" + (index + 1) + " uses tab indentation");
                    counts[2] = Math.max(counts[2], line.length());
                    if (line.length() > width) { counts[1]++; longFile = true; }
                }
                if (longFile) counts[0]++;
                byte[] bytes = Files.readAllBytes(path);
                require(bytes.length == 0 || bytes[bytes.length - 1] == '\n',
                        root.relativize(path) + " lacks a final newline");
            }
        }
    }

    private void checkBaseline(String key, int actual) {
        int baseline = integer(key);
        require(actual == baseline, key + " changed: " + actual + " != " + baseline
                + "; improve the source and update the ratchet in the same change");
    }

    private int integer(String key) {
        String value = policy.getProperty(key);
        require(value != null, "missing source policy key: " + key);
        try { return Integer.parseInt(value.trim()); }
        catch (NumberFormatException error) { throw new IllegalStateException("invalid " + key); }
    }

    private void requireText(String relative, String expected) throws IOException {
        String value = Files.readString(root.resolve(relative), StandardCharsets.UTF_8);
        require(value.contains(expected), relative + " must contain " + expected);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
