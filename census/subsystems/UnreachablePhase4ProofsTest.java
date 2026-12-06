import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase-4 mechanical dead-code
 * proofs (part 1: bool implication, caller field LB, float-mod upper, brightness/max-loop,
 * interproc arg range + dom-field-eq, all-overrides-pos, and table-quotient-pos).
 */
final class UnreachablePhase4ProofsTest {
    private UnreachablePhase4ProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase4-a", "P4AMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. Boolean field implication (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Flags#deadImpl()I", "P4Flags#g:Z=>P4Flags#f:Z");
        UnreachableNewRulesTest.assertNone(f, "P4Flags#liveImpl()I");

        // 2. Caller-guarded int-field lower bound (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Path#deadNext()I", "P4Path#idx:I>=2");
        UnreachableNewRulesTest.assertNone(f, "P4Path#liveNext()I");

        // 3. Float-modulo upper bound (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Sky#deadAngle(JF)F", "arg<=1.0F");
        UnreachableNewRulesTest.assertNone(f, "P4Sky#liveAngle(JF)F");

        // 4. Non-neg float table vs zero float field & max-loop floor (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Ent#deadGlow()F", "P4Ent#minB:F=0.0F");
        UnreachableNewRulesTest.assertNone(f, "P4Ent#liveGlow()F");
        UnreachableNewRulesTest.assertBranch(f, "P4Mob#deadWander(LP4World;)I", "score(III)F>-99999.0");
        UnreachableNewRulesTest.assertNone(f, "P4Mob#liveWander(LP4World;)I");

        // 5. Interproc arg range + dom-field-eq (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Sched#schedule(IIIII)I", "[1,96]");
        UnreachableNewRulesTest.assertBranch(f, "P4Sched#deadPoll(I)I", "P4Entry#id:Iin[1,96]");
        UnreachableNewRulesTest.assertNone(f, "P4Sched#liveSchedule(I)I");

        // 6. All-overrides positive int return & table-quotient-pos (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Hit#deadAttack(LP4Src;)I", "dmg>=1");
        UnreachableNewRulesTest.assertNone(f, "P4Hit#liveAttack(LP4Src;)I");
        UnreachableNewRulesTest.assertBranch(f, "P4Burn#deadTick(LP4World;)I", "(5+40)/(15+30)>=1");
        UnreachableNewRulesTest.assertNone(f, "P4Burn#liveTick(LP4World;)I");

        UnreachablePhase4OpsTest.run(temp);
        UnreachablePhase4PlusTest.run(temp);
        UnreachablePhase4BoundsTest.run(temp);
    }

