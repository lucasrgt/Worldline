package worldline.testkit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.EnergyAdapter;
import org.lazuria.playtest.Fluid;
import org.lazuria.playtest.FluidAdapter;
import org.lazuria.playtest.GameBody;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.Registry;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Chest;
import org.lazuria.playtest.vanilla.Dispenser;
import org.lazuria.playtest.vanilla.Fluids;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.block;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.gas;
import static org.lazuria.playtest.Playtest.slot;
import static org.lazuria.playtest.Playtest.test;

/** Slot roles, tanks and energy ports of a machine, from its map and through the adapters of an extension. */
public final class MachineMapTest {
    private static final Registry NONE = Registry.of(Collections.emptyList());
    private static Path root;
    private static int runs;

    private MachineMapTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-machine-map-");
        withoutMap();
        write("examplemod-pump.toml", "# the pump", "block = \"examplemod:pump\" # one block", "", "[slots]",
                "input = 0", "battery = 2", "upgrade = [3, 4, 5]", "[tanks]", "water = 0", "drain = 1", "[gases]",
                "air = 0", "[energy]", "port = 0");
        slots();
        ports();
        savedValues();
        files();
        System.out.println("MachineMapTest passed");
    }

    /** One tank of ten buckets; the energy goes up to 500. */
    private static final class PumpApi implements PlaytestExtension, FluidAdapter, EnergyAdapter {
        @Override public void register(Registry registry) { registry.fluids(this).energy(this); }
        @Override public boolean covers(BlockAt block) { return block.state().legacyId() == 200; }
        @Override public Fluid fluid(BlockAt block, int tank) { return Fluids.WATER; }
        @Override public int amount(BlockAt block, int tank) {
            return tank == 0 ? (Integer) block.tileEntity().nbt("water") : 0;
        }
        @Override public int fill(BlockAt block, int tank, Fluid fluid, int amount) {
            return tank == 0 ? add(block, "water", amount, 10_000) : 0;
        }
        @Override public int stored(BlockAt block, int port) { return (Integer) block.tileEntity().nbt("energy"); }
        @Override public int charge(BlockAt block, int port, int amount) { return add(block, "energy", amount, 500); }

        private static int add(BlockAt block, String key, int amount, int room) {
            int now = (Integer) block.tileEntity().nbt(key), taken = Math.min(amount, room - now);
            block.tileEntity().put(key, now + taken);
            return taken;
        }
    }

    private static BlockAt pump(GameContext ctx) { return ctx.place(block("examplemod:pump")).at(8, 65, 8); }

    private static void withoutMap() {
        fails(NONE, "no machine map for examplemod:pump: add one to " + shown(),
                ctx -> pump(ctx).container().put(slot("input"), Items.COAL));
        passes(Registry.of(Collections.singletonList(new PumpApi())), ctx -> expect(pump(ctx).energy()).hasStored(0));
    }

    private static void slots() {
        passes(NONE, ctx -> {
            BlockAt pump = pump(ctx);
            pump.container().put(slot("input"), Items.COAL, 3).put(slot("upgrade", 1), Items.STICK);
            expect(pump.container().get(0).count()).toBe(3);
            expect(pump.container().get(4)).toBe(Items.STICK);
            expect(pump.container().get(slot("battery"))).toBeNull();
        });
        fails(NONE, "examplemod:pump has no slot \"inpt\"; slots: input, battery, upgrade",
                ctx -> pump(ctx).container().get(slot("inpt")));
        fails(NONE, "slot \"upgrade\" of examplemod:pump is 3 slots; name one, such as slot(\"upgrade\", 0)",
                ctx -> pump(ctx).container().get(slot("upgrade")));
        fails(NONE, "examplemod:pump has no slot \"upgrade\" 3; it has 3",
                ctx -> pump(ctx).container().get(slot("upgrade", 3)));
        fails(NONE, "a chest has slots 0 to 26, not 27", ctx -> Chest.slot(27));
        fails(NONE, "Dispenser.slot(8) belongs to b1.7.3:dispenser, not [200:0] at (8, 65, 8)",
                ctx -> pump(ctx).container().get(Dispenser.slot(8)));
    }

    private static void ports() {
        Registry registry = Registry.of(Collections.singletonList(new PumpApi()));
        passes(registry, ctx -> {
            BlockAt pump = pump(ctx);
            given(pump.tank("water")).isEmpty();
            pump.tank("water").fill(Fluids.WATER, 1000).fill(Fluids.WATER, 500);
            expect(pump.tank("water")).contains(Fluids.WATER, 1500).contains(Fluids.WATER);
            expect(pump.tank("water").amount()).toBe(1500);
            expect(pump.tank("water").fluid()).toBe(Fluids.WATER);
            expect(pump.energy().charge(200)).hasStored(200);
        });
        fails(registry, "tank \"water\" has too little b1.7.3:lava", ctx -> {
            BlockAt pump = pump(ctx);
            pump.tank("water").fill(Fluids.WATER, 1000);
            pump.energy().charge(7);
            expect(pump.tank("water")).contains(Fluids.LAVA, 500);
        }, "at least 500 mB of b1.7.3:lava", "1000 mB of b1.7.3:water (drain 0 mB, energy 7)");
        fails(registry, "tank \"water\" took 10000 of 10001 mB of b1.7.3:water: it holds 10000 mB of b1.7.3:water",
                ctx -> pump(ctx).tank("water").fill(Fluids.WATER, 10_001));
        fails(registry, "examplemod:pump took 500 of 501 energy: it stores 500",
                ctx -> pump(ctx).energy().charge(501));
        fails(registry, "the stored energy differs at (8, 65, 8)", ctx -> expect(pump(ctx).energy()).hasStored(3),
                "3", "0");
        fails(registry, "examplemod:pump has no tank \"steam\"; tanks: water, drain", ctx -> pump(ctx).tank("steam"));
        fails(registry, "examplemod:pump has no gas tank \"steam\"; gas tanks: air", ctx -> pump(ctx).gas("steam"));
        fails(registry, uncovered("gas", "examplemod:pump"),
                ctx -> pump(ctx).gas("air").fill(gas("examplemod:hydrogen"), 5));
        fails(NONE, uncovered("liquids", "examplemod:pump"), ctx -> pump(ctx).tank("water").amount());
        fails(registry, uncovered("energy", "b1.7.3:stone"),
                ctx -> ctx.place(Blocks.STONE).at(8, 65, 8).energy());
    }

    private static String uncovered(String kind, String block) {
        return "no " + kind + " adapter for " + block + "\n\n  Add an adapter for its " + kind + " API to extensions "
                + "in playtest.toml,\n  or read the raw value with tileEntity().nbt(key).";
    }

    private static void savedValues() {
        passes(NONE, ctx -> expect(pump(ctx).tileEntity().put("energy", 5).nbt("energy")).toBe(5));
        fails(NONE, "Pump at (8, 65, 8) saves no enrgy; it saves energy, water",
                ctx -> pump(ctx).tileEntity().put("enrgy", 5));
    }

    private static void files() throws Exception {
        write("second.toml", "block = [\"b1.7.3:stone\", \"examplemod:pump\"]");
        broken("two machine maps for examplemod:pump: examplemod-pump.toml and second.toml");
        write("second.toml", "block = \"examplemod:pmp\"");
        broken("machine map second.toml: unknown block examplemod:pmp");
        line("second.toml: block is missing", "[slots]");
        line("second.toml:1: unknown key name; only block stands before the tables", "name = 1");
        line("second.toml:1: block must be \"modid:name\", not pump", "block = pump");
        line("second.toml:1: unknown table [ports]; the tables are slots, tanks, gases, energy", "[ports]");
        line("second.toml:3: slot 1 is input and output", "[slots]", "input = [0, 1]", "output = 1");
        line("second.toml:2: slots.input must be a number or a list of them, not one", "[slots]", "input = one");
        line("second.toml:2: tanks.water must be a number", "[tanks]", "water = [0]");
        line("second.toml:3: tanks.water is set twice", "[tanks]", "water = 0", "water = 1");
        line("second.toml:2: unknown key energy.ports; the key is port", "[energy]", "ports = 0");
        line("second.toml:1: expected [table] or key = value, found Input = 1", "Input = 1");
    }

    private static void line(String message, String... lines) throws Exception {
        write("second.toml", lines);
        broken("machine map " + message);
    }

    private static void broken(String message) {
        fails(NONE, message, ctx -> pump(ctx).container().get(slot("input")));
    }

    private static String shown() { return root.resolve("machines").toString().replace('\\', '/'); }

    private static void write(String name, String... lines) throws Exception {
        Files.createDirectories(root.resolve("machines"));
        Files.write(root.resolve("machines").resolve(name), Arrays.asList(lines));
    }

    private static void passes(Registry registry, GameBody body) {
        String told = run(registry, body).errorMessage();
        require(told == null, told);
    }

    private static void fails(Registry registry, String message, GameBody body) {
        TestResult test = run(registry, body);
        require(message.equals(test.errorMessage()), "expected " + message + " but: " + test.errorMessage());
    }

    private static void fails(Registry registry, String message, GameBody body, String expected, String received) {
        TestResult test = run(registry, body);
        require(message.equals(test.errorMessage()) && expected.equals(test.expected())
                && received.equals(test.received()), test.errorMessage() + ": " + test.expected() + " / "
                + test.received());
    }

    private static TestResult run(Registry registry, GameBody body) {
        return new TestRunner().run(new PlaytestSpec() {
            @Override protected void define() { test("t", game().run(body)); }
        }, new RunnerOptions().provider(new BuildingRuntimeProvider()).registry(registry).sources(root)
                .artifacts(root.resolve("artifacts-" + runs++)).snapshots(root.resolve("snapshots"))
                .runtimeLock(root.resolve("runtime.lock")), null).tests().get(0);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
