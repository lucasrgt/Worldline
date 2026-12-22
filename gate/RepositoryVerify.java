import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The Worldline 2.0 gate: consumer contracts, evidence pins, budgets, builds and tests. */
final class RepositoryVerify {
    private final Path root = Paths.get("").toAbsolutePath().normalize();
    private final Path build = root.resolve(".worldline/build");
    private final RepositoryConfiguration config = new RepositoryConfiguration(root);
    private final boolean runtime, push;
    private final VerifyReport report;

    private RepositoryVerify(boolean runtime, boolean push) {
        GateWorkMetrics.reset();
        this.runtime = runtime;
        this.push = push;
        this.report = new VerifyReport(root, runtime ? "runtime" : "verify");
    }

    public static void main(String[] arguments) {
        boolean runtime = Arrays.equals(arguments, new String[] {"--runtime"});
        boolean push = Arrays.equals(arguments, new String[] {"--pre-push"});
        if (arguments.length > 0 && !runtime && !push) {
            System.err.println("usage: java gate/Gate.java [--runtime | --pre-push]");
            System.exit(2);
        }
        RepositoryVerify verify = new RepositoryVerify(runtime, push);
        try {
            verify.verify(); System.out.println("verify passed"); verify.report.finish("passed", null);
        } catch (Exception error) {
            verify.report.finish("failed", error);
            System.err.println("verify failed: " + error.getMessage());
            System.exit(1);
        }
    }

    /**
     * The whole gate; with {@code --pre-push}, only the checks that read the history or the local inputs when
     * the whole gate already passed on this exact tree ({@link TreePass}).
     */
    private void verify() throws Exception {
        TreePass passes = new TreePass(root);
        String tree = passes.key();
        String earlier = push ? passes.earlier(tree) : null;
        if (earlier == null) {
            execute();
            if (passes.key().equals(tree)) passes.record(tree); // a tree edited during the run proves nothing
            return;
        }
        System.out.println("  this tree passed the whole gate at " + earlier + ": checking history and inputs only");
        report.step("prerequisites", () -> Prerequisites.execute(root));
        report.step("conflict-markers", () -> ConflictMarkerCheck.execute(root));
        report.step("evidence-pins", () -> EvidencePin.verify(root));
        report.step("commit-policy", () -> CommitPolicy.execute(root));
        report.step("server-main-census", () -> harness("ServerMainCensusCheck"));
        report.step("oracle-consumers", () -> OracleConsumerCheck.execute(root));
        report.step("runtime-inputs", this::verifyRuntimeInputs);
    }

