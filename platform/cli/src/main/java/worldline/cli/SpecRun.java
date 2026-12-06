package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ConfigMigration;
import worldline.projectconfig.LoaderHosts;
import worldline.projectconfig.ProjectConfig;
import worldline.testkit.TestResult;
import worldline.testkit.TestRunResult;
import worldline.testkit.TestStatus;

/** Public entry point for running Playtest specs and standalone {@code playtest} CLI commands. */
public final class SpecRun {
    private static final String VERSION = "0.3.1";

    private SpecRun() {}

    public static void main(String[] arguments) {
        int status = run(arguments, System.out, System.err);
        if (status != 0) System.exit(status);
    }

    public static int run(String[] arguments, PrintStream output, PrintStream error) {
        try {
            if (arguments == null || arguments.length == 0) return runProject(new String[] {"test"}, output, error);
            String first = arguments[0];
            if ("--version".equals(first) || "-v".equals(first)) { output.println("playtest " + VERSION); return 0; }
            if ("--help".equals(first) || "-h".equals(first)) return help(output);
            if ("init".equals(first)) return init(Arrays.copyOfRange(arguments, 1, arguments.length), output);
            if ("migrate".equals(first))
                return WorldlineProjectMigrate.run(Arrays.copyOfRange(arguments, 1, arguments.length), output);
            if ("lock".equals(first))
                return ModpackDoctor.runLock(Arrays.copyOfRange(arguments, 1, arguments.length), output);
            if ("doctor".equals(first)) return ModpackDoctor.runDoctor(arguments, output, error);
            if ("heal".equals(first))
                return ModpackDoctor.runHeal(Arrays.copyOfRange(arguments, 1, arguments.length), output, error);
            if ("minimize".equals(first)) {
                List<String> expanded = new ArrayList<>(List.of("test", "--minimize"));
                expanded.addAll(Arrays.asList(arguments).subList(1, arguments.length));
                return runProject(expanded.toArray(new String[0]), output, error);
            }
            if ("test".equals(first)) {
                if (arguments.length >= 2 && ("--help".equals(arguments[1]) || "-h".equals(arguments[1])))
                    return help(output);
                if (arguments.length >= 3 && rawSubcommand(arguments[1]))
                    return TestCommand.run(arguments, output, error);
                return runProject(arguments, output, error);
            }
            List<String> args = new ArrayList<>(List.of("test"));
            args.addAll(Arrays.asList(arguments));
            return runProject(args.toArray(new String[0]), output, error);
        } catch (IllegalArgumentException | IllegalStateException failure) {
            error.println("playtest failed: " + failure.getMessage());
            return 101;
        } catch (IOException | ReflectiveOperationException failure) {
            error.println("playtest failed: " + failure.getMessage());
            return 101;
        } catch (Exception failure) {
            error.println("playtest failed: " + failure.getMessage());
            return 101;
        }
    }

    /** Executes a project test run from {@code playtest.toml}, supporting modpacks and {@code [matrix] loader}. */
    static int runProject(String[] arguments, PrintStream output, PrintStream error) throws Exception {
        Path project = Paths.get("").toAbsolutePath().normalize();
        ConfigLocations locs = ConfigLocations.current();
        ProjectConfig config = ConfigLoader.load(project, locs);
        for (String warning : config.warnings()) error.println("warning: " + warning);
        int first = 1; String spec = config.string("spec_class");
        if (arguments.length > 1 && !arguments[1].startsWith("-")) { spec = arguments[1]; first = 2; }
        List<String> flags = new ArrayList<>(Arrays.asList(arguments).subList(first, arguments.length));
        List<String> only = optionList(flags, "--only"), without = optionList(flags, "--without");
        boolean noRuntime = flags.contains("--no-runtime") || !config.flag("runtime.enabled");
        List<Path> mods = new ArrayList<>();
        String host;
        if (ModpackSupport.hasPackConfig(config)) {
            ModpackSupport.ResolvedPack allPack = ModpackSupport.resolve(config, locs, List.of(), List.of(), false);
            List<String> problems = ModpackSupport.ensureOrCheckLock(config, allPack.mods(), true, output);
            if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
            ModpackSupport.ResolvedPack pack = (only.isEmpty() && without.isEmpty()) ? allPack
                    : ModpackSupport.resolve(config, locs, only, without, false);
            for (ModpackSupport.ResolvedMod m : pack.mods()) mods.add(m.archive());
            host = pack.loader();
        } else {
            for (String m : config.strings("mods")) mods.add(project.resolve(m));
            host = LoaderHosts.resolve(config.string("loader"), config.strings("matrix.loader"), mods);
        }
        if (!noRuntime) acquireRuntimes(config, locs, output);
        List<String> matrix = config.strings("matrix.loader").isEmpty() ? List.of(host)
                : LoaderHosts.resolveMatrix(config.string("loader"), config.strings("matrix.loader"), mods);
        if (matrix.size() == 1) return runOneHost(config, spec, mods, matrix.get(0), flags, false, output, error);
        int maxCode = 0;
        List<String> matrixSummary = new ArrayList<>();
        for (String targetHost : matrix) {
            int code = runOneHost(config, spec, mods, targetHost, flags, true, output, error);
            matrixSummary.add(targetHost + "=" + (code == 0 ? "PASS" : "FAIL(" + code + ")"));
            maxCode = Math.max(maxCode, code);
        }
        output.println(" Matrix  " + String.join(" | ", matrixSummary));
        return maxCode;
    }

