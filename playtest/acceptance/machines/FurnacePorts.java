package machines;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.EnergyAdapter;
import org.lazuria.playtest.Fluid;
import org.lazuria.playtest.FluidAdapter;
import org.lazuria.playtest.MatchResult;
import org.lazuria.playtest.Matcher;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.Registry;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Fluids;

/** What an energy or liquids mod would bring, over the numbers that a furnace saves. */
public final class FurnacePorts implements PlaytestExtension, EnergyAdapter, FluidAdapter {
    @Override public void register(Registry registry) { registry.energy(this).fluids(this); }

    @Matcher public static MatchResult isLit(BlockAt block) {
        return Blocks.LIT_FURNACE.matches(block.state()) ? MatchResult.pass()
                : MatchResult.fail("the furnace at " + block.pos() + " is not lit").at(block);
    }

    @Override public boolean covers(BlockAt block) { return "Furnace".equals(block.tileEntity().id()); }
    @Override public int stored(BlockAt block, int port) { return number(block, "BurnTime"); }
    @Override public int charge(BlockAt block, int port, int amount) {
        block.tileEntity().put("BurnTime", stored(block, port) + amount);
        return amount;
    }
    @Override public Fluid fluid(BlockAt block, int tank) { return Fluids.LAVA; }
    @Override public int amount(BlockAt block, int tank) { return number(block, "CookTime"); }
    @Override public int fill(BlockAt block, int tank, Fluid fluid, int amount) {
        block.tileEntity().put("CookTime", amount(block, tank) + amount);
        return amount;
    }

    private static int number(BlockAt block, String key) { return (Integer) block.tileEntity().nbt(key); }
}
