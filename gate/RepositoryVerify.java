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
    private final boolean runtime;
    private final VerifyReport report;

    private RepositoryVerify(boolean runtime) {
        GateWorkMetrics.reset();
        this.runtime = runtime;
        this.report = new VerifyReport(root, runtime ? "runtime" : "verify");
    }

    public static void main(String[] arguments) {
        boolean runtime = Arrays.equals(arguments, new String[] {"--runtime"});
        if (arguments.length > 0 && !runtime) {
            System.err.println("usage: java gate/Gate.java [--runtime]");
            System.exit(2);
        }
        RepositoryVerify verify = new RepositoryVerify(runtime);
        try {
            verify.execute(); System.out.println("verify passed"); verify.report.finish("passed", null);
        } catch (Exception error) {
            verify.report.finish("failed", error);
            System.err.println("verify failed: " + error.getMessage());
            System.exit(1);
        }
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
        report.step("harness-self-tests", () -> {
            for (String test : List.of("AdapterKindCheckTest", "ChangedPlanTest", "CollectionSwapCheckTest",
                    "CommitPolicyTest", "ConflictMarkerCheckTest", "CrossCheckTest",
                    "DocValueTest", "EnvReferenceCheckTest", "EvidencePinTest", "EvidencePinLegacyTest",
                    "FlakeHistoryTest", "GameSlotsTest",
                    "HarnessRelease8CheckTest", "LineEndingCheckTest", "MiniJsonTest", "OracleConsumerCheckTest",
                    "PlaytestParityCheckTest", "PrerequisitesTest", "CaseLedgerTest", "CaseDependenciesTest",
                    "ManifestCaseKeysTest",
                    "GameJdkResealTest", "CaseFleetTest", "NoticesCheckTest", "PublishGraphCheckTest",
                    "ProtocolLedgerTest", "ProtocolPreflightTest",
                    "RecompileDefectCheckTest", "RunHistoryTest", "SmokeRetryTest",
                    "SubsystemCensusCheckTest",
                    "TestInputsTest", "TestReceiptCacheTest", "TestSurfaceCheckTest", "UnreachableLedgerCheckTest",
                    "UntestedLedgerCheckTest",
                    "LockstepScriptTest",
                    "VerifyFastTest", "FreezeProofTest", "WireCensusCheckTest", "WireClientTimeoutTest",
                    "WorkflowCheckTest"))
                harness(test);
            run(Arrays.asList("java", "-Xmx1g", "census/mod-surface/modscan/ModScan.java", "self-test")); });
        report.step("cross-oracle", () -> harness("CrossCheck"));
        report.step("realtime-bands",
                () -> run(Arrays.asList("java", "-Xmx1g", "oracles/realtime/RealtimeOracle.java", "check")));
        report.step("contracts",
                () -> run(Arrays.asList("java", "-Xmx1g", "contracts/tools/Contracts.java", "check")));
        report.step("pack-doctor", () -> run(Arrays.asList("python3", "-B", "loaders/packdoctor/run_tests.py",
                System.getProperty("java.home"))));
        report.step("optimization", () -> {
            harness("OptimizationCatalogCheckTest"); harness("OptimizationCatalogCheck"); });
        report.step("behavior-contracts", () -> {
            harness("BehaviorCompletenessCheck"); harness("FunctionalCensusCheck"); });
        report.step("subsystem-census", () -> harness("SubsystemCensusCheck"));
        report.step("run-loop-census", () -> harness("RunLoopCensusCheck"));
        report.step("server-main-census", () -> harness("ServerMainCensusCheck"));
        report.step("unreachable-ledger", () -> harness("UnreachableLedgerCheck"));
        report.step("branch-account", () -> harness("UntestedLedgerCheck"));
        report.step("playtest-parity", () -> harness("PlaytestParityCheck"));
        report.step("protocol-preflight", () -> harness("ProtocolPreflight"));
        report.step("case-preflight", () -> harness("CasePreflight"));
        report.step("adapter-kinds", () -> harness("AdapterKindCheck"));
        report.step("wire-census", () -> harness("WireCensusCheck"));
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
        report.step("harness-release-8", () -> HarnessRelease8Check.execute(root, build));
        report.step("smoke-runners", () -> new SmokeRunnerBuild(root, build).compile());
        List<Path> outputs = report.value("modules",
                () -> new ModuleBuild(root, build, config.values(), modules).compileAll());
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
