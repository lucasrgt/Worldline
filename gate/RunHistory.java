import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The gate runs recorded in {@code .worldline/reports/runs.jsonl}: {@code java gate/RunHistory.java [N]}
 * lists the last N (10 without N), then the stage times of the newest run, slowest first, each with its
 * change from the run before it that had the same profile. This file uses the JDK only.
 */
public final class RunHistory {
    static final String LEDGER = ".worldline/reports/runs.jsonl";
    private static final Pattern STAGE = Pattern.compile(
            "\\{\"name\": \"([^\"]*)\", \"status\": \"([^\"]*)\", \"elapsed_ms\": (\\d+)\\}");

    /** One ledger line, as far as the report needs it. */
    record Run(String started, String commit, boolean dirty, String profile, String status, long millis,
            Map<String, Long> stages) { }

    private RunHistory() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length > 1 || arguments.length == 1 && !arguments[0].matches("\\d+"))
            throw new IllegalArgumentException("usage: java gate/RunHistory.java [N]");
        Path ledger = Path.of("").toAbsolutePath().normalize().resolve(LEDGER);
        if (!Files.isRegularFile(ledger))
            throw new IllegalStateException(LEDGER + " does not exist: the gate writes it");
        int count = arguments.length == 1 ? Integer.parseInt(arguments[0]) : 10;
        report(Files.readAllLines(ledger, StandardCharsets.UTF_8), count).forEach(System.out::println);
    }

    static List<String> report(List<String> lines, int count) {
        List<Run> runs = new ArrayList<>();
        for (String line : lines) {
            Run run = parse(line);
            if (run != null) runs.add(run);
        }
        int from = Math.max(0, runs.size() - count);
        List<String> out = new ArrayList<>(List.of("runs in " + LEDGER + " (last " + (runs.size() - from) + " of "
                + runs.size() + "; * marks a dirty tree)"));
        for (Run run : runs.subList(from, runs.size()))
            out.add(String.format(Locale.ROOT, "  %s  %.9s%s  %-7s  %-6s  %8.1f s", run.started(), run.commit(),
                    run.dirty() ? "*" : " ", run.profile(), run.status(), run.millis() / 1000.0));
        if (runs.isEmpty()) return out;
        Run last = runs.get(runs.size() - 1), before = null;
        for (int index = runs.size() - 2; index >= 0 && before == null; index--)
            if (runs.get(index).profile().equals(last.profile())) before = runs.get(index);
        out.add(before == null ? "stage times of the last run (no earlier run with the same profile):"
                : "stage times of the last run against the run of " + before.started() + ":");
        Run earlier = before;
        last.stages().entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue(Comparator.reverseOrder()))
                .forEach(stage -> out.add(String.format(Locale.ROOT, "  %8.1f s%s  %s", stage.getValue() / 1000.0,
                        change(earlier, stage.getKey(), stage.getValue()), stage.getKey())));
        return out;
    }

    private static String change(Run before, String stage, long millis) {
        if (before == null) return "";
        Long then = before.stages().get(stage);
        return then == null ? "        new" : String.format(Locale.ROOT, "  %+7.1f s", (millis - then) / 1000.0);
    }

    /** One line of the ledger, or null for a line this version does not understand. */
    static Run parse(String line) {
        String started = field(line, "started"), commit = field(line, "commit"), profile = field(line, "profile");
        String status = field(line, "status"), elapsed = field(line, "elapsed_ms");
        if (started == null || commit == null || profile == null || status == null || elapsed == null) return null;
        Map<String, Long> stages = new LinkedHashMap<>();
        Matcher stage = STAGE.matcher(line);
        while (stage.find()) stages.put(stage.group(1), Long.parseLong(stage.group(3)));
        return new Run(started, commit, "true".equals(field(line, "dirty")), profile, status,
                Long.parseLong(elapsed), stages);
    }

    /** The value of a top-level member the gate wrote: a string without its quotes, or a number or boolean. */
    private static String field(String line, String key) {
        Matcher member = Pattern.compile("\"" + key + "\": (?:\"([^\"]*)\"|([a-z0-9]+))").matcher(line);
        return member.find() ? member.group(1) != null ? member.group(1) : member.group(2) : null;
    }
}
