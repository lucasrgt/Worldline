import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase-4+++ rules:
 * {@code caller-world-bounds}, {@code super-guarded-override}, {@code relight-strict-change},
 * {@code nonnull-array-valid}, {@code provider-field-zero}, and predicate-guarded virtual dispatch.
 */
final class UnreachablePhase4BoundsTest {
    private UnreachablePhase4BoundsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase4-bounds", "P4BMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. caller-world-bounds (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4BWld#seeSky(III)Z", "y>=0");
        UnreachableNewRulesTest.assertBranch(f, "P4BWld#setLgt(LP4BKind;IIII)V", "chunk-loaded");
        UnreachableNewRulesTest.assertNone(f, "P4BWld#liveSky(III)Z");

        // 2. super-guarded-override (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4BBed#dropId(I)I", "P4BBed#isHead(I)Z=false");
        UnreachableNewRulesTest.assertNone(f, "P4BOpenBed#dropId(I)I");

        // 3. relight-strict-change (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4BChk#relight(III)V", "newY!=oldY");
        UnreachableNewRulesTest.assertNone(f, "P4BChkBad#relight(III)V");

        // 4. nonnull-array-valid + provider-field-zero (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4BLoad#load(LP4BTag;LP4BChk;)V", "P4BNib#valid()Z=1");
        UnreachableNewRulesTest.assertNone(f, "P4BLoad#loadBad(LP4BNibBad;)I");
        UnreachableNewRulesTest.assertBranch(f, "P4BChk#genSky()V", "P4BProv#noSky:Z=0");
        UnreachableNewRulesTest.assertNone(f, "P4BChkBad#genSky()V");

        // 5. predicate-guarded virtual dispatch (pos & neg)
        UnreachableNewRulesTest.assertPresent(
                f, "method\tP4BPaint#addVel(DDD)V", "dead-method:rta-zero-callers");
        UnreachableNewRulesTest.assertAbsent(f, "method\tP4BMob#addVel(DDD)V");
    }

