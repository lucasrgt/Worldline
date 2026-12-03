/** Fixture mod: one block, one item, one entity and one TileEntity, with MLProp ids. */
public class mod_PdAlpha extends BaseMod {
    @MLProp(name = "blockId", min = 1, max = 255)
    public static int blockId = 200;
    @MLProp(name = "itemId", min = 256, max = 31999)
    public static int itemId = 5000;
    public static PdAlphaBlock block;

    public mod_PdAlpha() {
        block = new PdAlphaBlock(blockId);
        new PdAlphaItem(itemId);
        ModLoader.RegisterEntityID(PdAlphaBlock.class, "PdAlphaWalker", 120);
        ModLoader.RegisterTileEntity(PdAlphaItem.class, "PdAlphaTE");
        ModLoader.AddSmelting(block.id, "ingot");
    }

    @Override
    public String Version() {
        return "1";
    }
}

class PdAlphaBlock extends na {
    final int id;

    PdAlphaBlock(int id) {
        super(id);
        this.id = id;
    }
}

class PdAlphaItem extends ej {
    PdAlphaItem(int shifted) {
        super(shifted - 256);
    }
}
