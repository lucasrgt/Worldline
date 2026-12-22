import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Commit rules: a typed one-topic subject, bounded size, and trailers for policy and evidence
 * changes. {@code message FILE} checks a commit in progress, {@code staged} checks the staged size,
 * and {@code history} audits every first-parent commit after the recorded baseline.
 */
final class CommitPolicy {
    static final String POLICY = "gate/architecture/commit-policy.properties";
    private static final Pattern SUBJECT = Pattern.compile(
            "(feat|fix|refactor|docs|test|chore|ci|perf|build)(\\([a-z0-9.-]+\\))?!?: [a-z0-9`].*");
    private static final List<String> HYPE = List.of("100%", "complete", "full", "zero", "all",
            "perfect", "exact", "identical", "parity", "massive", "huge", "ultimate");
    /** The gate and its policies. Recorders, scripts, scenario sources and census tools are not rules. */
    private static final List<String> ARCHITECTURE = List.of("gate/", "oracles/harness/",
            ".githooks/", ".github/", "AGENTS.md");
    private static final List<String> EVIDENCE = List.of("evidence/");
    /** The lines the CI job {@code attribution} rejects after a push; keep it equal to its grep. */
    private static final Pattern ATTRIBUTION = Pattern.compile("(?im)^[ \\t]*co-authored-by:|generated with");

