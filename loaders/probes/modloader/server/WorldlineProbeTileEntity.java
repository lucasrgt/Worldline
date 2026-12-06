/** Deterministic ticking TileEntity with NBT persistence for b1.7.3 server. */
public final class WorldlineProbeTileEntity extends jh {
    private int probeTicks;
    private int pulseCount;
    private String probeTag = "worldline:probe_te";

    public WorldlineProbeTileEntity() {}

    @Override
    public void g_() {
        probeTicks++;
        if (probeTicks % 20 == 0) {
            pulseCount++;
        }
    }

    public void recordBlockPulse() {
        pulseCount++;
        i();
    }

    public int probeTicks() {
        return probeTicks;
    }

    public int pulseCount() {
        return pulseCount;
    }

    @Override
    public void a(iq tag) {
        super.a(tag);
        probeTicks = tag.e("probeTicks");
        pulseCount = tag.e("pulseCount");
        if (tag.b("probeTag")) {
            probeTag = tag.i("probeTag");
        }
    }

    @Override
    public void b(iq tag) {
        super.b(tag);
        tag.a("probeTicks", probeTicks);
        tag.a("pulseCount", pulseCount);
        tag.a("probeTag", probeTag);
    }
}
