package worldline.testkit;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import worldline.testapi.Scenarios;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioHexDigest;
import worldline.testmodel.ScenarioRunReport;
import worldline.testmodel.TraceDiffReport;

/** Unit and integration tests for TestKit 2.0 diff reporting and external candidate runs. */
public final class PlaytestRunnerTest {
    private PlaytestRunnerTest() {
    }

    public static void main(String[] arguments) throws Exception {
        diffLockstepTraces();
        diffClientAndTerrainTraces();
        diffRenderSavesWireAndProbeTraces();
        diffCanonicalTraces();
        evaluateObservations();
        probeTraceNormalization();
        externalCandidateMatchAndDivergence();
        ModLoadCases.run();
        TickObservationCases.run();
        System.out.println("PlaytestRunnerTest passed");
    }

    private static void diffLockstepTraces() {
        String base = "lockstep-trace 1\n"
                + "seed 17320110707\n"
                + "setup time=0 rng=1111 math=2222 chunks=1 entities=1 next-id=2\n"
                + "t 1 time=1 rng=aaaa math=bbbb chunks=1 entities=1 next-id=2\n"
                + "b 0 101 0 76 5\n"
                + "t 2 time=2 rng=cccc math=dddd chunks=1 entities=1 next-id=2\n"
                + "b 0 101 0 75 5\n"
                + "d 2 blocks=111 meta=222 light=333\n"
                + "end 9\n";
        require(DomainTraceDiff.compare(EvidenceDomain.SERVER_SIMULATION, base, base).matched(),
                "identical lockstep should match");

        String blockDrift = base.replace("b 0 101 0 75 5", "b 0 101 0 76 5");
        TraceDiffReport bd = DomainTraceDiff.compare(
                EvidenceDomain.SERVER_SIMULATION, "official", base, "candidate", blockDrift);
        require(!bd.matched(), "block drift should diverge");
        require("tick".equals(bd.firstUnitKind()) && "tick 2".equals(bd.firstUnit()),
                "wrong unit: " + bd.firstUnit());
        require("block(0,101,0)".equals(bd.firstField()), "wrong field: " + bd.firstField());
        require("75:5".equals(bd.expectedValue()) && "76:5".equals(bd.actualValue()),
                "wrong values: " + bd.expectedValue() + " vs " + bd.actualValue());

        String rngDrift = base.replace("rng=cccc", "rng=ffff");
        TraceDiffReport rd = DomainTraceDiff.compare(
                EvidenceDomain.SERVER_SIMULATION, base, rngDrift);
        require("tick 2".equals(rd.firstUnit()) && "summary.rng".equals(rd.firstField()),
                "wrong summary diff: " + rd.render());

        String digestDrift = base.replace("blocks=111", "blocks=999");
        TraceDiffReport dd = DomainTraceDiff.compare(
                EvidenceDomain.SERVER_SIMULATION, base, digestDrift);
        require("tick 2".equals(dd.firstUnit()) && "digest.blocks".equals(dd.firstField()),
                "wrong digest diff: " + dd.render());
    }

    private static void diffClientAndTerrainTraces() {
        String clientBase = "client-trace 1\n"
                + "t 5 time=5 rng=1111 screen=- focus=true dim=0\n"
                + "p 0 4050000000000000 0 0 0 0 0 0 g=1 fall=0 hp=20\n"
                + "inv slot=0 hash=abcdef0123456789\n"
                + "end 5\n";
        String clientDrift = clientBase.replace("4050000000000000", "4051000000000000");
        TraceDiffReport cd = DomainTraceDiff.compare(
                EvidenceDomain.CLIENT_SIMULATION, clientBase, clientDrift);
        require(!cd.matched() && "tick 5".equals(cd.firstUnit())
                && "player.posY".equals(cd.firstField()), "client diff: " + cd.render());

        String terrainBase = "terrain-trace 1\n"
                + "seed 17320110707\n"
                + "dimension 0\n"
                + "-4 -4 blocks=aaa meta=bbb skylight=ccc blocklight=ddd height=eee biomes=fff populated=1\n"
                + "-4 -3 blocks=111 meta=222 skylight=333 blocklight=444 height=555 biomes=666 populated=1\n"
                + "end 2\n";
        String terrainDrift = terrainBase.replace("biomes=666", "biomes=999");
        TraceDiffReport td = DomainTraceDiff.compare(
                EvidenceDomain.WORLDGEN, terrainBase, terrainDrift);
        require(!td.matched() && "chunk".equals(td.firstUnitKind())
                && "chunk (-4,-3)".equals(td.firstUnit())
                && "biomes".equals(td.firstField())
                && "666".equals(td.expectedValue()) && "999".equals(td.actualValue()),
                "terrain diff: " + td.render());
    }

