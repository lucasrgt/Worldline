/** Deterministic ticking TileEntity with NBT persistence for b1.7.3 client. */
public final class WorldlineProbeTileEntity extends ow {
    private int probeTicks;
    private int pulseCount;
    private String probeTag = "worldline:probe_te";

    public WorldlineProbeTileEntity() {}

    @Override
    public void n_() {
        probeTicks++;
        if (probeTicks % 20 == 0) {
            pulseCount++;
        }
    }

    public void recordBlockPulse() {
        pulseCount++;
        y_();
    }

    public int probeTicks() {
        return probeTicks;
    }

    public int pulseCount() {
        return pulseCount;
    }

    @Override
    public void a(nu tag) {
        super.a(tag);
        probeTicks = tag.e("probeTicks");
        pulseCount = tag.e("pulseCount");
        if (tag.b("probeTag")) {
            probeTag = tag.i("probeTag");
        }
    }

    @Override
    public void b(nu tag) {
        super.b(tag);
        tag.a("probeTicks", probeTicks);
        tag.a("pulseCount", pulseCount);
        tag.a("probeTag", probeTag);
    }
}
