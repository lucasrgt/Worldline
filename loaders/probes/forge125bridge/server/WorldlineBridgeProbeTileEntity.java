/**
 * Probe TileEntity: counts its ticks and, every 10 ticks, cycles its block's metadata (a pulse);
 * saves ticks, pulses and activations, so its NBT hash changes every tick.
 *
 * <p>1.2.5 server names: qj TileEntity, ph NBTTagCompound, ge World.
 */
public final class WorldlineBridgeProbeTileEntity extends qj {
    public static final int PULSE = 10;
    public int ticks;
    public int pulses;
    public int activations;

    @Override
    public void q_() { // updateEntity
        ticks++;
        if (ticks % PULSE == 0 && k != null) { // worldObj
            int meta = (k.c(l, m, n) + 1) & 15; // getBlockMetadata(xCoord, yCoord, zCoord)
            k.c(l, m, n, meta); // setBlockMetadataWithNotify
            pulses++;
        }
    }

    @Override
    public void a(ph tag) { // readFromNBT
        super.a(tag);
        ticks = tag.f("WlTicks");
        pulses = tag.f("WlPulses");
        activations = tag.f("WlActivations");
    }

    @Override
    public void b(ph tag) { // writeToNBT
        super.b(tag);
        tag.a("WlTicks", ticks);
        tag.a("WlPulses", pulses);
        tag.a("WlActivations", activations);
    }
}