    private static void diffRenderSavesWireAndProbeTraces() {
        String renderBase = "render-evidence 1\nname terrain-day-fancy\n"
                + "rgba_sha256 aaa\nnon_black_pixels 407688\nluma_grid 2 2\n10 20\n30 40\n";
        String renderDrift = renderBase.replace("30 40", "30 41");
        TraceDiffReport rd = DomainTraceDiff.compare(
                EvidenceDomain.RENDERING, renderBase, renderDrift);
        require(!rd.matched() && "frame terrain-day-fancy".equals(rd.firstUnit())
                && "luma_grid[1]".equals(rd.firstField()), "render diff: " + rd.render());

        String savesBase = "saves-digest 1\ncase fresh-world\nsave-path=save-all\n"
                + "file level.dat category=level.dat size=100 raw_mode=normalized(Data.LastPlayed) raw_sha256="
                + hex('a') + " nbt_sha256=" + hex('b') + "\n"
                + "file region/r.0.0.mcr category=region size=8192 raw_mode=normalized(region-timestamps) raw_sha256="
                + hex('c') + " nbt_sha256=-\n"
                + "chunk 0 0 sector=2 count=1 ts=normalized comp=2 comp_len=500 comp_sha256=" + hex('d')
                + " nbt_sha256=" + hex('e') + "\nend 7\n";
        String savesDrift = savesBase.replace("comp_sha256=" + hex('d'), "comp_sha256=" + hex('f'));
        TraceDiffReport sd = DomainTraceDiff.compare(
                EvidenceDomain.SAVES, savesBase, savesDrift);
        require(!sd.matched() && "region/r.0.0.mcr chunk (0,0)".equals(sd.firstUnit())
                && "comp_sha256".equals(sd.firstField()), "saves diff: " + sd.render());

        String wireBase = "wire-trace 2\nprotocol 14\n"
                + "C2S 1 0x02 Handshake str=\"WirePlayer\" t=2 raw_sha256=" + hex('1') + "\n"
                + "S2C 1 0x06 SpawnPosition x=8 y=70 z=8 t=6 raw_sha256=" + hex('2') + "\n";
        String wireDrift = wireBase.replace("y=70", "y=69");
        TraceDiffReport wd = DomainTraceDiff.compare(
                EvidenceDomain.PROTOCOL, wireBase, wireDrift);
        require(!wd.matched() && "S2C #1 0x06 SpawnPosition".equals(wd.firstUnit())
                && "y".equals(wd.firstField()), "wire diff: " + wd.render());

        String probeBase = "probe-trace 1\nvariant modloadermp+worldline-probe\n"
                + "registered side=server blockId=210 itemId=12010\nend 4\n";
        String probeDrift = probeBase.replace("blockId=210", "blockId=211");
        TraceDiffReport pd = DomainTraceDiff.compare(
                EvidenceDomain.SERVER_SIMULATION, probeBase, probeDrift);
        require(!pd.matched() && "registered".equals(pd.firstUnit())
                && "blockId".equals(pd.firstField()), "probe diff: " + pd.render());
    }

