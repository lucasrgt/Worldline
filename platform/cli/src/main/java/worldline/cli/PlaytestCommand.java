package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import worldline.testapi.ScenarioCompiler;
import worldline.testapi.ScenarioFormat;
import worldline.testkit.DomainScenarioRunner;
import worldline.testkit.DomainTraceDiff;
import worldline.testkit.ScenarioRunnerOptions;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioRunReport;
import worldline.testmodel.TraceDiffReport;

/**
 * CLI entry point for Playtest scenario validation, compilation, execution, and diffing:
 * {@code worldline playtest ...}. The pre-2.0 name {@code worldline testkit ...} works for one more
 * release and warns.
 */
final class PlaytestCommand {
    private PlaytestCommand() {
    }

    /** The pre-2.0 command name, kept as an alias for one release. */
    static final String LEGACY = "testkit";

    static int run(String[] arguments, PrintStream output, PrintStream error) throws Exception {
        if (LEGACY.equals(arguments[0]))
            error.println("warning: `worldline testkit` is now `worldline playtest`; the old name goes away"
                    + " in the next release");
        if (arguments.length < 2 || "--help".equals(arguments[1])) {
            return usage(arguments.length >= 2 && "--help".equals(arguments[1]) ? output : error,
                    arguments.length >= 2 && "--help".equals(arguments[1]) ? 0 : 2);
        }
        String sub = arguments[1];
        if ("validate".equals(sub) && arguments.length == 3) {
            return validate(Paths.get(arguments[2]), output);
        }
        if ("compile".equals(sub) && arguments.length >= 3) {
            return compile(arguments, output, error);
        }
        if ("run".equals(sub) && arguments.length >= 3) {
            return execute(arguments, output, error);
        }
        if ("diff".equals(sub) && arguments.length == 5) {
            return diff(arguments[2], Paths.get(arguments[3]), Paths.get(arguments[4]), output);
        }
        if ("export".equals(sub)) {
            return ExportCommand.run(arguments, output, error);
        }
        if (PlaytestCheckCommand.handles(sub)) {
            return PlaytestCheckCommand.run(arguments, output, error);
        }
        return usage(error, 2);
    }

    private static int validate(Path file, PrintStream output) throws IOException {
        EvidenceScenario scenario = ScenarioFormat.read(file);
        CompiledScenario compiled = ScenarioCompiler.compile(scenario);
        output.println("WORLDLINE_PLAYTEST_VALIDATE=PASS");
        output.println("scenario=" + scenario.name());
        output.println("game=" + scenario.gameVersion());
        output.println("variant=" + scenario.variant().id());
        output.println("domain=" + scenario.domain().id());
        output.println("steps=" + scenario.steps().size());
        output.println("observations=" + scenario.observations().size());
        output.println("compiled.format=" + compiled.targetFormat());
        output.println("compiled.sha256=" + compiled.sha256());
        return 0;
    }

    private static int compile(String[] arguments, PrintStream output, PrintStream error)
            throws IOException {
        Path file = Paths.get(arguments[2]);
        Path outFile = null;
        for (int index = 3; index < arguments.length; index++) {
            String opt = arguments[index];
            if (opt.startsWith("--out=")) {
                outFile = Paths.get(optionValue(opt));
            } else {
                error.println("unknown compile option: " + opt);
                return 2;
            }
        }
        EvidenceScenario scenario = ScenarioFormat.read(file);
        CompiledScenario compiled = ScenarioCompiler.compile(scenario);
        if (outFile != null) {
            if (outFile.getParent() != null) {
                Files.createDirectories(outFile.getParent());
            }
            Files.writeString(outFile, compiled.content(), StandardCharsets.UTF_8);
            output.println("WORLDLINE_PLAYTEST_COMPILE=PASS");
            output.println("scenario=" + scenario.name());
            output.println("compiled.format=" + compiled.targetFormat());
            output.println("compiled.sha256=" + compiled.sha256());
            output.println("output=" + outFile.toAbsolutePath().normalize());
            return 0;
        }
        output.print(compiled.content());
        return 0;
    }

