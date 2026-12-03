/**
 * First-party ID-shift probe for world integrity. Two builds differ only in WorldlineShiftIds: the block, item
 * and TileEntity ids move between them while the entity keeps its name, so heal has every kind of rewrite.
 */
public final class mod_WorldlineShift extends BaseModMp {
    public mod_WorldlineShift() {
        ModLoader.RegisterBlock(new WorldlineShiftBlock(WorldlineShiftIds.BLOCK));
        ModLoader.RegisterTileEntity(WorldlineShiftTile.class, WorldlineShiftIds.TILE);
        new WorldlineShiftItem(WorldlineShiftIds.ITEM);
        ModLoader.RegisterEntityID(WorldlineShiftEntity.class, "WorldlineShiftWalker", WorldlineShiftIds.ENTITY);
    }

    @Override
    public String Version() {
        return WorldlineShiftIds.VERSION;
    }
}

/** A block with a TileEntity, so cells, metadata and tile compounds all carry the shifted id. */
final class WorldlineShiftBlock extends lb {
    WorldlineShiftBlock(int id) {
        super(id, hj.e);
        a("worldlineShiftBlock");
    }

    @Override
    protected jh a_() {
        return new WorldlineShiftTile();
    }
}

/** A tile entity with one saved value and no tick, so a reload must give back the same compound. */
final class WorldlineShiftTile extends jh {
    private int shiftValue = 7;

    @Override
    public void a(iq tag) {
        super.a(tag);
        shiftValue = tag.e("shiftValue");
    }

    @Override
    public void b(iq tag) {
        super.b(tag);
        tag.a("shiftValue", shiftValue);
    }
}

/** An item whose id moves between the two builds. */
final class WorldlineShiftItem extends ej {
    WorldlineShiftItem(int shiftedId) {
        super(shiftedId - 256);
        a("worldlineShiftItem");
    }
}

/** A still entity with one saved value. */
final class WorldlineShiftEntity extends lq {
    private int shiftValue = 3;

    public WorldlineShiftEntity(dj world) {
        super(world);
        b(0.6F, 1.2F);
    }

    @Override
    protected void b() {
    }

    @Override
    public void m_() {
    }

    @Override
    protected void a(iq tag) {
        shiftValue = tag.e("shiftValue");
    }

    @Override
    protected void b(iq tag) {
        tag.a("shiftValue", shiftValue);
    }
}
