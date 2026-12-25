package worldline.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.lazuria.playtest.TestRuntimeProvider;
import worldline.projectconfig.ProjectConfig;
import worldline.testkit.AgentReporter;
import worldline.testkit.DotReporter;
import worldline.testkit.JUnitReporter;
import worldline.testkit.JsonReporter;
import worldline.testkit.RunnerOptions;
import worldline.testkit.TestReporter;

/** Option parsing and reporter factory for {@link TestCommand}. */
final class TestOptions {
    static final String DEFAULT_PROVIDER = "worldline.b173.B173TestRuntimeProvider";
    final Path source; final String spec;
    Path mod, modConfig, root = Paths.get(""), world = Paths.get("worldline-test-world");
    Path artifacts = Paths.get("build/playtest/artifacts"), snapshots = Paths.get("snapshots");
    Path sources = Paths.get("src", "playtest");
    Path runtimeLock = Paths.get(".worldline/official-runtime.lock");
    Path json = Paths.get("build/playtest/report.json"), junit = Paths.get("build/playtest/junit.xml");
    Path html;
    String providerName = DEFAULT_PROVIDER, reporterNames = "default", tag;
    String game = "b1.7.3", loaderName = "auto";
    final List<Path> classpath = new ArrayList<>(), mods = new ArrayList<>();
    final List<String> only = new ArrayList<>(), without = new ArrayList<>();
    final List<String> matrixHosts = new ArrayList<>();
    Pattern name, file; TestRuntimeProvider provider; long seed = 173L, timeout;
    int retry, bail, line, verify, repeat = 1, runs = 100;
    boolean ci, allowOnly, update, minimize, shuffle, allowEmpty, overlay, debugJvm, providerExplicit;
    boolean official, autoRuntime, acquireRuntime, useProjectMods, unicode = true;

    private TestOptions(Path source, String spec) { this.source = source; this.spec = spec; }

    static TestOptions parse(String[] arguments) {
        int firstOption = 3; String spec = null;
        if (arguments.length > 3 && !arguments[3].startsWith("-")) { spec = arguments[3]; firstOption = 4; }
        TestOptions parsed = new TestOptions(Paths.get(arguments[2]), spec);
        String[] opts = Arrays.copyOfRange(arguments, firstOption, arguments.length);
        for (int i = 0; i < opts.length; i++) {
            String option = opts[i];
            if (option.startsWith("--mod=")) {
                parsed.mods.add(Paths.get(value(option))); parsed.mod = parsed.mods.get(0);
            } else if (option.startsWith("--mod-config=")) parsed.modConfig = Paths.get(value(option));
            else if (option.startsWith("--root=")) parsed.root = Paths.get(value(option));
            else if (option.equals("--official")) parsed.official = true;
            else if (option.startsWith("--classpath=")) parsed.classpath.addAll(classpath(value(option)));
            else if (option.startsWith("--world=")) parsed.world = Paths.get(value(option));
            else if (option.startsWith("--artifacts=")) parsed.artifacts = Paths.get(value(option));
            else if (option.startsWith("--snapshots=")) parsed.snapshots = Paths.get(value(option));
            else if (option.startsWith("--sources=")) parsed.sources = Paths.get(value(option));
            else if (option.startsWith("--runtime-lock=")) parsed.runtimeLock = Paths.get(value(option));
            else if (option.startsWith("--provider=")) {
                parsed.providerName = value(option); parsed.providerExplicit = true;
            } else if (option.startsWith("--reporter=")) parsed.reporterNames = value(option);
            else if (option.startsWith("--json=")) parsed.json = Paths.get(value(option));
            else if (option.startsWith("--junit=")) parsed.junit = Paths.get(value(option));
            else if (option.startsWith("--html=")) parsed.html = Paths.get(value(option));
            else if (option.startsWith("--game=")) parsed.game = value(option);
            else if (option.startsWith("--loader=")) parsed.loaderName = value(option);
            else if (option.startsWith("--only=")) splitCsv(value(option), parsed.only);
            else if (option.equals("--only") && i + 1 < opts.length) splitCsv(opts[++i], parsed.only);
            else if (option.startsWith("--without=")) splitCsv(value(option), parsed.without);
            else if (option.equals("--without") && i + 1 < opts.length) splitCsv(opts[++i], parsed.without);
            else if (option.startsWith("--matrix=")) splitCsv(value(option), parsed.matrixHosts);
            else if (option.startsWith("--name=")) parsed.name = Pattern.compile(value(option));
            else if (option.startsWith("--file=")) parsed.file = Pattern.compile(value(option));
            else if (option.startsWith("--tag=")) parsed.tag = value(option);
            else if (option.startsWith("--line=")) parsed.line = integer(option);
            else if (option.startsWith("--seed="))
                parsed.seed = ProjectConfig.parseSeed(value(option), "--seed");
            else if (option.startsWith("--retry=")) parsed.retry = integer(option);
            else if (option.startsWith("--bail=")) parsed.bail = integer(option);
            else if (option.startsWith("--timeout=")) parsed.timeout = Long.parseLong(value(option));
            else if (option.startsWith("--verify=")) parsed.verify = integer(option);
            else if (option.startsWith("--repeat=")) parsed.repeat = integer(option);
            else if (option.startsWith("--runs=")) parsed.runs = integer(option);
            else if (option.equals("--ci")) parsed.ci = true;
            else if (option.equals("--allow-only")) parsed.allowOnly = true;
            else if (option.equals("--update-snapshots") || option.equals("-u")) parsed.update = true;
            else if (option.equals("--minimize")) parsed.minimize = true;
            else if (option.equals("--shuffle")) parsed.shuffle = true;
            else if (option.equals("--pass-with-no-tests")) parsed.allowEmpty = true;
            else if (option.equals("--no-unicode")) parsed.unicode = false;
            else if (option.equals("--overlay")) parsed.overlay = true;
            else if (option.equals("--debug-jvm")) parsed.debugJvm = true;
            else if (option.equals("--auto-runtime")) { parsed.autoRuntime = true; parsed.providerExplicit = false; }
            else if (option.equals("--acquire-runtime")) parsed.acquireRuntime = true;
            else if (option.equals("--use-project-mods")) parsed.useProjectMods = true;
            else if (option.equals("--no-runtime")) {
                parsed.providerName = "none"; parsed.providerExplicit = true;
            } else throw new IllegalArgumentException("unknown test option: " + option);
        }
        return parsed;
    }

