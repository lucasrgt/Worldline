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
 * {@code <entry>.scoped}: a list of prefixes such as {@code evidence/b1.7.3/vanilla/protocol/smokes/} and
 * {@code oracles/protocol/scenarios/} whose next path segment names one scenario.
 * A change that touches only scoped paths replays only those scenarios, passed to the command as
 * {@code WORLDLINE_QUALIFY_ONLY}. Entries are walked for every game of {@code games}: the default
 * game's {@code entries} and each other game's {@code <game>.entries}, keyed {@code <game>/<entry>}.
 * A PIN commit that git cannot resolve counts as a change, so an
 * unknown baseline replays the whole domain. {@code WORLDLINE_QUALIFY_CHANGED_PLAN=1} prints the plan
 * and runs nothing.
 */
public final class ChangedDomains {
    private final Path root;

    ChangedDomains(Path root) {
        this.root = root;
    }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 1 || !arguments[0].equals("run"))
            throw new IllegalArgumentException("usage: ChangedDomains run");
        ChangedDomains domains = new ChangedDomains(Path.of("").toAbsolutePath().normalize());
        System.exit(domains.run(!"1".equals(System.getenv("WORLDLINE_QUALIFY_CHANGED_PLAN"))));
    }

    private int run(boolean execute) throws Exception {
        VerifyMode.require(false, "--qualify-changed");
        Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
        Map<String, String> plan = new LinkedHashMap<>();
        String gameJdk = TwinJava.resolve().version();
        for (String entry : entries(manifest)) {
            Properties pin = EvidencePin.load(root.resolve(manifest.getProperty(entry + ".pin")));
            String selection = CaseSelection.ledgered(entry) ? ledger(entry, gameJdk)
                    : selection(manifest, entry, pin.getProperty("qualified.commit", ""));
            if (selection != null) plan.put(entry, selection);
            System.out.println("qualify-changed: " + entry + " "
                    + (selection == null ? "unchanged" : selection.isEmpty() ? "all" : selection));
        }
        if (!execute || plan.isEmpty()) return 0;
        int failures = 0;
        for (Map.Entry<String, String> item : plan.entrySet()) {
            List<String> command = List.of(manifest.getProperty(item.getKey() + ".qualify").trim().split("\\s+"));
            ProcessBuilder builder = new ProcessBuilder(command).directory(root.toFile()).inheritIO();
            if (!item.getValue().isEmpty()) builder.environment().put(CaseSelection.ledgered(item.getKey())
                    ? "WORLDLINE_CASE_ONLY" : "WORLDLINE_QUALIFY_ONLY", item.getValue());
            int exit = builder.start().waitFor();
            System.out.println("qualify-changed: " + item.getKey() + " exit " + exit);
            if (exit != 0) failures++;
        }
        return failures == 0 ? 0 : 1;
    }

    /**
     * A ledger-backed entry (client and server lockstep): null when its ledger holds every case as a PASS
     * under its current key, else a regex over the cases that need a run. A case list that cannot be built
     * replays the whole entry.
     */
    String ledger(String entry, String gameJdk) {
        try {
            List<String> pending = CaseSelection.pending(root, entry, gameJdk);
            return pending.isEmpty() ? null : CaseSelection.regex(pending);
        } catch (Exception error) {
            System.out.println("qualify-changed: " + entry + " case list failed (" + error.getMessage() + ")");
            return "";
        }
    }

    /**
     * Every manifest entry key in manifest order: the default game's {@code entries}, then
     * {@code <game>/<entry>} for each {@code <game>.entries} of the other games.
     */
    static List<String> entries(Properties manifest) {
        String defaultGame = manifest.getProperty("game", "").trim();
        List<String> games = EvidencePin.list(manifest, "games");
        if (games.isEmpty()) games = List.of(defaultGame);
        List<String> keys = new ArrayList<>();
        for (String game : games)
            for (String entry : EvidencePin.list(manifest, game.equals(defaultGame) ? "entries" : game + ".entries"))
                keys.add(game.equals(defaultGame) ? entry : game + "/" + entry);
        return keys;
    }

    /** Null when no producer changed, empty for the whole domain, else a regex over scenario IDs. */
    String selection(Properties manifest, String entry, String commit) throws Exception {
        return selection(manifest, entry, changedSince(commit));
    }

    /** {@link #selection(Properties, String, String)} over a known change list; null means unknown. */
    String selection(Properties manifest, String entry, List<String> changed) throws Exception {
        List<String> producers = EvidencePin.list(manifest, entry + ".producers");
        List<String> scoped = EvidencePin.list(manifest, entry + ".scoped");
        if (changed == null) return "";
        TreeSet<String> scenarios = new TreeSet<>();
        boolean whole = false;
        for (String file : changed) {
            String prefix = scoped.stream().filter(file::startsWith).findFirst().orElse(null);
            if (prefix != null) {
                String rest = file.substring(prefix.length());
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