    private static int runOneHost(ProjectConfig config, String spec, List<Path> mods, String host,
            List<String> flags, boolean matrixRun, PrintStream output, PrintStream error)
            throws IOException, ReflectiveOperationException {
        List<String> hostFlags = new ArrayList<>();
        hostFlags.add("--game=" + config.string("game"));
        hostFlags.add("--loader=" + host);
        if (config.origin("runtime.provider").equals("default") && hasNoFlag(flags, "--provider")
                && hasNoFlag(flags, "--no-runtime"))
            hostFlags.add("--auto-runtime");
        if (config.origin("runtime.provider").equals("default") && !host.equals("vanilla") || matrixRun)
            hostFlags.add("--provider=" + LoaderHosts.providerId(host));
        if (mods.size() > 1 && hasNoFlag(flags, "--mod")) {
            hostFlags.add("--mod=" + mods.get(0));
            List<String> cp = new ArrayList<>(config.strings("classpath"));
            for (int i = 1; i < mods.size(); i++) cp.add(mods.get(i).toString());
            if (!cp.isEmpty() && hasNoFlag(flags, "--classpath"))
                hostFlags.add("--classpath=" + String.join(java.io.File.pathSeparator, cp));
        }
        if (matrixRun) {
            hostFlags.add("--artifacts=" + config.path("report.artifacts").resolve(host));
            hostFlags.add("--html=" + config.path("report.html").resolveSibling("report-" + host + ".html"));
        }
        hostFlags.addAll(flags);
        return TestCommand.run(TestProjectConfig.arguments(config, spec, hostFlags), output, error);
    }

    static void acquireRuntimes(ProjectConfig config, ConfigLocations locs, PrintStream output)
            throws Exception {
        Path client = RuntimeAcquisition.ensureClientJar(config, locs, output);
        System.setProperty("WORLDLINE_CLIENT_JAR", client.toString());
        Path java8 = RuntimeAcquisition.ensureTemurin8(config, locs, output);
        if (java8 != null) System.setProperty("WORLDLINE_GAME_JDK", java8.toString());
    }

    /** Exit code per {@code cli.md}: 0 pass, 1..100 required failure count, 101 fatal or pre-test stop. */
    static int exitCode(TestRunResult result, boolean allowEmpty) {
        if (result == null || result.fatalError() != null) return 101;
        if (result.tests().isEmpty() && !allowEmpty) return 101;
        int failed = 0;
        Map<String, List<TestResult>> kGroups = new LinkedHashMap<>();
        for (TestResult test : result.tests()) {
            String kTag = findTagPrefix(test.tags(), "k-of-n:");
            if (kTag != null) {
                kGroups.computeIfAbsent(test.spec() + ":" + kTag, k -> new ArrayList<>()).add(test);
                continue;
            }
            if (test.tags().contains("optional")) continue;
            if (test.status() == TestStatus.FAILED || test.status() == TestStatus.INTERRUPTED
                    || test.status() == TestStatus.FLAKY) failed++;
        }
        for (Map.Entry<String, List<TestResult>> entry : kGroups.entrySet()) {
            int required = Integer.parseInt(entry.getKey().substring(entry.getKey().lastIndexOf(':') + 1));
            int passed = 0;
            for (TestResult t : entry.getValue()) if (t.status() == TestStatus.PASSED) passed++;
            if (passed < required) failed++;
        }
        return failed == 0 ? 0 : Math.min(100, failed);
    }

    private static int init(String[] arguments, PrintStream output) throws Exception {
        for (String arg : arguments) if (arg.startsWith("--target="))
            return WorldlineProjectInit.run(arguments, output);
        Path project = Paths.get("").toAbsolutePath().normalize();
        String loader = "auto"; boolean hostOnly = false;
        for (String arg : arguments) {
            if (arg.startsWith("--loader=")) loader = arg.substring(9);
            else if (arg.equals("--host-only")) hostOnly = true;
            else throw new IllegalArgumentException("unknown init option: " + arg);
        }
        Path written = ConfigMigration.init(project, loader, hostOnly);
        Files.createDirectories(project.resolve("src/playtest/java"));
        output.println("wrote " + written.getFileName() + " (loader=" + loader + ")");
        return 0;
    }

    private static int help(PrintStream output) {
        output.println("Playtest " + VERSION);
        output.println("usage: playtest <test|minimize|init|doctor|lock|heal|migrate> [options]");
        output.println("options: --name=REGEX --file=REGEX --tag=TAG --only=MODS --without=MODS --seed=VALUE");
        output.println("         --reporter=LIST --json=FILE --junit=FILE --artifacts=DIR --update-snapshots -u");
        output.println("         --timeout=MS --retry=N --bail=N --ci --allow-only --shuffle --pass-with-no-tests");
        output.println("         --no-unicode --no-runtime --debug-jvm --version");
        return 0;
    }

    private static boolean rawSubcommand(String value) {
        return "run".equals(value) || "list".equals(value) || "inspect".equals(value)
                || "watch".equals(value) || "minimize".equals(value);
    }

    private static List<String> optionList(List<String> flags, String prefix) {
        List<String> result = new ArrayList<>();
        for (int i = 0; i < flags.size(); i++) {
            String f = flags.get(i);
            String val = f.startsWith(prefix + "=") ? f.substring(prefix.length() + 1)
                    : (f.equals(prefix) && i + 1 < flags.size() ? flags.get(++i) : null);
            if (val != null) for (String s : val.split(",")) if (!s.trim().isEmpty()) result.add(s.trim());
        }
        return result;
    }

    private static boolean hasNoFlag(List<String> flags, String prefix) {
        for (String f : flags) if (f.equals(prefix) || f.startsWith(prefix + "=")) return false;
        return true;
    }

    private static String findTagPrefix(List<String> tags, String prefix) {
        for (String t : tags) if (t.startsWith(prefix)) return t;
        return null;
    }
}
