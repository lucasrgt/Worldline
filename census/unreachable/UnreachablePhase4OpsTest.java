import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase-4 mechanical dead-code
 * proofs (part 2: single-chunk subbox, duplicate map contains, callee postcondition, two-pass
 * column invariant, dom-meta-gt0, caller-neg-bool, derefed-list-elem, fresh-or-cleared arg,
 * tick-table narrowing, and forAll-to-forEach).
 */
final class UnreachablePhase4OpsTest {
    private UnreachablePhase4OpsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase4-b", "P4BMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 7. Single-chunk subbox & duplicate dominating map-contains (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Chunk#deadSlice(IIIIII)[B", "xz>=0");
        UnreachableNewRulesTest.assertBranch(f, "P4Chunk#deadSlice(IIIIII)[B", "xz<=16");
        UnreachableNewRulesTest.assertNone(f, "P4Chunk#liveSlice(IIIIII)[B");
        UnreachableNewRulesTest.assertBranch(f, "P4Map#deadLoad(II)I", "P4Map#has(II)Z");
        UnreachableNewRulesTest.assertNone(f, "P4Map#liveLoad(II)I");

        // 8. Callee postcondition, two-pass column, dom-meta-gt0, caller-neg-bool (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Post#deadSnow(LP4Grid;III)I", ":id!=0");
        UnreachableNewRulesTest.assertBranch(f, "P4Post#deadSnow(LP4Grid;III)I", "P4Ice.solid()Z=0");
        UnreachableNewRulesTest.assertBranch(f, "P4Post#deadSnow(LP4Grid;III)I", ":blocks()Z");
        UnreachableNewRulesTest.assertNone(f, "P4Post#liveSnow(LP4Grid;III)I");
        UnreachableNewRulesTest.assertBranch(f, "P4Tree#deadGen(LP4Grid;III)Z", "0|P4Reg#LEAVES");
        UnreachableNewRulesTest.assertNone(f, "P4Tree#liveGen(LP4Grid;III)Z");
        UnreachableNewRulesTest.assertBranch(f, "P4Fluid#deadFlow(LP4Grid;III)I", "meta(III)I>0");
        UnreachableNewRulesTest.assertNone(f, "P4Fluid#liveFlow(LP4Grid;III)I");
        UnreachableNewRulesTest.assertBranch(f, "P4Sleep#deadBed()I", "P4Dim#nether:Z=false");
        UnreachableNewRulesTest.assertNone(f, "P4Sleep#liveBed()I");

        // 9. Derefed list elem, fresh-or-cleared arg, tick-table narrowing, forAll-to-forEach
        UnreachableNewRulesTest.assertBranch(f, "P4Sink#deadRecv(LP4Tile;)V", "arg0!=null");
        UnreachableNewRulesTest.assertNone(f, "P4Sink#liveRecv(LP4Tile;)V");
        UnreachableNewRulesTest.assertBranch(f, "P4TileW#deadSet(LP4Tile;)I", "P4Tile#dead:Z=false");
        UnreachableNewRulesTest.assertNone(f, "P4TileW#liveSet(LP4Tile;)I");
        UnreachableNewRulesTest.assertBranch(f, "P4TickB#tick(LP4Grid;IIILjava/util/Random;)V",
                "P4Reg#LIT:LP4Base;");
        UnreachableNewRulesTest.assertBranch(f, "P4FluidB#tick(LP4Grid;IIILjava/util/Random;)V",
                "P4Reg#LAVA:LP4Base;:P4Mat#LAVA:LP4Mat;");
        UnreachableNewRulesTest.assertBranch(f, "P4Wake#deadWake()V", "P4Wake#ps:Ljava/util/List;:P4Pl#asleep:Z");
        UnreachableNewRulesTest.assertNone(f, "P4Wake#liveWake()V");
    }

