package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Map;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.SuiteDefinition;
import org.lazuria.playtest.TestCase;
import org.lazuria.playtest.TestDefinition;
import org.lazuria.playtest.TestNode;
import org.lazuria.playtest.TestPlan;
import org.lazuria.playtest.TestRuntimeProvider;
import org.lazuria.playtest.TestRuntimeProviders;
import worldline.testkit.CompositeReporter;
import worldline.testkit.RunnerOptions;
import worldline.testkit.TestReporter;
import worldline.testkit.TestResult;
import worldline.testkit.TestRunResult;
import worldline.testkit.TestRunner;

/** CLI front-end for Java specs and event-driven reporters. */
final class TestCommand {
    private TestCommand() {}

    static int run(String[] arguments, PrintStream output, PrintStream error)
            throws IOException, ReflectiveOperationException {
        if (arguments.length == 1 || arguments.length == 2 && !"--help".equals(arguments[1])
                || !command(arguments[1]) && !"--help".equals(arguments[1]))
            arguments = TestProjectConfig.expand(arguments, error);
        if (arguments.length == 2 && "--help".equals(arguments[1])) return usage(output, 0);
        if (arguments.length == 3 && command(arguments[1]) && "--help".equals(arguments[2]))
            return usage(output, 0);
        if (arguments.length < 3 || !command(arguments[1])) return usage(error, 2);
        TestOptions parsed = TestOptions.parse(arguments);
        if ("list".equals(arguments[1]) || "inspect".equals(arguments[1])) {
            try (TestSpecLoader loader = new TestSpecLoader(parsed.source, parsed.classpath)) {
                List<PlaytestSpec> specs = loader.loadAll(parsed.spec);
                output.println("WORLDLINE_TEST_COLLECTION=PASS"); output.println("files=" + specs.size());
                for (PlaytestSpec spec : specs) {
                    TestPlan plan = spec.collect(); output.println("spec=" + plan.specName());
                    if ("inspect".equals(arguments[1])) inspect(plan.root(), "", output);
                    else list(plan.root(), "", output);
                }
                return 0;
            }
        }
        if (parsed.official) {
            if (!"run".equals(arguments[1])) throw new IllegalArgumentException("--official goes with test run");
            return official(arguments, parsed, output);
        }
        if (parsed.mods.size() > 1 || parsed.modConfig != null)
            throw new IllegalArgumentException("more than one --mod, and --mod-config, need --official");
        if ("watch".equals(arguments[1])) return TestWatch.run(parsed, output, error);
        if ("minimize".equals(arguments[1])) parsed.minimize = true;
        if (parsed.matrixHosts.size() <= 1) return SpecRun.exitCode(execute(parsed, output), parsed.allowEmpty);
        int maxCode = 0;
        java.util.List<String> summary = new java.util.ArrayList<>();
        Path baseArtifacts = parsed.artifacts, baseHtml = parsed.html;
        for (String host : parsed.matrixHosts) {
            parsed.loaderName = host;
            parsed.providerName = worldline.projectconfig.LoaderHosts.providerId(host);
            parsed.artifacts = baseArtifacts.resolve(host);
            if (baseHtml != null) parsed.html = baseHtml.resolveSibling("report-" + host + ".html");
            int code = SpecRun.exitCode(execute(parsed, output), parsed.allowEmpty);
            summary.add(host + "=" + (code == 0 ? "PASS" : "FAIL(" + code + ")"));
            maxCode = Math.max(maxCode, code);
        }
        output.println(" Matrix  " + String.join(" | ", summary));
        return maxCode;
    }

    private static int official(String[] arguments, TestOptions parsed, PrintStream output) throws IOException {
        if (parsed.useProjectMods) {
            Path given = parsed.mod;
            applyProjectModpack(parsed, output);
            if (given == null && parsed.mod != null) parsed.mods.add(parsed.mod);
        }
        List<String> hosts = parsed.matrixHosts.isEmpty() ? List.of(parsed.loaderName) : parsed.matrixHosts;
        Path artifacts = parsed.artifacts;
        int worst = 0;
        for (String host : hosts) {
            parsed.loaderName = host;
            if (hosts.size() > 1) parsed.artifacts = artifacts.resolve(host);
            worst = Math.max(worst, OfficialSpecsCommand.run(arguments, parsed, output));
        }
        return worst;
    }