    RunnerOptions options() {
        RunnerOptions value = new RunnerOptions().provider(provider).world(world).artifacts(artifacts)
                .snapshots(snapshots).sources(sources).verify(verify).runs(runs)
                .runtimeLock(runtimeLock).seed(seed).retry(retry).bail(bail).line(line).ci(ci)
                .allowOnly(allowOnly).updateSnapshots(update).minimize(minimize).shuffle(shuffle).file(file)
                .passWithNoTests(allowEmpty).unicode(unicode).overlay(overlay).name(name).tag(tag);
        if (mod != null) value.mod(mod); if (timeout > 0) value.timeout(timeout); return value;
    }

    List<TestReporter> reporters(PrintStream output) {
        List<TestReporter> values = new ArrayList<>();
        for (String name : reporterNames.split(",")) {
            if (name.equals("default")) values.add(new PlaytestReporter(output, unicode, game, loaderName, false));
            else if (name.equals("verbose")) values.add(new PlaytestReporter(output, unicode, game, loaderName, true));
            else if (name.equals("dot")) values.add(new DotReporter(output, unicode));
            else if (name.equals("agent")) values.add(new AgentReporter(output));
            else if (name.equals("json")) values.add(new JsonReporter(json));
            else if (name.equals("junit")) values.add(new JUnitReporter(junit));
            else throw new IllegalArgumentException("unknown reporter: " + name);
        }
        if (values.isEmpty()) throw new IllegalArgumentException("at least one reporter is required");
        return values;
    }

    private static String value(String option) {
        int split = option.indexOf('='); String value = option.substring(split + 1);
        if (value.isEmpty()) throw new IllegalArgumentException("empty test option: " + option);
        return value;
    }
    private static int integer(String option) { return Integer.parseInt(value(option)); }
    private static List<Path> classpath(String value) {
        List<Path> paths = new ArrayList<>();
        for (String item : value.split(Pattern.quote(java.io.File.pathSeparator), -1)) {
            if (item.trim().isEmpty()) throw new IllegalArgumentException("blank test classpath entry");
            paths.add(Paths.get(item.trim()));
        }
        return paths;
    }
    private static void splitCsv(String value, List<String> out) {
        for (String item : value.split(",")) if (!item.trim().isEmpty()) out.add(item.trim());
    }
}