    private static final String SOURCE = """
            import java.util.*;
            public class P4BMain {
                public static void main(String[] args) {
                    int n = args.length;
                    P4Chunk ch = new P4Chunk();
                    new P4Pkt(n * 16, 0, n * 16, 16, 128, 16, ch);
                    System.out.println(ch.liveSlice(n, 0, n, 20, 128, 20).length);
                    P4Map mp = new P4Map();
                    System.out.println(mp.deadLoad(n, n) + mp.liveLoad(n, n));
                    P4Grid g = new P4Grid(n);
                    P4Post post = new P4Post();
                    System.out.println(post.deadSnow(g, n, 64, n) + post.liveSnow(g, n, 64, n));
                    P4Tree tr = new P4Tree();
                    System.out.println(tr.deadGen(g, n, 64, n) + "" + tr.liveGen(g, n, 64, n));
                    P4Fluid fl = new P4Fluid();
                    System.out.println(fl.deadFlow(g, n, 64, n) + fl.liveFlow(g, n, 64, n));
                    P4Sleep sl = new P4Sleep(new P4WorldDim(n > 0 ? new P4Dim() : new P4NetherDim()));
                    System.out.println(sl.trySleep() + sl.liveBed());
                    P4Sink sk = new P4Sink();
                    List ts = sk.fetch(n);
                    for (int i = 0; i < ts.size(); i++) sk.deadRecv((P4Tile) ts.get(i));
                    sk.liveRecv(n > 0 ? new P4Tile() : null);
                    P4TileW tw = new P4TileW();
                    P4Tile reuse = new P4Tile();
                    reuse.dead = true;
                    reuse.clear();
                    System.out.println(tw.deadSet(new P4Tile()) + tw.deadSet(reuse)
                            + tw.liveSet(new P4Tile()) + tw.liveSet(reuse));
                    Random rnd = new Random(1L);
                    P4Reg.LIT.tick(g, n, 64, n, rnd);
                    P4Reg.LAVA.tick(g, n, 64, n, rnd);
                    P4Wake wk = new P4Wake(n > 0);
                    wk.step();
                    wk.liveWake();
                }
            }
            class P4Chunk {
                byte[] deadSlice(int x, int y, int z, int sx, int sy, int sz) {
                    int c = x >> 4, a = x - c * 16, b = x + sx - c * 16;
                    if (a < 0) a = 0;
                    if (b > 16) b = 16;
                    return new byte[b - a + y + z + sy + sz];
                }
                byte[] liveSlice(int x, int y, int z, int sx, int sy, int sz) {
                    int c = x >> 4, a = x - c * 16, b = x + sx - c * 16;
                    if (a < 0) a = 0;
                    if (b > 16) b = 16;
                    return new byte[b - a];
                }
            }
            class P4Pkt {
                byte[] data;
                P4Pkt(int x, int y, int z, int sx, int sy, int sz, P4Chunk ch) {
                    this.data = ch.deadSlice(x, y, z, sx, sy, sz);
                }
            }
            class P4Map {
                Map m = new HashMap();
                static int key(int a, int b) { return a * 31 + b; }
                boolean has(int a, int b) { return m.containsKey(Integer.valueOf(key(a, b))); }
                void add(int a, int b) { m.put(Integer.valueOf(key(a, b)), Integer.valueOf(1)); }
                void drop(int a, int b) { m.remove(Integer.valueOf(key(a, b))); }
                int deadLoad(int a, int b) {
                    int r = 0;
                    if (has(a - 1, b)) { add(a, b); if (has(a - 1, b)) r = 1; }
                    return r;
                }
                int liveLoad(int a, int b) {
                    int r = 0;
                    if (has(a - 1, b)) { drop(a - 1, b); if (has(a - 1, b)) r = 1; }
                    return r;
                }
            }
            class P4Mat {
                static final P4Mat WATER = new P4Mat(false);
                static final P4Mat LAVA = new P4Mat(true);
                boolean blk;
                P4Mat(boolean b) { this.blk = b; }
                boolean blocks() { return this.blk; }
            }
            class P4Base {
                static final P4Base[] ALL = new P4Base[16];
                int id;
                P4Mat mat;
                P4Base(int id, P4Mat m) { this.id = id; this.mat = m; ALL[id] = this; }
                P4Base setTick(boolean b) { return this; }
                boolean solid() { return true; }
                boolean canPlace(P4Grid g, int x, int y, int z) { return true; }
                void tick(P4Grid g, int x, int y, int z, Random r) { }
            }
            class P4Snow extends P4Base {
                P4Snow(int id) { super(id, P4Mat.WATER); }
                boolean canPlace(P4Grid g, int x, int y, int z) {
                    int b = g.id(x, y - 1, z);
                    if (b == 0 || !P4Base.ALL[b].solid()) return false;
                    return P4Base.ALL[b].mat.blocks();
                }
            }
            class P4Ice extends P4Base {
                P4Ice(int id) { super(id, P4Mat.WATER); }
                boolean solid() { return false; }
            }
            class P4TickB extends P4Base {
                P4TickB(int id, boolean t) { super(id, P4Mat.WATER); if (t) this.setTick(true); }
                void tick(P4Grid g, int x, int y, int z, Random r) {
                    if (this.id == P4Reg.LIT.id) g.set(x, y, z, 1);
                }
            }
            class P4FluidB extends P4Base {
                P4FluidB(int id, P4Mat m) {
                    super(id, m);
                    if (m == P4Mat.LAVA) this.setTick(true);
                }
                void tick(P4Grid g, int x, int y, int z, Random r) {
                    if (this.mat == P4Mat.LAVA) g.set(x, y, z, 2);
                }
            }
            class P4Reg {
                static final P4Base SNOW = new P4Snow(1);
                static final P4Base ICE = new P4Ice(2);
                static final P4Base LEAVES = new P4Base(3, P4Mat.WATER);
                static final P4Base UNLIT = new P4TickB(4, false);
                static final P4Base LIT = new P4TickB(5, true);
                static final P4Base WATER = new P4FluidB(6, P4Mat.WATER);
                static final P4Base LAVA = new P4FluidB(7, P4Mat.LAVA);
            }
            class P4Grid {
                int v;
                P4Grid(int v) { this.v = v; }
                int id(int x, int y, int z) { return (x + y + z + v) & 7; }
                int meta(int x, int y, int z) { return (x + y + z + v) & 7; }
                void set(int x, int y, int z, int id) { this.v ^= id; }
            }
            class P4Post {
                int deadSnow(P4Grid g, int x, int y, int z) {
                    int b = g.id(x, y - 1, z);
                    if (P4Reg.SNOW.canPlace(g, x, y, z) && b != 0 && b != P4Reg.ICE.id
                            && P4Base.ALL[b].mat.blocks()) return 1;
                    return 0;
                }
                int liveSnow(P4Grid g, int x, int y, int z) {
                    int b = g.id(x, y - 1, z);
                    if (b != 0 && b != P4Reg.ICE.id) return 1;
                    return 0;
                }
            }
            class P4Tree {
                boolean deadGen(P4Grid g, int x, int y, int z) {
                    for (int dy = 0; dy < 4; dy++) {
                        int b = g.id(x, y + dy, z);
                        if (b != 0 && b != P4Reg.LEAVES.id) return false;
                    }
                    g.set(x, y - 1, z, P4Reg.SNOW.id);
                    for (int dy = 0; dy < 4; dy++) {
                        int b = g.id(x, y + dy, z);
                        if (b == 0 || b == P4Reg.LEAVES.id) g.set(x, y + dy, z, P4Reg.LEAVES.id);
                    }
                    return true;
                }
                boolean liveGen(P4Grid g, int x, int y, int z) {
                    for (int dy = 0; dy < 4; dy++) {
                        int b = g.id(x, y + dy, z);
                        if (b == 0 || b == P4Reg.LEAVES.id) g.set(x, y + dy, z, P4Reg.LEAVES.id);
                    }
                    return true;
                }
            }
            class P4Fluid {
                int wrap(P4Grid g, int x, int y, int z) {
                    return g.id(x, y, z) == 0 ? -1 : g.meta(x, y, z);
                }
                int deadFlow(P4Grid g, int x, int y, int z) {
                    int d = this.wrap(g, x, y, z);
                    if (d > 0 && g.meta(x, y, z) == 0) return 1;
                    return 0;
                }
                int liveFlow(P4Grid g, int x, int y, int z) {
                    int d = this.wrap(g, x, y, z);
                    g.set(x, y, z, 0);
                    if (d > 0 && g.meta(x, y, z) == 0) return 1;
                    return 0;
                }
            }
            class P4Dim { boolean nether = false; boolean canSleep() { return true; } }
            class P4NetherDim extends P4Dim {
                P4NetherDim() { this.nether = true; }
                boolean canSleep() { return false; }
            }
            class P4WorldDim { P4Dim d; P4WorldDim(P4Dim d) { this.d = d; } }
            class P4Sleep {
                P4WorldDim w;
                P4Sleep(P4WorldDim w) { this.w = w; }
                int trySleep() { if (!this.w.d.canSleep()) return 0; return deadBed(); }
                int deadBed() { if (this.w.d.nether) return 1; return 2; }
                int liveBed() { if (this.w.d.nether) return 1; return 2; }
            }
            class P4Tile {
                boolean dead;
                boolean isDead() { return this.dead; }
                void clear() { this.dead = false; }
            }
            class P4Sink {
                List fetch(int n) {
                    List out = new ArrayList();
                    P4Tile t = new P4Tile();
                    if (!t.isDead()) out.add(t);
                    return out;
                }
                void deadRecv(P4Tile t) { if (t != null) t.clear(); }
                void liveRecv(P4Tile t) { if (t != null) t.clear(); }
            }
            class P4TileW {
                int deadSet(P4Tile t) { if (t.isDead()) return 0; return 1; }
                int liveSet(P4Tile t) { if (t.isDead()) return 0; return 1; }
            }
            class P4Pl {
                boolean asleep;
                P4Pl(boolean a) { this.asleep = a; }
                boolean isAsleep() { return this.asleep; }
                boolean deepAsleep() { return this.asleep; }
            }
            class P4Wake {
                List ps = new ArrayList();
                P4Wake(boolean a) { ps.add(new P4Pl(a)); }
                boolean allAsleep() {
                    for (int i = 0; i < ps.size(); i++) {
                        if (!((P4Pl) ps.get(i)).deepAsleep()) return false;
                    }
                    return true;
                }
                void step() { if (allAsleep()) deadWake(); }
                void deadWake() {
                    for (int i = 0; i < ps.size(); i++) {
                        P4Pl p = (P4Pl) ps.get(i);
                        if (p.isAsleep()) p.asleep = false;
                    }
                }
                void liveWake() {
                    for (int i = 0; i < ps.size(); i++) {
                        P4Pl p = (P4Pl) ps.get(i);
                        if (p.isAsleep()) p.asleep = false;
                    }
                }
            }
            """;
}
