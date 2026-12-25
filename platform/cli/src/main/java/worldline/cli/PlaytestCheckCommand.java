package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import worldline.atlas.AtlasRecord;
import worldline.atlas.AtlasStore;
import worldline.testkit.FrozenCase;
import worldline.testkit.FrozenCaseCheck;
import worldline.testkit.FrozenCaseCheck.Status;
import worldline.testkit.FrozenServerCheck;
import worldline.testkit.InstalledMods;
import worldline.testkit.ScenarioRunnerOptions;

/**
 * {@code worldline playtest cases} lists the frozen situations of Beta 1.7.3 that the Atlas holds, and
 * {@code worldline playtest check} runs them on the official game or on a candidate.
 */
final class PlaytestCheckCommand {
    static final List<String> USAGE = List.of(
            "   or: worldline playtest cases [<case|pattern>...] [--root=DIR]",
            "   or: worldline playtest check <case|pattern>... [--candidate=CMD] [--server=FILE]"
                    + " [--mod=FILE]... [--mod-config=DIR] [--loader=ID]"
                    + " [--root=DIR] [--work=DIR] [--out=DIR] [--timeout=SECONDS] [--keep-scratch]");
    private static final String PREFIX = "atlas.case.b1.7.3.vanilla.";
    private static final String SIGNATURE = "expected.signature=";

    private PlaytestCheckCommand() {
    }

    static boolean handles(String sub) {
        return "cases".equals(sub) || "check".equals(sub);
    }

    static int run(String[] arguments, PrintStream output, PrintStream error) throws Exception {
        ScenarioRunnerOptions options = new ScenarioRunnerOptions();
        List<String> patterns = new ArrayList<String>();
        List<Path> mods = new ArrayList<Path>();
        Path out = null, config = null;
        String loader = null;
        for (String argument : List.of(arguments).subList(2, arguments.length)) {
            if (argument.startsWith("--root=")) {
                options.repositoryRoot(Path.of(PlaytestCommand.optionValue(argument)));
            } else if (argument.startsWith("--work=")) {
                options.workDirectory(Path.of(PlaytestCommand.optionValue(argument)));
            } else if (argument.startsWith("--out=")) {
                out = Path.of(PlaytestCommand.optionValue(argument));
            } else if (argument.startsWith("--candidate=")) {
                options.externalCommand(PlaytestCommand.splitCommand(PlaytestCommand.optionValue(argument)));
            } else if (argument.startsWith("--server=")) {
                options.server(Path.of(PlaytestCommand.optionValue(argument)));
            } else if (argument.startsWith("--mod=")) {
                mods.add(Path.of(PlaytestCommand.optionValue(argument)));
            } else if (argument.startsWith("--mod-config=")) {
                config = Path.of(PlaytestCommand.optionValue(argument));
            } else if (argument.startsWith("--loader=")) {
                loader = PlaytestCommand.optionValue(argument);
            } else if (argument.startsWith("--timeout=")) {
                options.timeoutSeconds(Integer.parseInt(PlaytestCommand.optionValue(argument)));
            } else if ("--keep-scratch".equals(argument)) {
                options.keepScratch(true);
            } else if (argument.startsWith("--")) {
                error.println("unknown " + arguments[1] + " option: " + argument);
                return 2;
            } else {
                patterns.add(argument);
            }
        }
        boolean check = "check".equals(arguments[1]);
        if (check && patterns.isEmpty()) {
            error.println("name a case or a pattern; `worldline playtest cases` lists them");
            return 2;
        }
        if (mods.isEmpty() ? config != null || loader != null
                : options.hasExternalCandidate() || options.server() != null) {
            error.println(mods.isEmpty() ? "--mod-config and --loader need --mod"
                    : "--mod runs the official server; it does not go with --candidate or --server");
            return 2;
        }
        if (!mods.isEmpty()) options.mods(InstalledMods.of(mods, config, loader));
        List<FrozenCase> cases = select(options.repositoryRoot(), patterns);
        return check ? check(cases, options, out, output) : list(cases, new FrozenCaseCheck(options), output);
    }

    /** The cases of the Atlas each pattern names; a pattern that names none fails. */
    static List<FrozenCase> select(Path root, List<String> patterns) throws IOException {
        List<FrozenCase> all = new ArrayList<FrozenCase>();
        for (AtlasRecord record : AtlasStore.standard(root).kind("case")) {
            if (record.id().startsWith(PREFIX)) all.add(frozen(record));
        }
        all.addAll(FrozenServerCheck.cases(root));
        if (patterns.isEmpty()) return all;
        List<Pattern> wanted = new ArrayList<Pattern>();
        for (String pattern : patterns) {
            Pattern regex = Pattern.compile(List.of(pattern.split("\\*", -1)).stream().map(Pattern::quote)
                    .collect(Collectors.joining(".*")));
            if (all.stream().noneMatch(item -> regex.matcher(item.key()).matches())) {
                throw new IllegalArgumentException("no frozen case matches " + pattern
                        + "; `worldline playtest cases` lists them");
            }
            wanted.add(regex);
        }
        return all.stream().filter(item -> wanted.stream().anyMatch(
                regex -> regex.matcher(item.key()).matches())).toList();
    }

    private static FrozenCase frozen(AtlasRecord record) {
        String rest = record.id().substring(PREFIX.length());
        int dot = rest.indexOf('.');
        String hash = "", source = "";
        for (String item : record.evidence()) {
            if (item.startsWith(SIGNATURE)) {
                hash = item.substring(SIGNATURE.length());
            } else {
                source = item;
            }
        }
        return new FrozenCase(rest.substring(0, dot), rest.substring(dot + 1), hash, source, record.subject());
    }

    private static int list(List<FrozenCase> cases, FrozenCaseCheck checker, PrintStream output)
            throws IOException {
        for (FrozenCase item : cases) {
            String skipped = checker.skipped(item);
            output.println(item.key() + "\t" + item.description()
                    + (skipped == null ? "" : "\tnot alone: " + skipped));
        }
        output.println(cases.size() + " cases");
        return 0;
    }

    /** Exit 0 when every case that ran is the same, 3 when one differs, 1 when one failed or none ran. */
    private static int check(List<FrozenCase> cases, ScenarioRunnerOptions options, Path out, PrintStream output)
            throws Exception {
        FrozenCaseCheck checker = new FrozenCaseCheck(options);
        Map<Status, Integer> totals = new EnumMap<Status, Integer>(Status.class);
        for (FrozenCase item : cases) {
            long started = System.nanoTime();
            FrozenCaseCheck.Result result = checker.run(item);
            totals.merge(result.status(), 1, Integer::sum);
            output.println(result.status() + "\t" + item.key() + "\t"
                    + (System.nanoTime() - started) / 1_000_000_000L + " s\t" + result.detail());
            if (out != null && result.diff() != null) {
                write(out.resolve(item.key() + ".trace"), result.trace());
                write(out.resolve(item.key() + ".diff"), result.diff().render());
            }
        }
        boolean failed = totals.containsKey(Status.FAILED)
                || !totals.containsKey(Status.SAME) && !totals.containsKey(Status.DIFFERENT);
        int exit = totals.containsKey(Status.DIFFERENT) ? 3 : failed ? 1 : 0;
        output.println("WORLDLINE_PLAYTEST_CHECK=" + (exit == 0 ? "PASS" : "FAIL"));
        for (Status status : Status.values()) {
            output.println(status.name().toLowerCase(java.util.Locale.ROOT) + "=" + totals.getOrDefault(status, 0));
        }
        return exit;
    }

    private static void write(Path file, String text) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text, StandardCharsets.UTF_8);
    }
}