    private static void diffCanonicalTraces() {
        String left = "v2|seed=7|schema=x,y|tick0=1,2|tick1=3,4";
        String right = "v2|seed=7|schema=x,y|tick0=1,2|tick1=3,9";
        TraceDiffReport diff = DomainTraceDiff.compare(
                EvidenceDomain.SERVER_SIMULATION, left, right);
        require(!diff.matched() && "tick1".equals(diff.firstUnit())
                && "y".equals(diff.firstField()) && "4".equals(diff.expectedValue())
                && "9".equals(diff.actualValue()), "canonical diff: " + diff.render());
    }

    private static void evaluateObservations() {
        EvidenceScenario scenario = Scenarios.scenario("obs-check")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .observeTwinsMatch()
                .observeMinTicks(2)
                .observeBlockStateSeen(76, 5)
                .observe("block-changes-at-least", "2")
                .build();
        String trace = "lockstep-trace 1\nt 1 time=1\nb 0 101 0 76 5\nt 2 time=2\nb 0 101 0 75 5\n";
        String sha = ScenarioHexDigest.sha256(trace);
        require(ObservationEvaluator.evaluate(scenario.observations(), trace, sha, true).isEmpty(),
                "valid observations failed");
        List<String> failed = ObservationEvaluator.evaluate(
                scenario.observations(), "lockstep-trace 1\nt 1 time=1\n", sha, false);
        require(failed.size() == 4, "expected 4 failed observations, got " + failed);
    }

    private static void probeTraceNormalization() {
        EvidenceScenario scenario = Scenarios.scenario("probe-norm")
                .modVariant("modloadermp", "worldline-probe")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .side("server")
                .build();
        String build = "REPRODUCIBLE_OK server bytes=6586 sha256=abc123\n";
        String run1 = "2026-11-30 01:00:00 [INFO] WORLDLINE_MODLOADER_PROBE_REGISTERED side=server\n"
                + "2026-11-30 01:00:01 [INFO] Mod Loaded: mod_WorldlineProbe 1.0.0\n"
                + "2026-11-30 01:00:02 [INFO] Done (111111ns)! For help, type \"help\"\n"
                + "SMOKE_MODLOADER_SERVER=PASS\n";
        String run2 = "2026-11-30 02:55:19 [INFO] WORLDLINE_MODLOADER_PROBE_REGISTERED side=server\n"
                + "2026-11-30 02:55:20 [INFO] Mod Loaded: mod_WorldlineProbe 1.0.0\n"
                + "2026-11-30 02:55:25 [INFO] Done (999999ns)! For help, type \"help\"\n"
                + "SMOKE_MODLOADER_SERVER=PASS\n";
        String t1 = ProbeScenarioExecutor.normalizeTrace(scenario, "modloadermp", "server",
                build, run1);
        String t2 = ProbeScenarioExecutor.normalizeTrace(scenario, "modloadermp", "server",
                build, run2);
        require(t1.equals(t2), "probe traces should normalize identically:\n" + t1 + "\nvs\n" + t2);
        require(t1.contains("probe.build.server bytes=6586 sha256=abc123"), "build digest");
        require(t1.contains("smoke.result SMOKE_MODLOADER_SERVER=PASS"), "smoke marker");
    }

