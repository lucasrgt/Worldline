import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase-4++ rules (part 1:
 * distinct-clinit-slot, can-place-groundcover, dup-dom-coord, placed-meta-zero, place-id-pos).
 */
final class UnreachablePhase4PlusTest {
    private UnreachablePhase4PlusTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase4-plus-a", "P4PAMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. distinct-clinit-slot (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Blk#<init>(ILP4Mat;)V", "P4Blk#TBL:[LP4Blk;");
        UnreachableNewRulesTest.assertNone(f, "P4BlkDup#<init>(I)V");

        // 2. can-place-groundcover (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Cactus#canPlace(LP4Wld;III)Z", "gc=true");
        UnreachableNewRulesTest.assertNone(f, "P4BadPlant#canPlace(LP4Wld;III)Z");

        // 3. dup-dom-coord (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Mush#deadTick(LP4Wld;IIILjava/util/Random;)V",
                "P4Wld#isAir(III)Z");
        UnreachableNewRulesTest.assertNone(f, "P4Mush#liveTick(LP4Wld;IIILjava/util/Random;)V");

        // 4. placed-meta-zero (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Lad#onPlaced(LP4Wld;IIII)V", "meta==0");
        UnreachableNewRulesTest.assertNone(f, "P4BadLad#onPlaced(LP4Wld;IIII)V");

        // 5. place-id-pos (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Wld#canPlaceAt(IIIIZI)Z", "arg0>=1");
        UnreachableNewRulesTest.assertNone(f, "P4Wld#livePlaceAt(IIIIZI)Z");

