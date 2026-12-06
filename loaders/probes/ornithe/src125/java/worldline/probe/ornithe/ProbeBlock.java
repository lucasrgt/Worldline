package worldline.probe.ornithe;

import java.util.Random;
import net.minecraft.unmapped.C_40735137; // BlockEntity (jh)
import net.minecraft.unmapped.C_64041439; // World (dj)
import net.minecraft.unmapped.C_73452336; // BlockWithBlockEntity (lb)
import net.minecraft.unmapped.C_89604096; // Material (hj)

/** Probe block with random tick, scheduled tick, and BlockEntity on Calamus gen2. */
public final class ProbeBlock extends C_73452336 {
    public static final int SCHEDULED_DELAY = 10;

    public ProbeBlock(int blockId) {
        super(blockId, C_89604096.f_64385500); // Material.STONE
        m_44795498(true); // setTicksRandomly
        m_85502623(1.5F); // setStrength
        m_73501903("worldlineProbeBlock"); // setKey
    }

    @Override
    public int m_79518977() { // getTickRate
        return SCHEDULED_DELAY;
    }

    @Override
    public void m_69334720(C_64041439 world, int x, int y, int z) { // onAdded
        super.m_69334720(world, x, y, z);
        world.m_26749924(x, y, z, this.f_84602679, m_79518977()); // scheduleTick
    }

    @Override
    public void m_56075420(C_64041439 world, int x, int y, int z, Random random) { // tick
        int nextMeta = (world.m_06541281(x, y, z) + 1) & 15; // getBlockMetadata
        world.m_38188749(x, y, z, nextMeta); // setBlockMetadata
        C_40735137 entity = world.m_40611090(x, y, z); // getBlockEntity
        if (entity instanceof ProbeTileEntity probe) {
            probe.recordBlockPulse();
        }
        world.m_26749924(x, y, z, this.f_84602679, m_79518977()); // scheduleTick
    }

    @Override
    public C_40735137 m_22794655() { // createBlockEntity (public in 1.2.5)
        return new ProbeTileEntity();
    }
}