    private static int execute(String[] arguments, PrintStream output, PrintStream error)
            throws Exception {
        Path file = Paths.get(arguments[2]);
        ScenarioRunnerOptions options = new ScenarioRunnerOptions();
        List<String> candidateTokens = new ArrayList<String>();
        PlaytestModOptions mods = new PlaytestModOptions();
        Path traceOut = null;
        Path diffOut = null;
        for (int index = 3; index < arguments.length; index++) {
            String opt = arguments[index];
            if (opt.startsWith("--root=")) {
                options.repositoryRoot(Paths.get(optionValue(opt)));
            } else if (opt.startsWith("--work=")) {
                options.workDirectory(Paths.get(optionValue(opt)));
            } else if (opt.startsWith("--baseline=")) {
                options.baselineTrace(Paths.get(optionValue(opt)));
            } else if (opt.startsWith("--out=")) {
                traceOut = Paths.get(optionValue(opt));
            } else if (opt.startsWith("--diff-out=")) {
                diffOut = Paths.get(optionValue(opt));
            } else if (opt.startsWith("--candidate=")) {
                candidateTokens.addAll(splitCommand(optionValue(opt)));
            } else if (opt.startsWith("--candidate-arg=")) {
                candidateTokens.add(optionValue(opt));
            } else if (opt.startsWith("--timeout=")) {
                options.timeoutSeconds(Integer.parseInt(optionValue(opt)));
            } else if ("--keep-scratch".equals(opt)) {
                options.keepScratch(true);
            } else if (!mods.take(opt)) {
                error.println("unknown run option: " + opt);
                return 2;
            }
        }
        if (!candidateTokens.isEmpty()) {
            options.externalCommand(candidateTokens);
        }
        String wrong = mods.apply(options);
        if (wrong != null) {
            error.println(wrong);
            return 2;
        }
        ScenarioRunReport report = new DomainScenarioRunner().run(file, options);
        if (traceOut != null) {
            if (traceOut.getParent() != null) {
                Files.createDirectories(traceOut.getParent());
            }
            Files.writeString(traceOut, report.traceText(), StandardCharsets.UTF_8);
        }
        if (diffOut != null) {
            if (diffOut.getParent() != null) {
                Files.createDirectories(diffOut.getParent());
            }
            Files.writeString(diffOut, report.diff().render(), StandardCharsets.UTF_8);
        }
        output.print(report.render());
        if (report.passed()) {
            return 0;
        }
        return !report.diff().matched() ? 3 : 1;
    }

    private static int diff(String domainId, Path expectedPath, Path actualPath,
            PrintStream output) throws IOException {
        EvidenceDomain domain = EvidenceDomain.parse(domainId);
        String expected = Files.readString(expectedPath, StandardCharsets.UTF_8);
        String actual = Files.readString(actualPath, StandardCharsets.UTF_8);
        TraceDiffReport report = DomainTraceDiff.compare(domain, expectedPath.toString(),
                expected, actualPath.toString(), actual);
        output.println("WORLDLINE_PLAYTEST_DIFF=" + (report.matched() ? "MATCH" : "DIVERGED"));
        output.print(report.render());
        return report.matched() ? 0 : 3;
    }

    static List<String> splitCommand(String raw) {
        List<String> tokens = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        char quote = 0;
        for (int index = 0; index < raw.length(); index++) {
            char ch = raw.charAt(index);
            if (quote != 0) {
                if (ch == quote) {
                    quote = 0;
                } else {
                    current.append(ch);
                }
            } else if (ch == '\'' || ch == '"') {
                quote = ch;
            } else if (Character.isWhitespace(ch)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }
        if (quote != 0) {
            throw new IllegalArgumentException("unterminated quote in candidate command");
        }
        if (current.length() > 0) {
            tokens.add(current.toString());
        }
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException("empty candidate command");
        }
        return tokens;
    }

    static String optionValue(String opt) {
        int eq = opt.indexOf('=');
        String value = opt.substring(eq + 1);
        if (value.isEmpty()) {
            throw new IllegalArgumentException("empty option value: " + opt);
        }
        return value;
    }

    private static int usage(PrintStream stream, int code) {
        for (String line : Arrays.asList(
                "usage: worldline playtest validate <scenario.wlscenario>",
                "   or: worldline playtest compile <scenario.wlscenario> [--out=FILE]",
                "   or: worldline playtest run <scenario.wlscenario> [--root=DIR] [--work=DIR]"
                        + " [--baseline=FILE] [--candidate=CMD] [--out=FILE] [--diff-out=FILE]"
                        + " [--mod=FILE]... [--mod-config=DIR] [--loader=ID]",
                "   or: worldline playtest diff <domain> <expected.trace> <actual.trace>")) {
            stream.println(line);
        }
        stream.println(ExportCommand.USAGE);
        PlaytestCheckCommand.USAGE.forEach(stream::println);
        return code;
    }
}