        UnreachablePhase4PlusOpsTest.run(temp);
    }

    private static final String SOURCE = """
            import java.util.Random;
            public class P4PAMain {
                public static void main(String[] args) {
                    int n = args.length;
                    P4Wld w = new P4Wld(n);
                    P4ItemBlk ib = new P4ItemBlk(P4Blk.CACTUS.id - 256);
                    ib.use(w, n, n, n, 1);
                    P4ItemBlk ib2 = new P4ItemBlk(P4Blk.LAD.id - 256);
                    ib2.use(w, n, n, n, 2);
                    P4ItemBlk ib3 = new P4ItemBlk(P4Blk.BAD_LAD.id - 256);
                    ib3.use(w, n, n, n, 2);
                    P4Blk.BAD_PLANT.canPlace(w, n, n, n);
                    w.livePlaceAt(n, n, n, n, false, 0);
                    P4Mush mu = new P4Mush();
                    Random r = new Random(n);
                    mu.deadTick(w, n, n, n, r);
                    mu.liveTick(w, n, n, n, r);
                    System.out.println(P4BlkDup.A.id + P4BlkDup.B.id);
                }
            }
            class P4Mat {
                static final P4Mat SOLID = new P4Mat();
                static final P4Mat WATER = new P4Mat().setGc();
                boolean gc;
                P4Mat setGc() { this.gc = true; return this; }
                boolean isGc() { return this.gc; }
            }
            class P4Blk {
                static final P4Blk[] TBL = new P4Blk[16];
                static final P4Blk STONE = new P4Blk(1, P4Mat.SOLID);
                static final P4Blk WATER = new P4Blk(2, P4Mat.WATER);
                static final P4Blk CACTUS = new P4Cactus(3, P4Mat.SOLID);
                static final P4Blk BAD_PLANT = new P4BadPlant(4, P4Mat.SOLID);
                static final P4Blk LAD = new P4Lad(5, P4Mat.SOLID);
                static final P4Blk BAD_LAD = new P4BadLad(6, P4Mat.SOLID);
                final int id;
                final P4Mat mat;
                P4Blk(int id, P4Mat mat) {
                    if (TBL[id] != null) throw new IllegalArgumentException();
                    TBL[id] = this;
                    this.id = id;
                    this.mat = mat;
                }
                boolean canPlaceOnSide(P4Wld w, int x, int y, int z, int s) {
                    return canPlace(w, x, y, z);
                }
                boolean canPlace(P4Wld w, int x, int y, int z) {
                    int b = w.getId(x, y, z);
                    return b == 0 || TBL[b].mat.isGc();
                }
                void onAdded(P4Wld w, int x, int y, int z) { }
                void onPlaced(P4Wld w, int x, int y, int z, int s) { }
            }
            class P4Cactus extends P4Blk {
                P4Cactus(int id, P4Mat m) { super(id, m); }
                boolean canPlace(P4Wld w, int x, int y, int z) {
                    if (!super.canPlace(w, x, y, z)) return false;
                    return w.getId(x, y - 1, z) > 0;
                }
            }
            class P4BadPlant extends P4Blk {
                P4BadPlant(int id, P4Mat m) { super(id, m); }
                boolean canPlace(P4Wld w, int x, int y, int z) {
                    if (!super.canPlace(w, x, y, z)) return false;
                    return w.getId(x, y - 1, z) > 0;
                }
            }
            class P4Lad extends P4Blk {
                P4Lad(int id, P4Mat m) { super(id, m); }
                void onPlaced(P4Wld w, int x, int y, int z, int s) {
                    int m = w.getMeta(x, y, z);
                    if ((m == 0 || s == 2) && w.getId(x, y, z + 1) > 0) m = 2;
                    w.setMeta(x, y, z, m);
                }
            }
            class P4BadLad extends P4Blk {
                P4BadLad(int id, P4Mat m) { super(id, m); }
                void onAdded(P4Wld w, int x, int y, int z) { w.setMeta(x, y, z, 3); }
                void onPlaced(P4Wld w, int x, int y, int z, int s) {
                    int m = w.getMeta(x, y, z);
                    if ((m == 0 || s == 2) && w.getId(x, y, z + 1) > 0) m = 2;
                    w.setMeta(x, y, z, m);
                }
            }
            class P4BlkDup {
                static final P4BlkDup[] TBL = new P4BlkDup[8];
                static final P4BlkDup A = new P4BlkDup(1);
                static final P4BlkDup B = new P4BlkDup(1);
                final int id;
                P4BlkDup(int id) {
                    if (TBL[id] != null) throw new IllegalArgumentException();
                    TBL[id] = this;
                    this.id = id;
                }
            }
            class P4ItemBlk {
                int bid;
                P4ItemBlk(int raw) { this.bid = raw + 256; }
                int metaOf(int d) { return 0; }
                void use(P4Wld w, int x, int y, int z, int s) {
                    if (w.canPlaceAt(this.bid, x, y, z, false, s)) {
                        if (w.setBlkMeta(x, y, z, this.bid, this.metaOf(s))) {
                            P4Blk.TBL[this.bid].onPlaced(w, x, y, z, s);
                        }
                    }
                }
            }
            class P4Wld {
                int k;
                P4Wld(int k) { this.k = k; }
                int getId(int x, int y, int z) { return (x + y + z + k) & 7; }
                int getMeta(int x, int y, int z) { return (x + k) & 3; }
                boolean isAir(int x, int y, int z) { return getId(x, y, z) == 0; }
                void setMeta(int x, int y, int z, int m) { this.k ^= m; }
                boolean setBlkMeta(int x, int y, int z, int id, int m) {
                    P4Blk.TBL[id].onAdded(this, x, y, z);
                    return id > 0;
                }
                boolean canPlaceAt(int bid, int x, int y, int z, boolean ig, int s) {
                    int cur = getId(x, y, z);
                    P4Blk b = P4Blk.TBL[cur];
                    P4Blk nb = P4Blk.TBL[bid];
                    if (b == P4Blk.WATER) b = null;
                    return bid > 0 && b == null && nb.canPlaceOnSide(this, x, y, z, s);
                }
                boolean livePlaceAt(int bid, int x, int y, int z, boolean ig, int s) {
                    return bid > 0 && x > y;
                }
            }
            class P4Mush {
                void deadTick(P4Wld w, int x, int y, int z, Random r) {
                    int x1 = x + r.nextInt(3);
                    int y1 = y + r.nextInt(2);
                    int z1 = z + r.nextInt(3);
                    if (w.isAir(x1, y1, z1)) {
                        x += r.nextInt(3) - 1;
                        if (w.isAir(x1, y1, z1)) w.setMeta(x1, y1, z1, 1);
                    }
                }
                void liveTick(P4Wld w, int x, int y, int z, Random r) {
                    int x1 = x + r.nextInt(3);
                    int y1 = y + r.nextInt(2);
                    int z1 = z + r.nextInt(3);
                    if (w.isAir(x1, y1, z1)) {
                        x1 += r.nextInt(3) - 1;
                        if (w.isAir(x1, y1, z1)) w.setMeta(x1, y1, z1, 1);
                    }
                }
            }
            """;
}