    private static final String SOURCE = """
            public class P4AMain {
                public static void main(String[] args) {
                    int n = args.length;
                    P4Flags fl = new P4Flags();
                    fl.toggle(n > 0);
                    System.out.println(fl.deadImpl() + fl.liveImpl());
                    P4Path p = new P4Path(n);
                    int s = 0;
                    if (p.idx > 1) s = p.deadNext();
                    s += p.liveNext();
                    P4Sky sky = new P4Sky();
                    System.out.println(s + sky.deadAngle(n, 1.0f) + sky.liveAngle(n, n * 0.5f));
                    P4World w = new P4World(n);
                    P4Ent ent = new P4Ent(w, n * 0.1f);
                    P4Mob mob = new P4Mob(w);
                    System.out.println(ent.deadGlow() + ent.liveGlow()
                            + mob.deadWander(w) + mob.liveWander(w));
                    P4Sched sc = new P4Sched();
                    P4Block b1 = new P4Block(1), b2 = new P4Block(96);
                    System.out.println(sc.schedule(n, n, n, b1.id, n)
                            + sc.schedule(n, n, n, b2.id, n)
                            + sc.deadPoll(n) + sc.liveSchedule(n - 5));
                    P4Src src = n > 0 ? new P4SrcA(n) : new P4SrcB(new P4Mob(w), n);
                    P4Hit hit = new P4Hit();
                    System.out.println(hit.deadAttack(src) + hit.liveAttack(src));
                    P4Burn bn = new P4Burn();
                    bn.init();
                    System.out.println(bn.deadTick(w) + bn.liveTick(w));
                }
            }
            class P4Flags {
                boolean f, g, h;
                void toggle(boolean on) {
                    if (on) { this.f = true; this.h = true; }
                    if (this.f) { this.g = true; }
                    if (!on) { this.f = false; this.g = false; }
                }
                int deadImpl() { if (this.f || this.g) return 1; return 2; }
                int liveImpl() { if (this.f || this.h) return 1; return 2; }
            }
            class P4Path {
                int idx;
                P4Path(int n) { this.idx = n; }
                int deadNext() { if (this.idx > 0) return 2; return 1; }
                int liveNext() { if (this.idx > 0) return 2; return 1; }
            }
            class P4Sky {
                float deadAngle(long t, float pt) {
                    int r = (int) (t % 24000L);
                    float f = ((float) r + pt) / 24000.0f - 0.25f;
                    if (f < 0.0f) f += 1.0f;
                    if (f > 1.0f) f -= 1.0f;
                    return f;
                }
                float liveAngle(long t, float pt) {
                    int r = (int) (t % 24000L);
                    float f = ((float) r + pt) / 24000.0f - 0.25f;
                    if (f < 0.0f) f += 1.0f;
                    if (f > 1.0f) f -= 1.0f;
                    return f;
                }
            }
            class P4World {
                float[] tbl = new float[16];
                int k;
                P4World(int n) {
                    this.k = n;
                    for (int i = 0; i < 16; i++) {
                        float u = 1.0f - (float) i / 15.0f;
                        tbl[i] = (1.0f - u) / (u * 3.0f + 1.0f);
                    }
                }
                float bright(int i) { return tbl[i & 15]; }
                int skyLight() { return this.k & 15; }
            }
            class P4Ent {
                P4World w;
                float minB = 0.0f;
                float varyB;
                P4Ent(P4World w, float v) { this.w = w; this.varyB = v; }
                float deadGlow() {
                    float f = w.bright(3);
                    if (f < this.minB) f = this.minB;
                    return f;
                }
                float liveGlow() {
                    float f = w.bright(3);
                    if (f < this.varyB) f = this.varyB;
                    return f;
                }
            }
            class P4Mob {
                P4World w;
                int sz;
                P4Mob(P4World w) { this.w = w; this.sz = 1; }
                int getSize() { return this.sz; }
                float score(int x, int y, int z) { return w.bright(x) - 0.5f; }
                float badScore(int x) { return -x * 100000.0f; }
                int deadWander(P4World w) {
                    boolean found = false;
                    float best = -99999.0f;
                    for (int i = 0; i < 10; i++) {
                        float s = this.score(i, 0, 0);
                        if (s > best) { best = s; found = true; }
                    }
                    if (found) return 1;
                    return 0;
                }
                int liveWander(P4World w) {
                    boolean found = false;
                    float best = -99999.0f;
                    for (int i = 0; i < 10; i++) {
                        float s = this.badScore(i + 2);
                        if (s > best) { best = s; found = true; }
                    }
                    if (found) return 1;
                    return 0;
                }
            }
            class P4Block {
                final int id;
                P4Block(int id) { this.id = id; }
            }
            class P4Entry {
                int id;
                P4Entry(int a, int b, int c, int id) { this.id = id; }
            }
            class P4Sched {
                P4Entry cur;
                int schedule(int a, int b, int c, int id, int d) {
                    this.cur = new P4Entry(a, b, c, id);
                    if (id > 0) return id + d;
                    return 0;
                }
                int deadPoll(int v) {
                    P4Entry e = this.cur;
                    if (v == e.id && v > 0) return v;
                    return 0;
                }
                int liveSchedule(int id) {
                    if (id > 0) return id;
                    return 0;
                }
            }
            class P4Src {
                int dyn;
                P4Src(int n) { this.dyn = n - 1; }
                int dmg() { return 1; }
                int badDmg() { return this.dyn; }
            }
            class P4SrcA extends P4Src { P4SrcA(int n) { super(n); } int dmg() { return 4; } }
            class P4SrcB extends P4Src {
                int v;
                P4SrcB(P4Mob m, int n) { super(n); this.v = 1 + m.getSize() * 2; }
                int dmg() { return this.v; }
            }
            class P4Hit {
                int deadAttack(P4Src s) { int d = s.dmg(); if (d <= 0) return 0; return d; }
                int liveAttack(P4Src s) { int d = s.badDmg(); if (d <= 0) return 0; return d; }
            }
            class P4Burn {
                int[] rate = new int[16];
                int[] bad = new int[16];
                void reg(int i, int r) { this.rate[i] = r; }
                void init() { reg(1, 5); reg(2, 30); this.bad[1] = 1; }
                int maxRate(int x) { return this.rate[x & 15]; }
                int maxBad(int x) { return this.bad[x & 15]; }
                int deadTick(P4World w) {
                    int z = w.skyLight();
                    int x = this.maxRate(z);
                    if (x > 0) {
                        int q = (x + 40) / (z + 30);
                        if (q > 0) return q;
                    }
                    return 0;
                }
                int liveTick(P4World w) {
                    int z = w.skyLight();
                    int x = this.maxBad(z);
                    if (x > 0) {
                        int q = (x + 40) / (z + 30);
                        if (q > 0) return q;
                    }
                    return 0;
                }
            }
            """;
}