    private static void externalCandidateMatchAndDivergence() throws Exception {
        Path temp = Files.createTempDirectory("worldline-playtest-ext-");
        try {
            Path baseline = temp.resolve("baseline.trace");
            String baselineText = "lockstep-trace 1\n"
                    + "seed 17320110707\n"
                    + "setup time=0 rng=1111 chunks=1 entities=1 next-id=2\n"
                    + "t 1 time=1 rng=aaaa chunks=1 entities=1 next-id=2\n"
                    + "b 0 101 0 76 5\n"
                    + "t 2 time=2 rng=bbbb chunks=1 entities=1 next-id=2\n"
                    + "b 0 101 0 75 5\n"
                    + "end 8\n";
            Files.writeString(baseline, baselineText, StandardCharsets.UTF_8);

            Path candidate = temp.resolve("FakeCandidate.java");
            Files.writeString(candidate, "import java.nio.charset.StandardCharsets;\n"
                    + "import java.nio.file.Files;\n"
                    + "import java.nio.file.Path;\n"
                    + "public final class FakeCandidate {\n"
                    + "  public static void main(String[] args) throws Exception {\n"
                    + "    String input = Files.readString(Path.of(args[0]), StandardCharsets.UTF_8);\n"
                    + "    if (!input.startsWith(\"lockstep-script 1\")) System.exit(2);\n"
                    + "    String trace = Files.readString(Path.of(args[1]), StandardCharsets.UTF_8);\n"
                    + "    if (\"diverge\".equals(args[2])) {\n"
                    + "      trace = trace.replace(\"b 0 101 0 75 5\", \"b 0 101 0 76 5\");\n"
                    + "    }\n"
                    + "    if (\"stdout\".equals(args[2])) {\n"
                    + "      System.out.print(trace);\n"
                    + "    } else {\n"
                    + "      Files.writeString(Path.of(args[3]), trace, StandardCharsets.UTF_8);\n"
                    + "    }\n"
                    + "  }\n"
                    + "}\n", StandardCharsets.UTF_8);

            EvidenceScenario scenario = Scenarios.scenario("ext-clock")
                    .domain(EvidenceDomain.SERVER_SIMULATION)
                    .seed(17320110707L)
                    .ticks(10)
                    .preload(16)
                    .setBlock(1, 0, "101", 0, 76, 5)
                    .observeTwinsMatch()
                    .observeMinTicks(2)
                    .build();

            String javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            DomainScenarioRunner runner = new DomainScenarioRunner();

            ScenarioRunnerOptions matchOpts = new ScenarioRunnerOptions()
                    .workDirectory(temp.resolve("work-match"))
                    .baselineTrace(baseline)
                    .externalCommand(Arrays.asList(javaBin, "-Xmx256m", candidate.toString(),
                            "{input}", baseline.toString(), "match", "{output}"));
            ScenarioRunReport match = runner.run(scenario, matchOpts);
            require(match.passed() && match.diff().matched()
                    && "external".equals(match.mode()), "matching candidate failed:\n"
                    + match.render());

            ScenarioRunnerOptions stdoutOpts = new ScenarioRunnerOptions()
                    .workDirectory(temp.resolve("work-stdout"))
                    .baselineTrace(baseline)
                    .externalCommand(Arrays.asList(javaBin, "-Xmx256m", candidate.toString(),
                            "{input}", baseline.toString(), "stdout", "{output}"));
            ScenarioRunReport stdoutMatch = runner.run(scenario, stdoutOpts);
            require(stdoutMatch.passed() && stdoutMatch.diff().matched(),
                    "stdout candidate failed:\n" + stdoutMatch.render());

            ScenarioRunnerOptions divOpts = new ScenarioRunnerOptions()
                    .workDirectory(temp.resolve("work-div"))
                    .baselineTrace(baseline)
                    .externalCommand(Arrays.asList(javaBin, "-Xmx256m", candidate.toString(),
                            "{input}", baseline.toString(), "diverge", "{output}"));
            ScenarioRunReport div = runner.run(scenario, divOpts);
            require(!div.passed() && !div.diff().matched(), "divergent candidate passed");
            require("tick 2".equals(div.diff().firstUnit())
                    && "block(0,101,0)".equals(div.diff().firstField())
                    && "75:5".equals(div.diff().expectedValue())
                    && "76:5".equals(div.diff().actualValue()),
                    "divergent report mismatch:\n" + div.render());
        } finally {
            deleteQuietly(temp);
        }
    }

    private static void deleteQuietly(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (var walk = Files.walk(dir)) {
            for (Path p : walk.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    /** A 64-digit hex value: the SHA-256 width the saves-digest and wire-trace formats use. */
    private static String hex(char digit) {
        return String.valueOf(digit).repeat(64);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
