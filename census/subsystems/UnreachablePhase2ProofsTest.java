import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase 2 mechanical dead-code
 * proofs: constant float arguments, positive-decrement non-negative guards, clamped int-field
 * ranges, closed-world narrowed reference types, receiver-correlated owner-provider fields,
 * transitive safe super-constructor initialization, and {@code dup2_x1} non-null tracking.
 */
final class UnreachablePhase2ProofsTest {
    private UnreachablePhase2ProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase2-rules", "Phase2Main.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. Constant float argument (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "FloatOps#alwaysOne(F)I", "const-call-arg:float=1.0");
        UnreachableNewRulesTest.assertNone(f, "FloatOps#mixedFloat(F)I");

        // 2. Positive-decrement non-negative guard (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "FuseBox#tickDead()I", "int-range:pos-dec>=0");
        UnreachableNewRulesTest.assertNone(f, "FuseBox#tickLive()I");

        // 3. Clamped int field range propagated to callee argument (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "SliceStore#dropDead(I)I", "call-arg-range:arg0in[0,7]");
        UnreachableNewRulesTest.assertNone(f, "SliceStore#dropLive(I)I");

        // 4. Closed-world narrowed reference types (dead/always instanceof + constrained RTA)
        UnreachableNewRulesTest.assertBranch(f, "TypeOps#deadInst()I", "arg-type:P2SubB");
        UnreachableNewRulesTest.assertBranch(f, "TypeOps#alwaysInst(LP2Base;)I", "always-instanceof:P2SubA");
        UnreachableNewRulesTest.assertNone(f, "TypeOps#mixedInst(LP2Base;)I");
        if (!f.containsKey("method\tP2Empty#onlyOnReal(I)I")) {
            throw new AssertionError("missed constrained-RTA dead method P2Empty#onlyOnReal: " + f);
        }
        if (f.containsKey("method\tP2LiveSub#calledOnBoth(I)I")) {
            throw new AssertionError("live method falsely blocked: " + f);
        }

        // 5. Receiver-correlated owner-provider field narrowing (positive & negative)
        if (!f.containsKey("method\tMgrHell#genOnly(I)I")) {
            throw new AssertionError("missed correlated-field dead method MgrHell#genOnly: " + f);
        }
        if (f.containsKey("method\tBadMgrB#genOnly(I)I")) {
            throw new AssertionError("mutated-provider negative test falsely blocked: " + f);
        }

