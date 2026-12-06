package worldline.probe.examplemod;

import net.minecraft.src.Block;
import net.minecraft.src.Item;
import net.minecraft.src.ItemBlock;
import worldline.b173.B173Mod;
import worldline.b173.B173ModContext;

/**
 * The examplemod probe: registers examplemod:ruby_block (block id {@link #ID}) with its block item,
 * and the gem item examplemod:ruby (item id {@link #RUBY}) that the block drops. Everything is
 * removed again when the runtime closes.
 */
public final class ExampleMod implements B173Mod {
    /** A block id that vanilla Beta 1.7.3 leaves free (vanilla ends at 96; the ModLoader probe uses 210). */
    static final int ID = 200;
    /** An item id that vanilla Beta 1.7.3 leaves free (vanilla items end at 359, records at 2257). */
    static final int RUBY = 2000;

    @Override public void onLoad(B173ModContext context) {
        if (Block.blocksList[ID] != null || Item.itemsList[ID] != null || Item.itemsList[RUBY] != null)
            throw new IllegalStateException("block id " + ID + " or item id " + RUBY + " is already taken");
        new RubyBlock(ID, RUBY);
        new ItemBlock(ID - 256);
        new Ruby(RUBY);
        context.nameBlock("examplemod:ruby_block", ID);
        context.nameItem("examplemod:ruby", RUBY);
    }

    @Override public void onTick(B173ModContext context) {}

    @Override public void onDispose() {
        Block.blocksList[ID] = null;
        Item.itemsList[ID] = null;
        Item.itemsList[RUBY] = null;
        Block.opaqueCubeLookup[ID] = false;
        Block.lightOpacity[ID] = 0;
        Block.canBlockGrass[ID] = false;
        Block.isBlockContainer[ID] = false;
        Block.tickOnLoad[ID] = false;
        Block.lightValue[ID] = 0;
    }
}
