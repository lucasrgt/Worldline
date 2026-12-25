package machines;

import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Expect.given;
import static org.lazuria.playtest.Playtest.game;
import static org.lazuria.playtest.Playtest.slot;
import static org.lazuria.playtest.Playtest.test;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Fluids;
import org.lazuria.playtest.vanilla.Items;

/** Machines by the names of their ports, with an extension that reads them. */
public final class MachineSpec extends PlaytestSpec {
    @Override protected void define() {
        test("a role names a slot", game().run(ctx -> {
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            furnace.container().put(slot("fuel"), Items.COAL).put(slot("input"), Blocks.IRON_ORE);

            expect(furnace).to(FurnacePorts::isLit).within(2);
            expect(() -> furnace.container().get(slot("output"))).toBe(Items.IRON_INGOT).within(210);
        }));

        test("a role holds several slots", game().run(ctx -> {
            BlockAt chest = ctx.place(Blocks.CHEST).at(8, 65, 8);
            chest.container().put(slot("shelf", 1), Items.COAL).put(slot("last"), Items.STICK);

            expect(chest.container().get(1)).toBe(Items.COAL);
            expect(chest.container().get(26)).toBe(Items.STICK);
        }));

        test("energy runs the machine", game().run(ctx -> {
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            given(furnace).notTo(FurnacePorts::isLit);
            given(furnace.energy()).hasStored(0);
            furnace.container().put(slot("input"), Blocks.IRON_ORE);
            furnace.energy().charge(250);

            ctx.tick(100);

            expect(furnace.energy()).hasStored(150);
            expect(furnace.tank("progress")).contains(Fluids.LAVA, 100);

            ctx.tick(100);

            expect(furnace.energy()).hasStored(50);
            expect(furnace.container().get(slot("output"))).toBe(Items.IRON_INGOT);
            expect(furnace.tank("progress")).isEmpty();
        }));

        test("a filled tank is ahead", game().run(ctx -> {
            BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
            furnace.container().put(slot("input"), Blocks.IRON_ORE);
            furnace.energy().charge(50);
            furnace.tank("progress").fill(Fluids.LAVA, 190);

            ctx.tick(10);

            expect(furnace.container().get(slot("output"))).toBe(Items.IRON_INGOT);
        }));
    }
}
