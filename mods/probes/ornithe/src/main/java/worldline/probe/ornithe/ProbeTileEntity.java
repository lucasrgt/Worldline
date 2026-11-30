package worldline.probe.ornithe;

import net.minecraft.unmapped.C_40735137; // BlockEntity (jh)
import net.minecraft.unmapped.C_74087615; // NbtCompound (iq)

/** Deterministic ticking BlockEntity with NBT persistence on Calamus gen2. */
public final class ProbeTileEntity extends C_40735137 {
    private int probeTicks;
    private int pulseCount;
    private String probeTag = "worldline:probe_te";

    public ProbeTileEntity() {}

    @Override
    public void m_60917416() { // tick (g_)
        probeTicks++;
        if (probeTicks % 20 == 0) {
            pulseCount++;
        }
    }

    public void recordBlockPulse() {
        pulseCount++;
        m_38999452(); // markDirty (i)
    }

    public int probeTicks() {
        return probeTicks;
    }

    public int pulseCount() {
        return pulseCount;
    }

    @Override
    public void m_08722866(C_74087615 tag) { // readNbt (a)
        super.m_08722866(tag);
        probeTicks = tag.m_35587574("probeTicks"); // getInt (e)
        pulseCount = tag.m_35587574("pulseCount");
        if (tag.m_97612750("probeTag")) { // contains (b)
            probeTag = tag.m_47517355("probeTag"); // getString (i)
        }
    }

    @Override
    public void m_55164141(C_74087615 tag) { // writeNbt (b)
        super.m_55164141(tag);
        tag.m_20318863("probeTicks", probeTicks); // putInt (a)
        tag.m_20318863("pulseCount", pulseCount);
        tag.m_91017064("probeTag", probeTag); // putString (a)
    }
}
