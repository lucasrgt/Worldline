import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase 3 mechanical dead-code
 * proofs: caller-clamped loop-var args, caller-fixed bool fields (pre-store &amp; getter guard),
 * dominated meta-bitmask &amp; sibling block checks, post-subtract-positive and drained-after-call
 * container proofs, float loop upper-minus-positive guards, and owner-type-keyed paired-setter
 * reference-field narrowing.
 */
final class UnreachablePhase3ProofsTest {
    private UnreachablePhase3ProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase3-rules", "Phase3Main.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. Caller-clamped field-bounded loop-var arg (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "ClampSink#setDead(I)I", "arg0in[0,127]");
        UnreachableNewRulesTest.assertNone(f, "ClampSink#setLive(I)I");

        // 2. Caller-fixed bool field via pre-invoke store & dominating getter guard (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "FlagHost#deadStore()I", "FlagHost#busy:Z=1");
        UnreachableNewRulesTest.assertNone(f, "FlagHost#liveStore()I");
        UnreachableNewRulesTest.assertBranch(f, "FlagHost#deadGetter()I", "FlagHost#snow:Z=0");
        UnreachableNewRulesTest.assertNone(f, "FlagHost#liveGetter()I");

        // 3. Dominated meta bitmask & sibling block check (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "GateBlock#deadOpen(LP3World;IIIZ)V", "&8==0");
        UnreachableNewRulesTest.assertBranch(f, "GateBlock#deadOpen(LP3World;IIIZ)V", "==GateBlock#id:I");
        UnreachableNewRulesTest.assertNone(f, "GateBlock#liveOpen(LP3World;IIIZ)I");

        // 4. Post-subtract-positive & drained-after-call container loops (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "P3Crate#splitDead(II)LP3Stack;", "P3Stack#cnt:I>0");
        UnreachableNewRulesTest.assertNone(f, "P3Crate#splitLive(II)LP3Stack;");
        UnreachableNewRulesTest.assertBranch(f, "P3Crate#breakDead()I", "P3Crate#drain()V:P3Stack#cnt:I<=0");
        UnreachableNewRulesTest.assertNone(f, "P3Crate#breakLive()I");

        // 5. Float loop upper-minus-positive guard (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "FluidProbe#deadCheck(LP3World;II)I", "hi>=y+1-");
        UnreachableNewRulesTest.assertNone(f, "FluidProbe#liveCheck(LP3World;II)I");

