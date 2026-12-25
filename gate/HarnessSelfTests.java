import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** The gate's {@code harness-self-tests} step: each test in its own JVM, several at once ({@link StepPool}). */
final class HarnessSelfTests {
    private static final List<String> TESTS = List.of(
            "AdapterKindCheckTest", "CacheLockTest", "CaseDependenciesTest", "CaseFleetTest", "CaseLedgerTest",
            "ChangedPlanTest", "CollectionSwapCheckTest", "CommitPolicyTest", "ConflictMarkerCheckTest",
            "CrossCheckTest", "DocsLinkCheckTest", "DocValueTest", "EnvReferenceCheckTest", "EvidencePinLegacyTest",
            "EvidencePinTest", "FlakeHistoryTest", "FreezeProofTest", "GameJdkResealTest", "GameSlotsTest",
            "HarnessRelease8CheckTest", "LineEndingCheckTest", "LockstepScriptTest", "ManifestCaseKeysTest",
            "MiniJsonTest", "NoticesCheckTest", "OracleConsumerCheckTest", "PlaytestParityCheckTest",
            "PrerequisitesTest", "ProtocolLedgerTest", "ProtocolPreflightTest", "PublishGraphCheckTest",
            "RecompileDefectCheckTest", "RunHistoryTest", "SmokeRetryTest", "SubsystemCensusCheckTest",
            "TestInputsTest", "TestReceiptCacheTest", "TestSurfaceCheckTest", "TreePassTest",
            "UnreachableFindingsCacheTest", "UnreachableLedgerCheckTest", "UntestedLedgerCheckTest",
            "VerifyFastTest", "WireCensusCheckTest", "WireClientTimeoutTest", "WorkflowCheckTest");

    private HarnessSelfTests() { }

    static void execute(Path root) throws Exception {
        List<StepPool.Task> tasks = new ArrayList<>();
        tasks.add(new StepPool.Task("ModScan self-test", () -> run(root, List.of("java", "-Xmx1g",
                "census/mod-surface/modscan/ModScan.java", "self-test"))));
        for (String test : TESTS)
            tasks.add(new StepPool.Task(test, () -> run(root, List.of("java", "-cp",
                    System.getenv("WORLDLINE_HARNESS_CP"), test))));
        StepPool.run(tasks);
    }

    private static void run(Path root, List<String> command) throws Exception {
        String output = ProcessCapture.require(root, command, ProcessCapture.environmentTimeout());
        if (!output.isBlank()) System.out.print(output);
    }
}
