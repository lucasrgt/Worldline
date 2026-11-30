package worldline.probe.stationapi;

import net.minecraft.block.entity.BlockEntity;
import net.minecraft.nbt.NbtCompound;

/** Deterministic ticking BlockEntity with NBT persistence for StationAPI. */
public final class ProbeBlockEntity extends BlockEntity {
    private int probeTicks;
    private int pulseCount;
    private String probeTag = "worldline:probe_block_entity";

    public ProbeBlockEntity() {}

    @Override
    public void tick() {
        probeTicks++;
        if (probeTicks % 20 == 0) {
            pulseCount++;
        }
    }

    public void recordBlockPulse() {
        pulseCount++;
        markDirty();
    }

    public int probeTicks() {
        return probeTicks;
    }

    public int pulseCount() {
        return pulseCount;
    }

    @Override
    public void readNbt(NbtCompound nbt) {
        super.readNbt(nbt);
        probeTicks = nbt.getInt("probeTicks");
        pulseCount = nbt.getInt("pulseCount");
        if (nbt.contains("probeTag")) {
            probeTag = nbt.getString("probeTag");
        }
    }

    @Override
    public void writeNbt(NbtCompound nbt) {
        super.writeNbt(nbt);
        nbt.putInt("probeTicks", probeTicks);
        nbt.putInt("pulseCount", pulseCount);
        nbt.putString("probeTag", probeTag);
    }
}