        // 6. Owner-type-keyed paired-setter ref-field narrowing (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "P3Player#deadUnride()I", "P3Ent#rider:LP3Ent;@null");
        UnreachableNewRulesTest.assertBranch(f, "P3World#deadLogoff(LP3Ent;)I", "P3Ent#rider:LP3Ent;@null");
        UnreachableNewRulesTest.assertBranch(f, "P3Boat#deadInteract(LP3Player;)I", "P3Ent#rider:LP3Ent;<:P3Player");
        UnreachableNewRulesTest.assertNone(f, "P3Cart#liveInteract(LP3Player;)I");
    }

    private static final String SOURCE = """
            public class Phase3Main {
                public static void main(String[] args) {
                    int n = args.length;
                    ClampBox cb = new ClampBox(n - 5, n + 200);
                    ClampSink sink = new ClampSink();
                    cb.run(sink, n);
                    FlagCaller fc = new FlagCaller(new FlagHost(n > 0));
                    System.out.println(fc.callAll(n));
                    P3World w = new P3World(n);
                    GateBlock gb = new GateBlock(64);
                    gb.neighbor(w, n, n, n, n > 0);
                    System.out.println(gb.acc + gb.liveOpen(w, n, n, n, n > 0));
                    P3Crate c = new P3Crate(n);
                    System.out.println(c.splitDead(0, 1) + "" + c.splitLive(0, 1)
                            + c.breakDead() + c.breakLive());
                    System.out.println(FluidProbe.deadCheck(w, n, n + 2)
                            + FluidProbe.liveCheck(w, n, n + 2));
                    P3Player pl = new P3Player();
                    P3Boat boat = new P3Boat();
                    P3Cart cart = new P3Cart();
                    P3Mob mob = new P3Mob();
                    P3Mob sp = new P3Spider();
                    P3Ent any = n > 0 ? mob : pl;
                    System.out.println(boat.deadInteract(pl) + cart.liveInteract(pl)
                            + cart.collide(any) + pl.deadUnride() + w.deadLogoff(pl)
                            + P3Spawner.init(n > 0 ? sp : mob));
                }
            }
            class ClampBox {
                int lo, hi;
                ClampBox(int a, int b) { this.lo = a; this.hi = b; }
                void run(ClampSink s, int n) {
                    if (this.lo < 0) this.lo = 0;
                    if (this.hi >= 128) this.hi = 127;
                    for (int y = this.lo; y <= this.hi; y++) s.setDead(y);
                    s.setLive(n - 10);
                }
            }
            class ClampSink {
                int acc;
                int setDead(int y) {
                    if (y < 0) return 0;
                    if (y >= 128) return 0;
                    acc += y;
                    return acc;
                }
                int setLive(int y) {
                    if (y < 0) return 0;
                    return y;
                }
            }
            class FlagHost {
                boolean busy, snow;
                FlagHost(boolean s) { this.snow = s; }
                boolean isSnow() { return this.snow; }
                int deadStore() { if (this.busy) return 1; return 2; }
                int liveStore() { if (this.busy) return 1; return 2; }
                int deadGetter() { return this.snow ? 0 : 1; }
                int liveGetter() { return this.snow ? 0 : 1; }
                void noop() { }
            }
            class FlagCaller {
                FlagHost h;
                FlagCaller(FlagHost h) { this.h = h; }
                int callAll(int n) {
                    int r = 0;
                    this.h.busy = true;
                    this.h.noop();
                    r += this.h.deadStore();
                    this.h.busy = false;
                    if (n > 0) this.h.busy = true;
                    r += this.h.liveStore();
                    FlagHost f = this.h;
                    r += callSnow(f);
                    r += f.liveGetter();
                    return r + n;
                }
                int callSnow(FlagHost f) {
                    if (f.isSnow()) return 0;
                    return f.deadGetter();
                }
            }
            class P3World {
                int seed;
                P3World(int s) { this.seed = s; }
                int getId(int x, int y, int z) { return (x + y + z + seed) & 127; }
                int getMeta(int x, int y, int z) { return (x + y + z + seed) & 15; }
                int deadLogoff(P3Ent e) {
                    if (e.rider != null) e.rider.mount(null);
                    if (e.mount != null) e.mount(null);
                    return 1;
                }
            }
            class GateBlock {
                int id, acc;
                GateBlock(int id) { this.id = id; }
                void neighbor(P3World w, int x, int y, int z, boolean on) {
                    int m = w.getMeta(x, y, z);
                    if ((m & 8) != 0) {
                        this.acc++;
                    } else {
                        boolean bad = false;
                        if (w.getId(x, y + 1, z) != this.id) {
                            this.acc--;
                            bad = true;
                        }
                        if (bad) {
                            this.acc--;
                        } else {
                            deadOpen(w, x, y, z, on);
                        }
                    }
                }
                void deadOpen(P3World w, int x, int y, int z, boolean on) {
                    int m = w.getMeta(x, y, z);
                    if ((m & 8) != 0) {
                        if (w.getId(x, y - 1, z) == this.id) deadOpen(w, x, y - 1, z, on);
                        return;
                    }
                    this.acc += on ? 1 : 0;
                    if (w.getId(x, y + 1, z) == this.id) this.acc += 2;
                }
                int liveOpen(P3World w, int x, int y, int z, boolean on) {
                    int m = w.getMeta(x, y, z);
                    if ((m & 8) != 0) return 0;
                    return on ? 1 : 2;
                }
            }
            class P3Stack {
                int cnt;
                P3Stack(int c) { this.cnt = c; }
                P3Stack take(int n) { this.cnt -= n; return new P3Stack(n); }
            }
            class P3Crate {
                P3Stack[] arr = new P3Stack[2];
                P3Crate(int n) { arr[0] = new P3Stack(n + 2); arr[1] = new P3Stack(n + 1); }
                int size() { return arr.length; }
                P3Stack get(int i) { return arr[i]; }
                P3Stack splitDead(int i, int n) {
                    if (arr[i] != null) {
                        if (arr[i].cnt <= n) { P3Stack s = arr[i]; arr[i] = null; return s; }
                        P3Stack s = arr[i].take(n);
                        if (arr[i].cnt == 0) arr[i] = null;
                        return s;
                    }
                    return null;
                }
                P3Stack splitLive(int i, int n) {
                    if (arr[i] != null) {
                        if (arr[i].cnt < n) { P3Stack s = arr[i]; arr[i] = null; return s; }
                        P3Stack s = arr[i].take(n);
                        if (arr[i].cnt == 0) arr[i] = null;
                        return s;
                    }
                    return null;
                }
                void drain() {
                    for (int i = 0; i < size(); i++) {
                        P3Stack s = get(i);
                        if (s != null) {
                            while (s.cnt > 0) s.cnt -= 1;
                        }
                    }
                }
                int breakDead() {
                    drain();
                    int sum = 0;
                    for (int i = 0; i < size(); i++) {
                        P3Stack s = get(i);
                        if (s != null) {
                            while (s.cnt > 0) { s.cnt -= 1; sum++; }
                        }
                    }
                    return sum;
                }
                int breakLive() {
                    int sum = 0;
                    for (int i = 0; i < size(); i++) {
                        P3Stack s = get(i);
                        if (s != null) {
                            while (s.cnt > 0) { s.cnt -= 1; sum++; }
                        }
                    }
                    return sum;
                }
            }
            class FluidProbe {
                static float height(int m) {
                    if (m >= 8) m = 0;
                    return (float) (m + 1) / 9.0F;
                }
                static int deadCheck(P3World w, int lo, int hi) {
                    int hits = 0;
                    for (int y = lo; y < hi; y++) {
                        double top = (double) ((float) (y + 1) - height(w.getMeta(y, y, y)));
                        if ((double) hi >= top) hits++;
                    }
                    return hits;
                }
                static int liveCheck(P3World w, int lo, int hi) {
                    int hits = 0;
                    for (int y = lo; y <= hi; y++) {
                        double top = (double) ((float) (y + 1) - height(w.getMeta(y, y, y)));
                        if ((double) hi >= top) hits++;
                    }
                    return hits;
                }
            }
            class P3Ent {
                P3Ent rider, mount;
                void mount(P3Ent e) {
                    if (e == null) {
                        if (this.mount != null) { this.mount.rider = null; this.mount = null; }
                        return;
                    }
                    if (this.mount == e) {
                        this.mount.rider = null; this.mount = null;
                        return;
                    }
                    if (this.mount != null) this.mount.rider = null;
                    this.mount = e;
                    e.rider = this;
                }
            }
            class P3Player extends P3Ent {
                void mount(P3Ent e) { super.mount(e); }
                int deadUnride() {
                    if (this.mount != null) this.mount(this.mount);
                    if (this.rider != null) this.rider.mount(this);
                    return 1;
                }
            }
            class P3Boat extends P3Ent {
                int deadInteract(P3Player p) {
                    if (this.rider != null && this.rider instanceof P3Player && this.rider != p) return 1;
                    p.mount(this);
                    return 2;
                }
            }
            class P3Cart extends P3Ent {
                int liveInteract(P3Player p) {
                    if (this.rider != null && this.rider instanceof P3Player && this.rider != p) return 1;
                    p.mount(this);
                    return 2;
                }
                int collide(P3Ent e) { e.mount(this); return 1; }
            }
            class P3Mob extends P3Ent { }
            class P3Spider extends P3Mob { }
            class P3Spawner {
                static int init(P3Mob m) {
                    if (m instanceof P3Spider) {
                        P3Mob r = new P3Mob();
                        r.mount(m);
                        return 1;
                    }
                    return 0;
                }
            }
            """;
}
