package worldline.probe.ornithe.client;

import net.minecraft.unmapped.C_40735137; // BlockEntity (ow)
import net.minecraft.unmapped.C_74087615; // NbtCompound (nu)

/** Deterministic ticking BlockEntity with NBT persistence on Calamus gen2 client. */
public final class ProbeTileEntity extends C_40735137 {
    private int probeTicks;
    private int pulseCount;
    private String probeTag = "worldline:probe_te";

    public ProbeTileEntity() {}

    @Override
    public void m_60917416() { // tick
        probeTicks++;
        if (probeTicks % 20 == 0) {
            pulseCount++;
        }
    }

    public void recordBlockPulse() {
        pulseCount++;
        m_38999452(); // markDirty
    }

    @Override
    public void m_08722866(C_74087615 tag) { // readNbt
        super.m_08722866(tag);
        probeTicks = tag.m_35587574("probeTicks");
        pulseCount = tag.m_35587574("pulseCount");
        if (tag.m_97612750("probeTag")) {
            probeTag = tag.m_47517355("probeTag");
        }
    }

    @Override
    public void m_55164141(C_74087615 tag) { // writeNbt
        super.m_55164141(tag);
        tag.m_20318863("probeTicks", probeTicks);
        tag.m_20318863("pulseCount", pulseCount);
        tag.m_91017064("probeTag", probeTag);
    }
}
