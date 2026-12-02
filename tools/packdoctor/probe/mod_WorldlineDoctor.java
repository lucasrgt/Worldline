/** First-party dependency probe. Placing its marker copies the registered probe block above it. */
public final class mod_WorldlineDoctor extends BaseModMp {
    public mod_WorldlineDoctor() {
        ModLoader.RegisterBlock(new DoctorMarker());
    }

    @Override public String Version() { return "1.0"; }
}

final class DoctorMarker extends na {
    DoctorMarker() {
        super(212, hj.e);
        a("worldlineDoctorMarker");
    }

    @Override
    public void c(dj world, int x, int y, int z) {
        super.c(world, x, y, z);
        world.b(x, y + 1, z, mod_WorldlineProbe.probeBlockId, 0);
    }
}