    static TestRunResult execute(TestOptions parsed, PrintStream output)
            throws IOException, ReflectiveOperationException {
        if (parsed.useProjectMods) applyProjectModpack(parsed, output);
        if (parsed.acquireRuntime && !"none".equals(parsed.providerName)) {
            try {
                Path root = java.nio.file.Paths.get("").toAbsolutePath().normalize();
                var locs = worldline.projectconfig.ConfigLocations.current();
                var cfg = worldline.projectconfig.ConfigLoader.load(root, locs);
                SpecRun.acquireRuntimes(cfg, locs, output);
            } catch (Exception error) {
                throw new IOException("runtime acquisition failed: " + error.getMessage(), error);
            }
        }
        try (TestSpecLoader loader = new TestSpecLoader(parsed.source, parsed.classpath)) {
            List<PlaytestSpec> specs = loader.loadAll(parsed.spec);
            parsed.provider = provider(parsed, specs, loader.classLoader());
            int rounds = Math.max(1, Math.max(parsed.repeat, parsed.verify));
            TestRunResult result = null;
            for (int r = 0; r < rounds; r++) {
                long savedSeed = parsed.seed;
                if (parsed.verify > 1) parsed.seed = savedSeed + r;
                RunnerOptions options = parsed.options();
                List<TestReporter> reporters = parsed.reporters(output);
                TestReporter reporter = reporters.size() == 1 ? reporters.get(0)
                        : new CompositeReporter(reporters.toArray(new TestReporter[0]));
                try { result = new TestRunner().run(specs, options, reporter); }
                finally { reporter.close(); parsed.seed = savedSeed; }
                copyArtifactAliases(result);
                if (!result.passed()) break;
            }
            Path htmlTarget = parsed.html != null ? parsed.html
                    : parsed.artifacts.toAbsolutePath().normalize().getParent().resolve("report.html");
            HtmlReportWriter.write(htmlTarget, "v0.3.1", parsed.game, parsed.loaderName, result);
            GitHubActionsSupport.emitTestSummary(result, parsed.game, parsed.loaderName, output);
            return result;
        }
    }

    private static TestRuntimeProvider provider(TestOptions parsed, List<PlaytestSpec> specs, ClassLoader loader)
            throws ReflectiveOperationException {
        if ("none".equals(parsed.providerName)) return null;
        boolean needed = parsed.mod != null || specsNeedRuntime(specs);
        try {
            return TestRuntimeProviders.discover(parsed.providerName, loader);
        } catch (IllegalArgumentException missing) {
            if ("b1.7.3".equals(parsed.providerName) || TestOptions.DEFAULT_PROVIDER.equals(parsed.providerName)) {
                try {
                    if ("b1.7.3".equals(parsed.providerName))
                        return TestRuntimeProviders.discover(TestOptions.DEFAULT_PROVIDER, loader);
                    return TestRuntimeProviders.discover("b1.7.3", loader);
                } catch (IllegalArgumentException stillMissing) {
                    if (parsed.autoRuntime && !parsed.providerExplicit && !needed) return null;
                    throw new IllegalArgumentException("no runtime provider for b1.7.3", stillMissing);
                }
            }
            if (parsed.autoRuntime && !parsed.providerExplicit && !needed) return null;
            throw missing;
        }
    }

