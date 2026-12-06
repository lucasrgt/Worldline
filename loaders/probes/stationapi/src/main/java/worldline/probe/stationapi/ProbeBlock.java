package worldline.probe.stationapi;

import java.util.Random;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.material.Material;
import net.minecraft.world.World;
import net.modificationstation.stationapi.api.template.block.TemplateBlockWithEntity;
import net.modificationstation.stationapi.api.util.Identifier;

/** Probe block with random tick, scheduled tick, and BlockEntity for StationAPI. */
public final class ProbeBlock extends TemplateBlockWithEntity {
    public static final int SCHEDULED_DELAY = 10;

    public ProbeBlock(Identifier identifier) {
        super(identifier, Material.STONE);
        setTickRandomly(true);
        setHardness(1.5F);
        setTranslationKey(identifier);
    }

    @Override
    public int getTickRate() {
        return SCHEDULED_DELAY;
    }

    @Override
    public void onPlaced(World world, int x, int y, int z) {
        super.onPlaced(world, x, y, z);
        world.scheduleBlockUpdate(x, y, z, this.id, getTickRate());
    }

    @Override
    public void onTick(World world, int x, int y, int z, Random random) {
        int nextMeta = (world.getBlockMeta(x, y, z) + 1) & 15;
        world.setBlockMeta(x, y, z, nextMeta);
        BlockEntity entity = world.getBlockEntity(x, y, z);
        if (entity instanceof ProbeBlockEntity probe) {
            probe.recordBlockPulse();
        }
        world.scheduleBlockUpdate(x, y, z, this.id, getTickRate());
    }

    @Override
    protected BlockEntity createBlockEntity() {
        return new ProbeBlockEntity();
    }
}
