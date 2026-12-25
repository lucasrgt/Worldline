package worldline.testapi;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.VariantSpec;

/** Unit tests for TestKit 2.0 scenario builder, plain-text format, and domain compiler. */
public final class ScenarioApiTest {
    private ScenarioApiTest() {
    }

    public static void main(String[] arguments) throws Exception {
        variantValidation();
        builderAndRoundTrip();
        compileServerV1AndV2();
        compileLighting();
        compileOtherDomains();
        compileProbeVariants();
        rejectInvalidInputs();
        System.out.println("ScenarioApiTest passed");
    }

    private static void variantValidation() {
        require(VariantSpec.vanilla().isVanilla(), "vanilla flag");
        require("vanilla".equals(VariantSpec.parse("vanilla").id()), "vanilla parse");
        VariantSpec mod = VariantSpec.parse("modloadermp+z-mod+a-mod");
        require(!mod.isVanilla() && "modloadermp".equals(mod.loader()), "loader parse");
        require("modloadermp+a-mod+z-mod".equals(mod.id()), "sorted mod ids");
        require(Arrays.asList("a-mod", "z-mod").equals(mod.mods()), "mods list");
        expectIllegal(() -> VariantSpec.parse("modloadermp"), "loader without mod");
        expectIllegal(() -> VariantSpec.parse("vanilla+probe"), "vanilla with mod");
        expectIllegal(() -> VariantSpec.parse("modloadermp+dup+dup"), "duplicate mod");
    }

    private static void builderAndRoundTrip() {
        EvidenceScenario scenario = Scenarios.scenario("redstone-sample")
                .game("b1.7.3")
                .variant("vanilla")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .seed(17320110707L)
                .ticks(40)
                .preload(16)
                .mobs(false)
                .anchor("0.5 64 0.5")
                .digestEvery(10)
                .option("custom.note", "clock")
                .setBlock(1, 0, "100", 0, 1, 0)
                .setBlock(2, 0, "101", 0, 76, 5)
                .observeTwinsMatch()
                .observeMinTicks(40)
                .observeBlockStateSeen(76, 5)
                .build();
        String text = ScenarioFormat.format(scenario);
        require(text.startsWith("worldline-scenario 2\n"), "header");
        require(text.contains("option custom.note clock\n"), "custom option serialization");
        EvidenceScenario parsed = ScenarioFormat.parse(text);
        require(scenario.equals(parsed), "exact round-trip mismatch:\n" + text);
        EvidenceScenario withComments = ScenarioFormat.parse("# leading comment\n"
                + text.replace("seed 17320110707", "seed 17320110707 # world seed"));
        require(scenario.equals(withComments), "comment stripping failed");
    }

    private static void compileServerV1AndV2() {
        EvidenceScenario v1 = Scenarios.scenario("clock-v1")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .seed(42L)
                .ticks(20)
                .preload(16)
                .mobs(false)
                .anchor("0.5 64 0.5")
                .digestEvery(10)
                .setBlock(5, 1, "100", 0, 55, 0)
                .setBlock(2, 0, "100", 0, 1, 0)
                .build();
        CompiledScenario c1 = ScenarioCompiler.compile(v1);
        require("lockstep-script 1".equals(c1.targetFormat()), "v1 format");
        require("script".equals(c1.fileExtension()), "v1 ext");
        require(c1.content().indexOf("@ 2 set 0 100 0 1 0")
                < c1.content().indexOf("@ 5 set 1 100 0 55 0"), "tick sort order");
        require(c1.sha256().equals(ScenarioCompiler.compile(v1).sha256()), "deterministic hash");

        EvidenceScenario v2 = Scenarios.scenario("players-v2")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .seed(42L)
                .ticks(30)
                .preload(196)
                .mobs(true)
                .anchor("none")
                .option("nether", "0")
                .at(1, "login", "0", "alice", "1")
                .at(5, "chat", "0", "hello")
                .build();
        CompiledScenario c2 = ScenarioCompiler.compile(v2);
        require("lockstep-script 2".equals(c2.targetFormat()), "v2 format");
        require(c2.content().contains("nether-rand-seed "), "v2 nether seeds");
        require(c2.content().contains("@ 1 login 0 alice 1"), "v2 login op");
    }

    private static void compileLighting() throws Exception {
        String header = "worldline-scenario 2\nname light-pair\ndomain lighting\nseed 17320110707\n"
                + "ticks 2\npreload 0\nanchor none\ndigest-every 2\n@ 1 set 0 100 0 89 0\n";
        CompiledScenario light = ScenarioCompiler.compile(ScenarioFormat.parse(header));
        require("lockstep-script 1".equals(light.targetFormat()), "lighting format");
        require(light.content().contains("digest-every 2\nobserve-light-updates 1\n@ 1 set 0 100 0 89 0\n"),
                "a lighting script records the light updates: " + light.content());
    }

