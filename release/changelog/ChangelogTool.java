import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Generates deterministic CHANGELOG sections from non-merge conventional commits while preserving
 * released sections and inline doc-value markers.
 */
public final class ChangelogTool {
    private static final Pattern CONVENTIONAL = Pattern.compile(
            "^([a-z]+)(?:\\(([^)]+)\\))?(!)?:\\s*(.+)$");
    private static final Pattern MERGE_SUBJECT = Pattern.compile(
            "^(?:merge\\b|chore\\(merge\\):)", Pattern.CASE_INSENSITIVE);
    private static final List<String> SECTION_ORDER = List.of(
            "Features", "Fixes", "Performance", "Documentation", "Refactoring",
            "Tests", "Build and CI", "Maintenance", "Other");
    private static final Map<String, String> TYPE_TO_SECTION = Map.ofEntries(
            Map.entry("feat", "Features"),
            Map.entry("fix", "Fixes"),
            Map.entry("perf", "Performance"),
            Map.entry("docs", "Documentation"),
            Map.entry("refactor", "Refactoring"),
            Map.entry("test", "Tests"),
            Map.entry("build", "Build and CI"),
            Map.entry("ci", "Build and CI"),
            Map.entry("chore", "Maintenance"),
            Map.entry("style", "Maintenance"));

    private ChangelogTool() { }

    public static void main(String[] arguments) throws Exception {
        Options options = Options.parse(arguments);
        String since = options.since != null ? options.since : detectLastReleaseRef(options.repo);
        List<String> subjects = readCommitSubjects(options.repo, since, options.until);
        String section = renderSection(options.version, since, options.until, subjects);
        if (options.writePath != null) {
            Path existingPath = options.changelog;
            String existing = Files.isRegularFile(existingPath)
                    ? Files.readString(existingPath, StandardCharsets.UTF_8) : "# Changelog\n";
            String merged = insertSection(existing, options.version, section, options.replace);
            if (options.writePath.getParent() != null) Files.createDirectories(options.writePath.getParent());
            Files.writeString(options.writePath, merged, StandardCharsets.UTF_8);
            System.out.println("Wrote changelog section " + options.version + " (" + subjects.size()
                    + " non-merge commits from " + since + ".." + options.until + ") to " + options.writePath);
        } else {
            System.out.print(section);
        }
    }

    static String detectLastReleaseRef(Path repo) throws IOException, InterruptedException {
        String tagOutput = runGit(repo, "tag", "--sort=-creatordate");
        for (String line : tagOutput.split("\\R")) {
            String tag = line.trim();
            if (tag.matches("v?\\d+\\.\\d+\\.\\d+.*")) return tag;
        }
        String changelogCommit = runGit(repo, "log", "-n", "1", "--format=%H", "--", "CHANGELOG.md").trim();
        if (!changelogCommit.isEmpty()) return changelogCommit;
        return runGit(repo, "rev-list", "--max-parents=0", "HEAD").trim().split("\\R")[0];
    }

