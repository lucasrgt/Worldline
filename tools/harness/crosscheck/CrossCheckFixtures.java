/**
 * Fixture lines for {@link CrossCheckTest} written in the real formats (client-trace 1,
 * saves-roundtrip-diff 1 and its summary), so the contracts schemas describe every line a fixture holds.
 */
final class CrossCheckFixtures {
    /** A saves-roundtrip-diff-summary 1 whose whole diff stays under local/. */
    static final String ROUND_TRIP_SUMMARY = "saves-roundtrip-diff-summary 1\nfull sha256=" + "0".repeat(64)
            + " lines=7 local=local/evidence/1.2.5/vanilla/saves/roundtrip-diff.txt\n"
            + "summary unchanged_files=0 changed_files=1\n";

    private CrossCheckFixtures() { }

    /** A client-trace 1 tick line with the summary fields of a b1.7.3 headless run. */
    static String clientTick(int tick) {
        return "t " + tick + " time=" + tick + " rng=- math=0 display=" + tick
                + " next-id=1 entities=1 screen=- focus=1 dim=0 renders=0\n";
    }

    /** A saves-roundtrip-diff 1 with one changed region whose chunk (0,0) changes TileTicks[0].t from 4. */
    static String roundTripDiff(int t) {
        return "saves-roundtrip-diff 1\nbefore scripted-world save-path=save-all\n"
                + "after roundtrip-reload save-path=save-all\n"
                + "file-diff region/r.0.0.mca category=region size=8192->8192 raw_same=false chunks_nbt_same=false\n"
                + "  chunk-diff 0 0 sector=2+1->2+1 comp_len=500->500 comp_same=false nbt_same=false\n"
                + "    tag-value-diff Level.TileTicks[0].t TAG_Int 4 -> " + t + "\n"
                + "summary unchanged_files=0 changed_files=1\n";
    }
}