    private static final String SOURCE = """
            import java.io.DataInput;
            import java.io.IOException;
            public class P4BMain {
                public static void main(String[] args) throws Exception {
                    int n = args.length;
                    P4BWld w = new P4BWld(n);
                    w.update(P4BKind.SKY, n, n, n, n);
                    w.liveSky(n, n, n);
                    new P4BLgt(P4BKind.SKY, n, n - 2, n, n + 2, n + 130, n + 2).apply(w);
                    P4BBlk b1 = new P4BBed(), b2 = new P4BOpenBed();
                    b1.drop(n); b2.drop(n);
                    P4BProv p1 = new P4BSurf(w), p2 = new P4BHell(w);
                    p1.init(); p2.init();
                    P4BChk c = p1.makeGen().provide(n);
                    c.setBlk(n & 15, n & 127, n & 15, n & 3);
                    P4BChkBad cb = new P4BChkBad(w);
                    cb.setBlk(n & 15, n & 127, n & 15, n & 3);
                    cb.genSky();
                    P4BTag tag = new P4BTag();
                    P4BLoad.load(tag, c);
                    P4BLoad.loadBad(new P4BNibBad(n > 0 ? new byte[4] : null));
                    P4BTagBase tb = P4BTagBase.create((byte) 7);
                    tb.read(null);
                    P4BMob m1 = new P4BMob(), m2 = new P4BMob();
                    P4BEnt e = n > 0 ? m1 : new P4BPaint();
                    m2.collide(e);
                    System.out.println(m1.vx + m2.vx);
                }
            }
            enum P4BKind { SKY, BLK }
            class P4BWld {
                int k;
                P4BProv prov;
                P4BWld(int k) { this.k = k; }
                private boolean chunkExists(int cx, int cz) { return ((cx + cz + k) & 1) == 0; }
                boolean blockExists(int x, int y, int z) {
                    if (y < 0 || y >= 128) return false;
                    return chunkExists(x >> 4, z >> 4);
                }
                boolean checkRange(int x0, int y0, int z0, int x1, int y1, int z1) {
                    if (y1 < 0 || y0 >= 128) return false;
                    for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
                        for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
                            if (!chunkExists(cx, cz)) return false;
                    return true;
                }
                boolean areaExists(int x, int y, int z, int r) {
                    return checkRange(x - r, y - r, z - r, x + r, y + r, z + r);
                }
                boolean seeSky(int x, int y, int z) {
                    if (y < 0) return false;
                    if (y >= 128) return true;
                    if (!chunkExists(x >> 4, z >> 4)) return false;
                    return ((x + y + z) & 1) == 0;
                }
                boolean liveSky(int x, int y, int z) {
                    if (y < 0) return false;
                    if (y >= 128) return true;
                    if (!chunkExists(x >> 4, z >> 4)) return false;
                    return ((x + y + z) & 1) == 0;
                }
                void setLgt(P4BKind kind, int x, int y, int z, int v) {
                    if (y < 0) return;
                    if (y >= 128) return;
                    if (!chunkExists(x >> 4, z >> 4)) return;
                    k ^= v + kind.ordinal();
                }
                void update(P4BKind kind, int x, int y, int z, int v) {
                    if (!blockExists(x, y, z)) return;
                    if (seeSky(x, y, z)) k += v;
                }
            }
            class P4BLgt {
                P4BKind kind;
                int x0, y0, z0, x1, y1, z1;
                P4BLgt(P4BKind k, int x0, int y0, int z0, int x1, int y1, int z1) {
                    this.kind = k; this.x0 = x0; this.y0 = y0; this.z0 = z0;
                    this.x1 = x1; this.y1 = y1; this.z1 = z1;
                }
                void apply(P4BWld w) {
                    boolean has = false, prev = false;
                    int px = 0, pz = 0;
                    for (int x = x0; x <= x1; x++) {
                        for (int z = z0; z <= z1; z++) {
                            int cx = x >> 4, cz = z >> 4;
                            boolean ok = false;
                            if (has && cx == px && cz == pz) { ok = prev; }
                            else { ok = w.areaExists(x, 0, z, 1); prev = ok; px = cx; pz = cz; has = true; }
                            if (ok) {
                                if (this.y0 < 0) this.y0 = 0;
                                if (this.y1 >= 128) this.y1 = 127;
                                for (int y = this.y0; y <= this.y1; y++) {
                                    if (w.seeSky(x, y, z)) w.setLgt(this.kind, x, y, z, 15);
                                }
                            }
                        }
                    }
                }
            }
            class P4BBlk {
                static final int[] OP = { 0, 255, 255, 0 };
                int dropId(int meta) { return meta + 1; }
                void drop(int meta) { if (dropId(meta) > 0) OP[0] = 0; }
            }
            class P4BBed extends P4BBlk {
                static boolean isHead(int m) { return (m & 8) != 0; }
                void drop(int meta) { if (!isHead(meta)) super.drop(meta); }
                int dropId(int meta) { return isHead(meta) ? 0 : 99; }
            }
            class P4BOpenBed extends P4BBlk {
                static boolean isHead(int m) { return (m & 8) != 0; }
                void drop(int meta) { super.drop(meta); }
                int dropId(int meta) { return isHead(meta) ? 0 : 99; }
            }
            class P4BProv {
                P4BWld w; boolean noSky;
                P4BProv(P4BWld w) { this.w = w; }
                void init() { }
                P4BGen makeGen() { return new P4BGen(w); }
            }
            class P4BSurf extends P4BProv { P4BSurf(P4BWld w) { super(w); } }
            class P4BHell extends P4BProv {
                P4BHell(P4BWld w) { super(w); }
                void init() { this.noSky = true; }
                P4BGen makeGen() { return null; }
            }
            class P4BGen {
                P4BWld w; P4BGen(P4BWld w) { this.w = w; }
                P4BChk provide(int n) { P4BChk c = new P4BChk(w); c.genSky(); return c; }
            }
            class P4BChk {
                P4BWld w; byte[] b = new byte[32768]; byte[] h = new byte[256]; P4BNib sky;
                P4BChk(P4BWld w) { this.w = w; }
                void genSky() { if (!this.w.prov.noSky) h[0] = 15; }
                void setBlk(int x, int y, int z, int id) {
                    int old = h[z << 4 | x] & 255;
                    b[x << 11 | z << 7 | y] = (byte) id;
                    if (P4BBlk.OP[id & 3] != 0) { if (y >= old) relight(x, y + 1, z); }
                    else if (y == old - 1) relight(x, y, z);
                }
                private void relight(int x, int y, int z) {
                    int old = h[z << 4 | x] & 255, cur = old;
                    if (y > old) cur = y;
                    int base = x << 11 | z << 7;
                    while (cur > 0 && P4BBlk.OP[b[base + cur - 1] & 255] == 0) cur--;
                    if (cur == old) return;
                    h[z << 4 | x] = (byte) cur;
                }
            }
            class P4BChkBad {
                P4BWld w; byte[] b = new byte[32768]; byte[] h = new byte[256];
                P4BChkBad(P4BWld w) { this.w = w; }
                void genSky() { if (!this.w.prov.noSky) h[0] = 15; }
                void setBlk(int x, int y, int z, int id) { relight(x, y, z); }
                private void relight(int x, int y, int z) {
                    int old = h[z << 4 | x] & 255, cur = old;
                    if (y > old) cur = y;
                    int base = x << 11 | z << 7;
                    while (cur > 0 && P4BBlk.OP[b[base + cur - 1] & 255] == 0) cur--;
                    if (cur == old) return;
                    h[z << 4 | x] = (byte) cur;
                }
            }
            abstract class P4BTagBase {
                abstract void read(DataInput in) throws IOException;
                static P4BTagBase create(byte t) { return new P4BTagBytes(); }
            }
            class P4BTagBytes extends P4BTagBase {
                byte[] data;
                P4BTagBytes() { }
                P4BTagBytes(byte[] d) { this.data = d; }
                void read(DataInput in) throws IOException { this.data = new byte[4]; }
            }
            class P4BTag {
                P4BTagBytes tb = new P4BTagBytes(new byte[4]);
                byte[] getBytes(String k) { return k == null ? new byte[0] : tb.data; }
            }
            class P4BNib {
                final byte[] a;
                P4BNib(int sz) { this.a = new byte[sz >> 1]; }
                P4BNib(byte[] d) { this.a = d; }
                boolean valid() { return this.a != null; }
            }
            class P4BNibBad {
                final byte[] a;
                P4BNibBad(byte[] d) { this.a = d; }
                boolean valid() { return this.a != null; }
            }
            class P4BLoad {
                static void load(P4BTag t, P4BChk c) {
                    c.sky = new P4BNib(t.getBytes("s"));
                    if (!c.sky.valid()) { c.sky = new P4BNib(16); c.genSky(); }
                }
                static int loadBad(P4BNibBad n) { return n.valid() ? 1 : 0; }
            }
            class P4BEnt {
                double vx;
                boolean canPush() { return false; }
                void applyCol(P4BEnt o) { this.addVel(1.0, 0.0, 0.0); o.addVel(-1.0, 0.0, 0.0); }
                void addVel(double dx, double dy, double dz) { vx += dx + dy + dz; }
            }
            class P4BMob extends P4BEnt {
                boolean canPush() { return true; }
                void collide(P4BEnt e) { if (e.canPush()) e.applyCol(this); }
            }
            class P4BPaint extends P4BEnt {
                void addVel(double dx, double dy, double dz) { if (dx * dx + dy * dy + dz * dz > 0) vx = 1; }
            }
            """;
}