    private static void compileOtherDomains() throws Exception {
        EvidenceScenario client = Scenarios.scenario("walk")
                .domain(EvidenceDomain.CLIENT_SIMULATION)
                .seed(99L)
                .worldMode("flat")
                .renderMode("none")
                .ticks(20)
                .key(2, "forward", "down")
                .key(10, "forward", "up")
                .build();
        CompiledScenario cc = ScenarioCompiler.compile(client);
        require("client-script 1".equals(cc.targetFormat()), "client format");
        require(cc.content().contains("@ 2 key forward down"), "client key op");

        EvidenceScenario render = Scenarios.scenario("day-view")
                .domain(EvidenceDomain.RENDERING)
                .scene("terrain-day-fancy")
                .option("world", "overworld")
                .option("graphics", "fancy")
                .option("camera", "-64.5 ~11.0 128.5 -140.0 16.0")
                .step("hotbar", "0", "278", "1", "0")
                .build();
        CompiledScenario cr = ScenarioCompiler.compile(render);
        require("render-scene 1".equals(cr.targetFormat()), "render format");
        require(cr.content().contains("hotbar 0 278 1 0\n"), "render directive");

        EvidenceScenario wg = Scenarios.scenario("seed-check")
                .domain(EvidenceDomain.WORLDGEN)
                .seed(17320110707L)
                .dimension(0)
                .observeChunkCount(81)
                .build();
        CompiledScenario cwg = ScenarioCompiler.compile(wg);
        require("worldgen-spec 1".equals(cwg.targetFormat()), "worldgen format");
        require("run 17320110707 0".equals(cwg.metadata("oracle.command")), "worldgen cmd");

        EvidenceScenario saves = Scenarios.scenario("save-check")
                .domain(EvidenceDomain.SAVES)
                .saveCase("fresh-world")
                .build();
        List<String> frozen = new ArrayList<String>();
        for (String line : Files.readAllLines(Paths.get("evidence/b1.7.3/vanilla/saves/index.txt")))
            if (line.startsWith("case ")) frozen.add(line.split(" ")[1]);
        require(frozen.equals(new ArrayList<String>(ScenarioDomainCompilers.SAVES_CASES)),
                "a scenario file reaches every frozen save case");
        CompiledScenario cs = ScenarioCompiler.compile(saves);
        require("saves-spec 1".equals(cs.targetFormat()), "saves format");
        require("fresh-world".equals(cs.metadata("case")), "saves case");

        EvidenceScenario proto = Scenarios.scenario("wire-check")
                .domain(EvidenceDomain.PROTOCOL)
                .option("mode", "record")
                .build();
        CompiledScenario cp = ScenarioCompiler.compile(proto);
        require("protocol-spec 1".equals(cp.targetFormat()), "protocol format");
    }

    private static void compileProbeVariants() {
        EvidenceScenario ml = Scenarios.scenario("ml-probe")
                .modVariant("modloadermp", "worldline-probe")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .side("server")
                .option("runs", "2")
                .step("verify-artifacts")
                .step("build-probe", "server")
                .step("smoke-probe", "server")
                .build();
        CompiledScenario cml = ScenarioCompiler.compile(ml);
        require("probe-spec 1".equals(cml.targetFormat()), "probe format");
        require("modloadermp".equals(cml.metadata("loader")), "probe loader");
        require("server".equals(cml.metadata("side")), "probe side");

        EvidenceScenario st = Scenarios.scenario("st-probe")
                .modVariant("stationapi", "worldline")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .side("server")
                .build();
        require("stationapi".equals(ScenarioCompiler.compile(st).metadata("loader")), "stapi");
    }

    private static void rejectInvalidInputs() {
        expectIllegal(() -> ScenarioFormat.parse("worldline-scenario 1\nname x\ndomain worldgen\n"),
                "wrong header version");
        expectIllegal(() -> ScenarioFormat.parse("worldline-scenario 2\ndomain worldgen\n"),
                "missing name");
        expectIllegal(() -> ScenarioFormat.parse("worldline-scenario 2\nname x\n"),
                "missing domain");
        expectIllegal(() -> ScenarioFormat.parse("worldline-scenario 2\nname x\ndomain worldgen\n"
                + "seed 1\nseed 2\n"), "duplicate option");
        expectIllegal(() -> ScenarioCompiler.compile(Scenarios.scenario("bad-mod")
                .modVariant("modloadermp", "third-party-mod")
                .domain(EvidenceDomain.SERVER_SIMULATION).build()), "third-party mod");
        expectIllegal(() -> ScenarioCompiler.compile(Scenarios.scenario("bad-tick")
                .domain(EvidenceDomain.SERVER_SIMULATION).ticks(10)
                .setBlock(11, 0, "100", 0, 1, 0).build()), "tick out of range");
        expectIllegal(() -> ScenarioCompiler.compile(Scenarios.scenario("bad-case")
                .domain(EvidenceDomain.SAVES).saveCase("nope").build()), "bad saves case");
    }

    private static void expectIllegal(Runnable action, String label) {
        try {
            action.run();
            throw new AssertionError("expected IllegalArgumentException for " + label);
        } catch (IllegalArgumentException expected) {
            // expected
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
