package worldline.probe.examplemod;

import java.util.Random;
import net.minecraft.src.Block;
import net.minecraft.src.MapColor;
import net.minecraft.src.Material;

/**
 * examplemod:ruby_block: a solid full block that drops one ruby when broken by hand or with a
 * pickaxe, like an ore. It ships no texture: it draws the vanilla terrain tile at {@link #TILE}.
 */
final class RubyBlock extends Block {
    /** Terrain tile 24, the tile the vanilla diamond block draws. */
    static final int TILE = 24;
    /** Harvestable by hand, unlike the vanilla rock material. */
    private static final Material GEM = new Material(MapColor.tntColor);

    private final int drop;

    RubyBlock(int id, int drop) {
        super(id, TILE, GEM);
        setHardness(5.0F);
        setResistance(10.0F);
        setStepSound(soundMetalFootstep);
        setBlockName("ruby_block");
        this.drop = drop;
    }

    @Override public int idDropped(int metadata, Random random) { return drop; }
}