    private void execute() throws Exception {
        System.out.println("Worldline repository verification");
        report.step("prerequisites", () -> Prerequisites.execute(root));
        report.step("conflict-markers", () -> ConflictMarkerCheck.execute(root));
        report.step("line-endings", () -> LineEndingCheck.execute(root));
        report.step("configuration", config::load);
        report.step("oracle-consumers", () -> OracleConsumerCheck.execute(root));
        report.step("evidence-pins", () -> EvidencePin.verify(root));
        report.step("docs", () -> DocsCheck.execute(root));
        report.step("doc-values", () -> DocValueSync.execute(root));
        report.step("env-reference", () -> EnvReferenceCheck.execute(root));
        report.step("responsibilities", () -> ResponsibilityCheck.execute(root));
        report.step("commit-policy", () -> CommitPolicy.execute(root));
        report.step("ratchets", () -> RatchetCheck.execute(root));
        report.step("harness-self-tests", () -> HarnessSelfTests.execute(root));
        report.step("pack-doctor", () -> run(Arrays.asList("python3", "-B", "loaders/packdoctor/run_tests.py",
                System.getProperty("java.home"))));
        StepPool.run(List.of( // each reads the tree and starts its own JVM
                step("cross-oracle", () -> harness("CrossCheck")),
                step("realtime-bands", () -> run(List.of("java", "-Xmx1g",
                        "oracles/realtime/RealtimeOracle.java", "check"))),
                step("contracts", () -> run(List.of("java", "-Xmx1g",
                        "contracts/tools/Contracts.java", "check"))),
                step("optimization", () -> {
                    harness("OptimizationCatalogCheckTest"); harness("OptimizationCatalogCheck"); }),
                step("behavior-contracts", () -> {
                    harness("BehaviorCompletenessCheck"); harness("FunctionalCensusCheck"); }),
                step("subsystem-census", () -> harness("SubsystemCensusCheck")),
                step("run-loop-census", () -> harness("RunLoopCensusCheck")),
                step("server-main-census", () -> harness("ServerMainCensusCheck")),
                step("unreachable-ledger", () -> harness("UnreachableLedgerCheck")),
                step("branch-account", () -> harness("UntestedLedgerCheck")),
                step("playtest-parity", () -> harness("PlaytestParityCheck")),
                step("protocol-preflight", () -> harness("ProtocolPreflight")),
                step("case-preflight", () -> harness("CasePreflight")),
                step("adapter-kinds", () -> harness("AdapterKindCheck")),
                step("wire-census", () -> harness("WireCensusCheck"))));
        if (runtime) {
            run(Arrays.asList("java", "toolchains/Bootstrap.java", "retromcp"));
            run(Arrays.asList("java", "toolchains/mappings/AcquireMappings.java",
                    "games/b1.7.3/mappings/calamus-intermediary-gen2.properties",
                    "games/b1.7.3/mappings/nostalgia.properties",
                    "games/b1.7.3/mappings/feather-gen2.properties"));
        }
        report.step("runtime-inputs", this::verifyRuntimeInputs);
        report.step("recompile-defects", () -> harness("RecompileDefectCheck"));
        report.step("collection-swaps", () -> harness("CollectionSwapCheck"));
        List<String> modules = config.modules();
        report.step("source-policy", () -> new RepositorySourcePolicy(root, config, modules).execute());
        prepareBuildDirectory();
        List<Path> outputs = new ArrayList<>();
        StepPool.run(List.of(
                step("harness-release-8", () -> HarnessRelease8Check.execute(root, build)),
                step("smoke-runners", () -> new SmokeRunnerBuild(root, build).compile()),
                step("modules", () -> outputs.addAll(
                        new ModuleBuild(root, build, config.values(), modules).compileAll()))));
        report.step("portable-adapters",
                () -> new PortableAdapterCheck(root, build, config.required("java.release")).execute());
        report.step("foreign-ui-contract", () -> harness("ForeignUiContractCheck"));
        report.step("release-artifacts", () -> {
            Path distribution = root.resolve(".worldline/dist/playtest");
            if (Files.exists(distribution, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                SafeTreeDelete.delete(distribution);
            run(Arrays.asList("java", "playtest/packaging/PlaytestPackage.java"));
            PlaytestRelease.validateDirectory(root, distribution);
            PublishGraphCheck.execute(root);
            Path engineDist = root.resolve(".worldline/dist/engine");
            if (Files.exists(engineDist, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                SafeTreeDelete.delete(engineDist);
            EnginePackage.validate(root);
            Path cliDist = root.resolve(".worldline/dist/cli");
            if (Files.exists(cliDist, java.nio.file.LinkOption.NOFOLLOW_LINKS))
                SafeTreeDelete.delete(cliDist);
            run(Arrays.asList("java", "-Xmx1g", "release/packaging/CliDistPackage.java"));
            run(Arrays.asList("java", "-Xmx1g", "release/packaging/CliDistPackage.java", "--self-test"));
            run(Arrays.asList("java", "-Xmx1g", "release/central/CentralBundleTool.java", "--self-test"));
        });
        report.step("notices", () -> NoticesCheck.execute(root));
        if (runtime) report.step("mapping-batches", () -> verifyMappingBatches(outputs, modules));
        report.step("atlas-synchronization", () -> MilestoneContract.validateAllCompiledAtlas(root, build));
        report.step("milestone-surfaces", () -> {
            Path api = outputs.get(modules.indexOf("api"));
            Path testmodel = outputs.get(modules.indexOf("testmodel"));
            Path testapi = outputs.get(modules.indexOf("testapi"));
            for (SmokeDiscovery.Entry smoke : SmokeDiscovery.discover(root)) {
                MilestoneContract contract = new MilestoneContract(root, smoke.id, build);
                contract.validateAtlas(api);
                contract.validatePlaytest(api, testmodel, testapi);
            }
            System.out.println("  milestone Atlas + Playtest surfaces agree with descriptors");
        });
        report.step("tests", () -> new TestBuild(root, build, config.values(), modules, outputs).compileAndRun());
    }

    private StepPool.Task step(String name, VerifyReport.Checked action) {
        return new StepPool.Task(name, () -> report.step(name, action));
    }

    private void harness(String type) throws Exception {
        run(Arrays.asList("java", "-cp", System.getenv("WORLDLINE_HARNESS_CP"), type));
    }

    private void verifyRuntimeInputs() throws Exception {
        List<String> command = new ArrayList<>(Arrays.asList(
                "java", "-cp", System.getenv("WORLDLINE_HARNESS_CP"), "RuntimeCheck"));
        if (runtime) command.add("--required");
        run(command);
    }

    private void verifyMappingBatches(List<Path> outputs, List<String> modules) throws Exception {
        Path symbols = outputs.get(modules.indexOf("symbolgraph"));
        run(Arrays.asList("java", "-cp", symbols.toString(),
                "worldline.symbolgraph.MappingBatchMain",
                "local/artifacts/minecraft-b1.7.3-client.jar",
                "local/artifacts/minecraft-b1.7.3-server.jar",
                "local/mappings/calamus-intermediary-gen2-b1.7.3-v2.jar",
                "local/mappings/nostalgia-b1.7.3-build.60-v2.jar",
                "local/mappings/feather-gen2-b1.7.3-build.1-v2.jar",
                "games/b1.7.3/mappings/retromcp-generated.properties",
                "local/workspaces/b1.7.3/conf/mappings.tiny",
                "games/b1.7.3/mappings/sem-m13.properties",
                "games/b1.7.3/mappings/sem-m13-retractions.properties"));
    }

    private void prepareBuildDirectory() throws IOException {
        if (!build.startsWith(root) || build.equals(root))
            throw new IllegalStateException("unsafe build path: " + build);
        Files.createDirectories(build);
        List<String> reusable = List.of("classes", "adapter-classes");
        try (var children = Files.list(build)) {
            for (Path child : children.toList())
                if (!reusable.contains(child.getFileName().toString())) SafeTreeDelete.delete(child);
        }
    }

    private void run(List<String> command) throws Exception {
        String output = ProcessCapture.require(root, command, ProcessCapture.environmentTimeout());
        if (!output.trim().isEmpty()) System.out.print(output);
    }
}