    static List<String> readCommitSubjects(Path repo, String since, String until)
            throws IOException, InterruptedException {
        String range = since + ".." + until;
        String raw = runGit(repo, "log", "--no-merges", "--format=%s", range);
        List<String> subjects = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String line : raw.split("\\R")) {
            String subject = line.trim().replaceAll("\\s+", " ");
            if (subject.isEmpty() || MERGE_SUBJECT.matcher(subject).find()) continue;
            if (seen.add(subject)) subjects.add(subject);
        }
        return subjects;
    }

    static String renderSection(String version, String since, String until, List<String> subjects) {
        Map<String, List<String>> grouped = new LinkedHashMap<>();
        for (String header : SECTION_ORDER) grouped.put(header, new ArrayList<>());
        for (String subject : subjects) {
            Matcher matcher = CONVENTIONAL.matcher(subject);
            if (!matcher.matches()) {
                grouped.get("Other").add("- " + subject);
                continue;
            }
            String type = matcher.group(1).toLowerCase(Locale.ROOT);
            String scope = matcher.group(2);
            boolean breaking = matcher.group(3) != null;
            String summary = matcher.group(4).trim();
            String section = TYPE_TO_SECTION.getOrDefault(type, "Other");
            StringBuilder item = new StringBuilder("- ");
            if (breaking) item.append("**BREAKING:** ");
            if (scope != null && !scope.isBlank()) item.append("**").append(scope.trim()).append(":** ");
            item.append(summary);
            grouped.get(section).add(item.toString());
        }
        StringBuilder out = new StringBuilder();
        out.append("## ").append(version).append("\n\n");
        out.append("Generated from ").append(subjects.size())
                .append(" non-merge commits in `").append(since).append("..").append(until).append("`.\n");
        for (String header : SECTION_ORDER) {
            List<String> items = grouped.get(header);
            if (items.isEmpty()) continue;
            out.append("\n### ").append(header).append("\n\n");
            for (String item : items) out.append(item).append("\n");
        }
        return out.toString();
    }

    static String insertSection(String existing, String version, String section, boolean replace) {
        String normalized = existing.replace("\r\n", "\n");
        String heading = "## " + version;
        List<String> lines = List.of(normalized.split("\n", -1));
        int headingIndex = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).equals(heading)) {
                headingIndex = i;
                break;
            }
        }
        if (headingIndex >= 0) {
            if (!replace) throw new IllegalStateException("section already exists: " + heading);
            int nextSection = lines.size();
            for (int i = headingIndex + 1; i < lines.size(); i++) {
                if (lines.get(i).startsWith("## ")) {
                    nextSection = i;
                    break;
                }
            }
            String before = String.join("\n", lines.subList(0, headingIndex));
            String after = nextSection < lines.size()
                    ? "\n" + String.join("\n", lines.subList(nextSection, lines.size())) : "";
            return (before.isEmpty() ? "" : before.stripTrailing() + "\n\n")
                    + section.stripTrailing() + (after.isEmpty() ? "\n" : "\n" + after.stripLeading());
        }
        int insertAt = lines.size();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startsWith("## ")) {
                insertAt = i;
                break;
            }
        }
        String prefix = String.join("\n", lines.subList(0, insertAt)).stripTrailing();
        String suffix = insertAt < lines.size()
                ? String.join("\n", lines.subList(insertAt, lines.size())).stripLeading() : "";
        StringBuilder out = new StringBuilder();
        if (!prefix.isEmpty()) out.append(prefix).append("\n\n");
        out.append(section.stripTrailing()).append("\n");
        if (!suffix.isEmpty()) out.append("\n").append(suffix);
        if (!out.toString().endsWith("\n")) out.append("\n");
        return out.toString();
    }

    private static String runGit(Path repo, String... args) throws IOException, InterruptedException {
        List<String> cmd = new ArrayList<>();
        cmd.add("git");
        cmd.add("-C");
        cmd.add(repo.toString());
        cmd.addAll(List.of(args));
        Process process = new ProcessBuilder(cmd).redirectErrorStream(true).start();
        byte[] bytes = process.getInputStream().readAllBytes();
        int exit = process.waitFor();
        String out = new String(bytes, StandardCharsets.UTF_8);
        if (exit != 0) throw new IllegalStateException("git failed (" + exit + "): " + out.trim());
        return out;
    }

    private record Options(
            Path repo, String since, String until, String version, Path changelog, Path writePath, boolean replace) {
        static Options parse(String[] args) {
            Path repo = Path.of(".").toAbsolutePath().normalize();
            String since = null;
            String until = "HEAD";
            String version = "Unreleased";
            Path changelog = null;
            Path writePath = null;
            boolean replace = false;
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--repo" -> repo = Path.of(next(args, ++i, arg)).toAbsolutePath().normalize();
                    case "--since" -> since = next(args, ++i, arg);
                    case "--until" -> until = next(args, ++i, arg);
                    case "--version" -> version = next(args, ++i, arg);
                    case "--changelog" -> changelog = Path.of(next(args, ++i, arg));
                    case "--write" -> writePath = Path.of(next(args, ++i, arg));
                    case "--in-place" -> writePath = Path.of("");
                    case "--replace" -> replace = true;
                    default -> throw new IllegalArgumentException("unknown argument: " + arg);
                }
            }
            Path resolvedChangelog = changelog == null ? repo.resolve("CHANGELOG.md")
                    : (changelog.isAbsolute() ? changelog : repo.resolve(changelog));
            Path resolvedWrite = null;
            if (writePath != null) {
                resolvedWrite = writePath.toString().isEmpty() ? resolvedChangelog
                        : (writePath.isAbsolute() ? writePath : repo.resolve(writePath));
            }
            return new Options(repo, since, until, version, resolvedChangelog, resolvedWrite, replace);
        }

        private static String next(String[] args, int index, String flag) {
            if (index >= args.length) throw new IllegalArgumentException("missing value for " + flag);
            return args[index];
        }
    }
}