    private CommitPolicy() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        List<String> problems = switch (arguments.length == 0 ? "" : arguments[0]) {
            // A merge joins commits that each passed these rules, and the history audit skips merges
            // too, so a merge is checked only for its subject.
            case "message" -> pending(root, Files.readString(Path.of(arguments[1]), StandardCharsets.UTF_8));
            case "staged" -> merging(root) ? List.of() : size(git(root, "diff", "--cached", "--numstat", "-M"));
            case "history" -> history(root);
            default -> throw new IllegalArgumentException("usage: CommitPolicy message FILE|staged|history");
        };
        if (!problems.isEmpty()) {
            System.err.println("commit policy: " + String.join("; ", problems)); System.exit(1);
        }
    }

    /** A commit in progress: the rules the history audit applies, and a written reason on each trailer. */
    private static List<String> pending(Path root, String message) throws Exception {
        List<String> problems = new ArrayList<>(merging(root) ? check(root, message, "", "")
                : check(root, message, git(root, "diff", "--cached", "--numstat", "--no-renames"),
                        git(root, "diff", "--cached", "--numstat", "-M")));
        problems.addAll(reasons(message));
        return problems;
    }

    /** Older commits hold trailers with one word for a reason, so only a new commit must say why. */
    static List<String> reasons(String message) {
        List<String> problems = new ArrayList<>();
        for (String line : message.split("\n"))
            for (String trailer : List.of("Architecture-Change:", "Evidence-Change:"))
                if (line.startsWith(trailer) && line.substring(trailer.length()).strip().length() < 20)
                    problems.add(trailer + " needs a reason of at least 20 characters");
        return problems;
    }

    private static boolean merging(Path root) {
        try {
            return !git(root, "rev-parse", "-q", "--verify", "MERGE_HEAD").isBlank();
        } catch (Exception unreadable) {
            return false;
        }
    }

    static void execute(Path root) throws Exception {
        List<String> problems = history(root);
        if (!problems.isEmpty()) throw new IllegalStateException("commit policy: " + String.join("; ", problems));
        System.out.println("  commit policy: history clean since the baseline");
    }

    private static List<String> history(Path root) throws Exception {
        return checkHistory(root);
    }

    static List<String> checkHistory(Path root) throws Exception {
        Properties policy = StrictProperties.load(root.resolve(POLICY));
        List<String> problems = new ArrayList<>();
        String baseline = resolveBaseline(root, policy, problems);
        if (baseline == null) return problems;
        String range = baseline + "..HEAD";
        String[] added = commits(root, range, "--no-renames");
        String[] renamed = commits(root, range, "-M");
        long expected = git(root, "rev-list", "--no-merges", "--first-parent", range).lines().count();
        if (added.length != 3 * expected + 1 || renamed.length != added.length)
            throw new IllegalStateException("commit policy: git log did not list the " + expected + " commits");
        for (int at = 1; at < added.length; at += 3) {
            if (!added[at].equals(renamed[at])) throw new IllegalStateException("commit policy: git log order");
            for (String problem : check(root, added[at + 1], added[at + 2], renamed[at + 2]))
                problems.add(added[at].substring(0, 9) + " " + problem);
        }
        return problems;
    }

    /**
     * The hash, message and changed line counts of each commit in {@code range}, as three fields a
     * commit after one empty field. No message or path that git prints holds the NUL between them.
     */
    private static String[] commits(Path root, String range, String renames) throws Exception {
        return git(root, "log", "--no-merges", "--first-parent", "--format=%x00%H%x00%B%x00",
                "--numstat", renames, range).split("\0", -1);
    }

    static String resolveBaseline(Path root, Properties policy, List<String> problems) throws Exception {
        String schema = policy.getProperty("schema", "1").trim();
        if ("1".equals(schema)) {
            String baseline = policy.getProperty("baseline", "").trim();
            if (baseline.isEmpty() || !git(root, "cat-file", "-t", baseline).trim().equals("commit")) {
                problems.add("baseline " + baseline + " is not in this clone; fetch full history");
                return null;
            }
            return baseline;
        }
        if (!"2".equals(schema)) {
            problems.add("unsupported commit-policy schema: " + schema);
            return null;
        }
        String authorDate = policy.getProperty("baseline.author_date", "").trim();
        String subject = policy.getProperty("baseline.subject", "").trim();
        if (authorDate.isEmpty() || subject.isEmpty()) {
            problems.add("baseline.author_date and baseline.subject are required");
            return null;
        }
        List<String> matches = new ArrayList<>();
        for (String line : git(root, "log", "--first-parent", "--format=%H%x09%aI%x09%s", "HEAD").split("\n")) {
            if (line.isBlank()) continue;
            String[] parts = line.split("\t", 3);
            if (parts.length == 3 && parts[1].equals(authorDate) && parts[2].equals(subject))
                matches.add(parts[0]);
        }
        if (matches.isEmpty()) {
            problems.add("baseline (" + authorDate + " / " + subject
                    + ") is not in this clone; fetch full history");
            return null;
        }
        if (matches.size() > 1) {
            problems.add("ambiguous baseline (" + matches.size() + " commits matched " + authorDate + ")");
            return null;
        }
        String resolved = matches.get(0);
        if (!git(root, "cat-file", "-t", resolved).trim().equals("commit")) {
            problems.add("resolved baseline " + resolved + " is not a commit");
            return null;
        }
        return resolved;
    }

    /** {@code touched} lists every path without rename detection; {@code sized} detects renames. */
    static List<String> check(Path root, String message, String touched, String sized) {
        List<String> problems = new ArrayList<>();
        String subject = message.lines().findFirst().orElse("").trim();
        if (subject.length() > 72) problems.add("subject longer than 72 characters");
        if (!SUBJECT.matcher(subject).matches()) problems.add("subject is not 'type(scope): summary'");
        if (ATTRIBUTION.matcher(message).find())
            problems.add("message credits a co-author or a tool (Co-Authored-By: or 'generated with')");
        String summary = subject.substring(subject.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        if (summary.matches(".*[,;&+].*")) problems.add("subject names more than one topic");
        for (String word : HYPE)
            if (Pattern.compile("(^|[^a-z0-9])" + Pattern.quote(word) + "($|[^a-z0-9])").matcher(summary).find())
                problems.add("subject uses '" + word + "'");
        List<String> paths = new ArrayList<>();
        for (String line : touched.split("\n")) if (!line.isBlank()) paths.add(line.split("\t", 3)[2]);
        if (paths.stream().anyMatch(path -> ARCHITECTURE.stream().anyMatch(path::startsWith))
                && !message.contains("\nArchitecture-Change: "))
            problems.add("policy change needs an Architecture-Change: trailer");
        if (paths.stream().anyMatch(path -> EVIDENCE.stream().anyMatch(path::startsWith))
                && !message.contains("\nEvidence-Change: "))
            problems.add("evidence change needs an Evidence-Change: trailer");
        problems.addAll(size(sized));
        return problems;
    }

    /** At most 30 files with five or more added lines and 1200 added lines; moves and deletions are free. */
    static List<String> size(String numstat) {
        int files = 0, added = 0;
        for (String line : numstat.split("\n")) {
            String[] cells = line.split("\t");
            if (cells.length < 3 || cells[0].equals("-")) continue;
            int count = Integer.parseInt(cells[0]);
            added += count;
            if (count >= 5) files++;
        }
        List<String> problems = new ArrayList<>();
        if (files > 30) problems.add(files + " files with new lines (max 30)");
        if (added > 1200) problems.add(added + " new lines (max 1200)");
        return problems;
    }

    private static String git(Path root, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).redirectErrorStream(true);
        // A hook's GIT_DIR names this checkout; another root (a self-test repository) must find its own.
        if (!root.equals(Path.of("").toAbsolutePath().normalize()))
            builder.environment().keySet().removeIf(key -> key.startsWith("GIT_"));
        Process process = builder.start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        process.waitFor();
        return output;
    }
}