        // 6. Transitive safe super-ctor + dup2_x1 non-null field tracking (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "SafeSub#checkDead()I", "nonnull-field:SafeSub#cur:");
        UnreachableNewRulesTest.assertNone(f, "LeakySub#checkLive()I");
    }

    private static final String SOURCE = """
            public class Phase2Main {
                public static void main(String[] args) {
                    int n = args.length;
                    System.out.println(FloatOps.alwaysOne(1.0f)
                            + FloatOps.mixedFloat(n > 0 ? 1.0f : 0.5f));
                    FuseBox fb = new FuseBox(n);
                    System.out.println(fb.tickDead() + fb.tickLive());
                    SliceStore ss = new SliceStore();
                    ss.clampAndDrop(n);
                    ss.rawDrop(n);
                    TypeOps to = new TypeOps();
                    P2Base a = new P2SubA(), b = new P2SubB();
                    to.onlyA = a;
                    System.out.println(to.deadInst() + to.alwaysInst(a)
                            + to.mixedInst(n > 0 ? a : b));
                    P2Chunk real = new P2Chunk();
                    P2Chunk empty = new P2Empty();
                    P2Chunk liveSub = new P2LiveSub();
                    P2Chunk holder = n > 0 ? real : liveSub;
                    System.out.println(real.onlyOnReal(n) + holder.calledOnBoth(n) + empty.ping());
                    CorHost h0 = new CorHost(new ProvSurf());
                    CorHost h1 = new CorHost(new ProvHell());
                    System.out.println(h0.gen.run(n) + h1.gen.run(n) + h1.mgr().shared());
                    BadHost bh0 = new BadHost(new BadProvA());
                    BadHost bh1 = new BadHost(new BadProvB());
                    bh0.prov = bh1.prov;
                    System.out.println(bh0.gen.run(n) + bh1.gen.run(n));
                    SafeSub safe = new SafeSub(n > 0);
                    safe.bump(1.5d);
                    LeakySub leaky = new LeakySub();
                    System.out.println(safe.checkDead() + leaky.checkLive());
                }
            }
            class FloatOps {
                static int alwaysOne(float f) { return f == 1.0f ? 1 : 2; }
                static int mixedFloat(float f) { return f == 1.0f ? 1 : 2; }
            }
            class FuseBox {
                int a, b;
                FuseBox(int n) { this.a = n; this.b = n; }
                int tickDead() {
                    if (this.a > 0) {
                        this.a--;
                        if (this.a < 0) return -1;
                    }
                    return this.a;
                }
                int tickLive() {
                    if (this.b >= 0) {
                        this.b--;
                        if (this.b < 0) return -1;
                    }
                    return this.b;
                }
            }
            class SliceStore {
                int slice;
                void clampAndDrop(int v) {
                    int s = v;
                    if (s < 0) s = 0;
                    if (s >= 8) s = 7;
                    this.slice = s;
                    dropDead(this.slice);
                }
                void rawDrop(int v) { dropLive(v); }
                int dropDead(int idx) {
                    if (idx < 0) idx = 0;
                    if (idx >= 8) idx = 7;
                    return idx;
                }
                int dropLive(int idx) {
                    if (idx < 0) idx = 0;
                    if (idx >= 8) idx = 7;
                    return idx;
                }
            }
            abstract class P2Base { }
            class P2SubA extends P2Base { }
            class P2SubB extends P2Base { }
            class TypeOps {
                P2Base onlyA;
                int deadInst() { return this.onlyA instanceof P2SubB ? 1 : 2; }
                int alwaysInst(P2Base x) { return x != null && x instanceof P2SubA ? 1 : 2; }
                int mixedInst(P2Base x) { return x instanceof P2SubA ? 1 : 2; }
            }
            class P2Chunk {
                int onlyOnReal(int x) { return x + 1; }
                int calledOnBoth(int x) { return x + 2; }
                int ping() { return 1; }
            }
            class P2Empty extends P2Chunk {
                int onlyOnReal(int x) { return x > 0 ? 1 : 2; }
                int ping() { return 0; }
            }
            class P2LiveSub extends P2Chunk {
                int calledOnBoth(int x) { return x > 0 ? 3 : 4; }
            }
            interface IGen { int run(int x); }
            class MgrBase {
                int genOnly(int x) { return x + 1; }
                int shared() { return 1; }
            }
            class MgrHell extends MgrBase {
                int genOnly(int x) { return x > 0 ? 7 : 8; }
                int shared() { return 2; }
            }
            class ProvBase {
                CorHost host;
                MgrBase mgr;
                final void reg(CorHost h) { this.host = h; initMgr(); }
                void initMgr() { this.mgr = new MgrBase(); }
                IGen makeGen() { return new SurfGen(this.host); }
            }
            class ProvSurf extends ProvBase { }
            class ProvHell extends ProvBase {
                void initMgr() { this.mgr = new MgrHell(); }
                IGen makeGen() { return new HellGen(this.host); }
            }
            class CorHost {
                ProvBase prov;
                IGen gen;
                CorHost(ProvBase p) {
                    this.prov = p;
                    this.prov.reg(this);
                    this.gen = this.prov.makeGen();
                }
                MgrBase mgr() { return this.prov.mgr; }
            }
            class SurfGen implements IGen {
                CorHost host;
                SurfGen(CorHost h) { this.host = h; }
                public int run(int x) { return this.host.mgr().genOnly(x); }
            }
            class HellGen implements IGen {
                CorHost host;
                HellGen(CorHost h) { this.host = h; }
                public int run(int x) { return x + 9; }
            }
            class BadMgrA { int genOnly(int x) { return x + 1; } }
            class BadMgrB extends BadMgrA { int genOnly(int x) { return x > 0 ? 5 : 6; } }
            class BadProvA {
                BadHost host;
                BadMgrA mgr;
                final void reg(BadHost h) { this.host = h; initMgr(); }
                void initMgr() { this.mgr = new BadMgrA(); }
                IGen makeGen() { return new BadGen(this.host); }
            }
            class BadProvB extends BadProvA {
                void initMgr() { this.mgr = new BadMgrB(); }
                IGen makeGen() { return new BadHellGen(this.host); }
            }
            class BadHost {
                BadProvA prov;
                IGen gen;
                BadHost(BadProvA p) {
                    this.prov = p;
                    this.prov.reg(this);
                    this.gen = this.prov.makeGen();
                }
                BadMgrA mgr() { return this.prov.mgr; }
            }
            class BadGen implements IGen {
                BadHost host;
                BadGen(BadHost h) { this.host = h; }
                public int run(int x) { return this.host.mgr().genOnly(x); }
            }
            class BadHellGen implements IGen {
                BadHost host;
                BadHellGen(BadHost h) { this.host = h; }
                public int run(int x) { return x + 1; }
            }
            class SafeBox {
                void add(int k, Object v) { if (v == null) throw new RuntimeException(); }
            }
            class SafeBase {
                SafeBox box = new SafeBox();
                SafeBase() {
                    this.box.add(0, Byte.valueOf((byte) 0));
                    initHook();
                }
                void initHook() { }
            }
            class SafeSub extends SafeBase {
                Object base;
                Object cur;
                double d;
                SafeSub(boolean flag) {
                    super();
                    this.base = new SafeBox();
                    this.cur = this.base;
                }
                void initHook() { this.box.add(1, Byte.valueOf((byte) 1)); }
                void bump(double x) {
                    this.d += x;
                    this.cur = this.base;
                }
                int checkDead() { return this.cur != null ? 1 : 2; }
            }
            class LeakyBase {
                LeakyBase() { initHook(); }
                void initHook() { }
            }
            class LeakySub extends LeakyBase {
                Object cur;
                LeakySub() { super(); this.cur = new Object(); }
                void initHook() { readIndirect(); }
                void readIndirect() { if (this.cur == null) System.out.print(""); }
                int checkLive() { return this.cur != null ? 1 : 2; }
            }
            """;
}