    private static void applyProjectModpack(TestOptions parsed, PrintStream output) throws IOException {
        try {
            Path root = java.nio.file.Paths.get("").toAbsolutePath().normalize();
            var locs = worldline.projectconfig.ConfigLocations.current();
            var cfg = worldline.projectconfig.ConfigLoader.load(root, locs);
            if (!ModpackSupport.hasPackConfig(cfg)) return;
            var allPack = ModpackSupport.resolve(cfg, locs, List.of(), List.of(), false);
            List<String> problems = ModpackSupport.ensureOrCheckLock(cfg, allPack.mods(), true, output);
            if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
            var pack = (parsed.only.isEmpty() && parsed.without.isEmpty()) ? allPack
                    : ModpackSupport.resolve(cfg, locs, parsed.only, parsed.without, false);
            if (!pack.mods().isEmpty()) {
                parsed.mod = pack.mods().get(0).archive();
                for (int i = 1; i < pack.mods().size(); i++) parsed.classpath.add(pack.mods().get(i).archive());
                parsed.loaderName = pack.loader();
                if (!parsed.providerExplicit)
                    parsed.providerName = worldline.projectconfig.LoaderHosts.providerId(pack.loader());
            }
        } catch (RuntimeException error) {
            throw error;
        } catch (Exception error) {
            throw new IOException("modpack resolution failed: " + error.getMessage(), error);
        }
    }

    private static boolean specsNeedRuntime(List<PlaytestSpec> specs) {
        for (PlaytestSpec spec : specs) if (nodeNeedsRuntime(spec.collect().root())) return true;
        return false;
    }

    private static boolean nodeNeedsRuntime(TestNode node) {
        if (node instanceof TestDefinition def) return def.body() instanceof TestCase;
        if (node instanceof SuiteDefinition suite)
            for (TestNode child : suite.children()) if (nodeNeedsRuntime(child)) return true;
        return false;
    }

    private static void copyArtifactAliases(TestRunResult result) throws IOException {
        for (TestResult test : result.tests()) {
            for (Path art : test.artifacts()) copyArtifactAliases(art.getParent());
        }
    }

    static void copyArtifactAliases(Path directory) throws IOException {
        if (directory == null || !Files.isDirectory(directory)) return;
        Map<String, String> aliases = Map.of("failure.wltrace", "failure.trace",
                "timeout.wltrace", "timeout.trace", "minimized.wlscenario", "minimized.scenario");
        for (Map.Entry<String, String> entry : aliases.entrySet()) {
            Path src = directory.resolve(entry.getKey());
            if (Files.isRegularFile(src))
                Files.copy(src, directory.resolve(entry.getValue()), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static boolean command(String value) {
        return "run".equals(value) || "list".equals(value) || "inspect".equals(value)
                || "watch".equals(value) || "minimize".equals(value);
    }

    private static void list(SuiteDefinition suite, String prefix, PrintStream output) {
        String next = "root".equals(suite.name()) ? prefix
                : prefix.isEmpty() ? suite.name() : prefix + " > " + suite.name();
        for (TestNode child : suite.children()) {
            if (child instanceof SuiteDefinition) list((SuiteDefinition) child, next, output);
            else output.println("test=" + (next.isEmpty() ? child.name() : next + " > " + child.name()));
        }
    }

    private static void inspect(SuiteDefinition suite, String prefix, PrintStream output) {
        String next = "root".equals(suite.name()) ? prefix
                : prefix.isEmpty() ? suite.name() : prefix + " > " + suite.name();
        for (TestNode child : suite.children()) {
            if (child instanceof SuiteDefinition) inspect((SuiteDefinition) child, next, output);
            else {
                TestDefinition test = (TestDefinition) child;
                output.println("test=" + (next.isEmpty() ? test.name() : next + " > " + test.name())
                        + " location=" + test.location() + " tags=" + test.tags()
                        + " skip=" + test.skipped() + " todo=" + test.todoMode()
                        + " only=" + test.onlyMode() + " concurrent=" + test.concurrentMode()
                        + " retry=" + test.retries() + " timeout=" + test.timeoutMillis());
            }
        }
    }

    private static int usage(PrintStream output, int status) {
        output.println("usage: worldline test <run|watch|list|inspect|minimize> <spec.jar|classes> [spec.class] [options]");
        output.println("options: --classpath=PATHS --mod=JAR --official --mod-config=DIR --loader=ID --world=DIR --provider=CLASS|none --reporter=default,verbose,dot,json,junit,agent");
        output.println("         --name=REGEX --file=REGEX --tag=TAG --line=N --seed=N --timeout=MS --retry=N --bail=N");
        output.println(
                "         --ci --allow-only -u --minimize --shuffle --pass-with-no-tests --no-unicode --overlay");
        return status;
    }
}
