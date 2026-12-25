package stateful;

import static org.lazuria.playtest.Expect.expect;

import org.lazuria.playtest.Action;
import org.lazuria.playtest.Between;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.GameContext;
import org.lazuria.playtest.Invariant;
import org.lazuria.playtest.Model;
import org.lazuria.playtest.Stack;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Furnace;
import org.lazuria.playtest.vanilla.Items;

/** What a player can do with a furnace and twelve iron ore. */
public final class FurnaceModel implements Model {
    private static final int ORE = 12;
    private final GameContext ctx;
    private final BlockAt furnace;

    public FurnaceModel(GameContext ctx) {
        this.ctx = ctx;
        furnace = ctx.place(Blocks.FURNACE).at(8, 65, 11);
        ctx.player().give(Blocks.IRON_ORE, ORE).give(Items.COAL, 8);
    }

    public boolean isPlaced() { return !furnace.is(Blocks.AIR); }
    public boolean hasOre() { return isPlaced() && ctx.player().inventory().count(Blocks.IRON_ORE) > 0; }
    public boolean hasCoal() { return isPlaced() && ctx.player().inventory().count(Items.COAL) > 0; }
    public boolean hasOutput() { return isPlaced() && furnace.container().get(Furnace.OUTPUT) != null; }

    @Action(when = "hasOre") public void putOre(@Between(min = 1, max = 4) int count) {
        ctx.player().moveItems(furnace.container(), Furnace.INPUT, Blocks.IRON_ORE, count);
    }

    @Action(when = "hasCoal") public void putFuel(@Between(min = 1, max = 2) int count) {
        ctx.player().moveItems(furnace.container(), Furnace.FUEL, Items.COAL, count);
    }

    @Action(when = "hasOutput") public void takeOutput() {
        ctx.player().takeAll(furnace.container(), Furnace.OUTPUT);
    }

    @Action(when = "hasOutput") public void breakBlock() { furnace.breakWith(Items.IRON_PICKAXE); }

    @Invariant("no item is lost or made") public void itemsBalance() {
        expect(ctx.countEverywhere(Blocks.IRON_ORE) + ctx.countEverywhere(Items.IRON_INGOT)).toBe(ORE);
    }

    @Invariant("a slot holds a stack or less") public void outputFits() {
        Stack output = isPlaced() ? furnace.container().get(Furnace.OUTPUT) : null;
        if (output != null) expect(output.count()).toBeLessThanOrEqual(64);
    }
}
