import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;

/**
 * Qualifies only the evidence domains whose producer files changed since their PIN's
 * {@code qualified.commit}.
 *
 * <p>Each manifest entry declares {@code <entry>.producers} (path prefixes whose content decides the
 * evidence) and {@code <entry>.qualify} (the command that replays it). An entry may also declare
 * {@code <entry>.scoped}: a prefix such as {@code smokes/} whose next path segment names one scenario.
 * A change that touches only scoped paths replays only those scenarios, passed to the command as
 * {@code WORLDLINE_QUALIFY_ONLY}. A PIN commit that git cannot resolve counts as a change, so an
 * unknown baseline replays the whole domain. {@code WORLDLINE_QUALIFY_CHANGED_PLAN=1} prints the plan
 * and runs nothing.
 */
public final class ChangedDomains {
    private final Path root = Path.of("").toAbsolutePath().normalize();

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 1 || !arguments[0].equals("run"))
            throw new IllegalArgumentException("usage: ChangedDomains run");
        System.exit(new ChangedDomains().run(!"1".equals(System.getenv("WORLDLINE_QUALIFY_CHANGED_PLAN"))));
    }

    private int run(boolean execute) throws Exception {
        VerifyMode.require(false, "--qualify-changed");
        Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
        Map<String, String> plan = new LinkedHashMap<>();
        for (String entry : EvidencePin.list(manifest, "entries")) {
            Properties pin = EvidencePin.load(root.resolve(manifest.getProperty(entry + ".pin")));
            String selection = selection(manifest, entry, pin.getProperty("qualified.commit", ""));
            if (selection != null) plan.put(entry, selection);
            System.out.println("qualify-changed: " + entry + " "
                    + (selection == null ? "unchanged" : selection.isEmpty() ? "all" : selection));
        }
        if (!execute || plan.isEmpty()) return 0;
        int failures = 0;
        for (Map.Entry<String, String> item : plan.entrySet()) {
            List<String> command = List.of(manifest.getProperty(item.getKey() + ".qualify").trim().split("\\s+"));
            ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
            if (!item.getValue().isEmpty()) builder.environment().put("WORLDLINE_QUALIFY_ONLY", item.getValue());
            int exit = builder.start().waitFor();
            System.out.println("qualify-changed: " + item.getKey() + " exit " + exit);
            if (exit != 0) failures++;
        }
        return failures == 0 ? 0 : 1;
    }

    /** Null when no producer changed, empty for the whole domain, else a regex over scenario IDs. */
    String selection(Properties manifest, String entry, String commit) throws Exception {
        List<String> producers = EvidencePin.list(manifest, entry + ".producers");
        String scoped = manifest.getProperty(entry + ".scoped", "").trim();
        List<String> changed = changedSince(commit);
        if (changed == null) return "";
        TreeSet<String> scenarios = new TreeSet<>();
        boolean whole = false;
        for (String file : changed) {
            if (!scoped.isEmpty() && file.startsWith(scoped)) {
                String rest = file.substring(scoped.length());
                if (rest.contains("/")) scenarios.add(rest.substring(0, rest.indexOf('/')));
            } else if (producers.stream().anyMatch(file::startsWith)) whole = true;
        }
        if (whole) return "";
        scenarios.retainAll(rows(manifest, entry));
        return scenarios.isEmpty() ? null : "(" + String.join("|", scenarios) + ")";
    }

    /** Tracked files that differ from {@code commit} plus untracked files; null if it is unknown. */
    private List<String> changedSince(String commit) throws Exception {
        if (!commit.matches("[0-9a-f]{7,40}")) return null;
        List<String> diff = git("diff", "--name-only", commit);
        if (diff == null) return null;
        List<String> untracked = git("ls-files", "--others", "--exclude-standard");
        if (untracked == null) return null;
        List<String> all = new ArrayList<>(diff);
        all.addAll(untracked);
        return all;
    }

    /** The first TSV cell of every evidence line: the scenario IDs a scoped change may select. */
    private TreeSet<String> rows(Properties manifest, String entry) throws Exception {
        TreeSet<String> ids = new TreeSet<>();
        for (String file : EvidencePin.list(manifest, entry + ".evidence"))
            for (String line : Files.readAllLines(root.resolve(file), StandardCharsets.UTF_8))
                if (!line.startsWith("#")) ids.add(line.split("\t", 2)[0]);
        return ids;
    }

    private List<String> git(String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(root.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (!process.waitFor(60, TimeUnit.SECONDS) || process.exitValue() != 0) return null;
        return output.lines().filter(line -> !line.isBlank()).toList();
    }
}
