import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for the extended simulation
 * dead-code rules: local-null, closed-enum and closed-ctor-ref exhaustive chains, loop early-exit,
 * dominated opposite compare, self-subtraction bounds, constant-length static arrays, constant
 * null/boolean/ctor args, always-instanceof, subclass-only zero fields, return-interval
 * propagation, and finite-set exhaustive static factories.
 */
final class UnreachableSimProofsTest {
    private UnreachableSimProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "sim-rules", "SimRulesMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. Local-null forward dataflow (positive & negative)
        UnreachableNewRulesTest.assertBranch(f, "SimBox#localNullDead(Z)I", "local-null:");
        UnreachableNewRulesTest.assertNone(f, "SimBox#localNullLive(Z)I");

        // 2. Closed enum exhaustive chain & closed-hierarchy ctor static-final ref field
        UnreachableNewRulesTest.assertBranch(f, "SimBox#enumDead(LTriEnum;)I", "enum-exhaustive:TriEnum");
        UnreachableNewRulesTest.assertNone(f, "SimBox#enumNullableLive(LTriEnum;)I");
        UnreachableNewRulesTest.assertBranch(f, "FluidBase#rate()I", "enum-exhaustive:FluidBase#mat");
        UnreachableNewRulesTest.assertNone(f, "OpenFluid#rate()I");

        // 3. Loop early-exit (including post-loop slot reuse), dominated cmp, self-sub-zero
        UnreachableNewRulesTest.assertBranch(f, "SimBox#loopEarly(I)I", "loop-early-exit<13");
        UnreachableNewRulesTest.assertNone(f, "SimBox#loopOpen(I)I");
        UnreachableNewRulesTest.assertBranch(f, "SimBox#selfSubDead(FF)D", "self-sub-zero");
        UnreachableNewRulesTest.assertNone(f, "SimBox#selfSubLive(FF)D");

        // 4. Effectively-final static constant-length array in <clinit>
        UnreachableNewRulesTest.assertBranch(f, "SimBox#staticArrDead()I", "nonnull-field:SimBox#TYPES:");
        UnreachableNewRulesTest.assertBranch(f, "SimBox#staticArrDead()I", "const-array-len:SimBox#TYPES:");
        UnreachableNewRulesTest.assertNone(f, "SimBox#mutableArrLive()I");

        // 5. Const-null arg, always-instanceof, subclass-only zero field
        UnreachableNewRulesTest.assertBranch(f, "SimBox#alwaysNullArg(Ljava/lang/Object;)I", "const-null-arg:");
        UnreachableNewRulesTest.assertNone(f, "SimBox#maybeNullArg(Ljava/lang/Object;)I");
        UnreachableNewRulesTest.assertBranch(f, "SimBox#alwaysInst(LBaseEnt;)I", "always-instanceof:SubEnt");
        UnreachableNewRulesTest.assertNone(f, "SimBox#mixedInst(LBaseEnt;)I");
        UnreachableNewRulesTest.assertBranch(f, "BaseChunk#needsSave()I", "subclass-only-field:BaseChunk#flag:Z");
        UnreachableNewRulesTest.assertNone(f, "OpenChunk#needsSave()I");

        // 6. Return-interval + bitmask-arg switch propagation
        UnreachableNewRulesTest.assertBranch(f, "SimBox#switchDir(I)I", "bitmask-switch:arg0in[0,3]:dead-default");
        UnreachableNewRulesTest.assertNone(f, "SimBox#openSwitch(I)I");

        // 7. Constant boolean arg, ctor constant param -> const-field-zero, exhaustive factory -> nonnull ctor
        UnreachableNewRulesTest.assertBranch(f, "SimBox#boolArgDead(Z)I", "const-call-arg:");
        UnreachableNewRulesTest.assertNone(f, "SimBox#boolArgLive(Z)I");
        UnreachableNewRulesTest.assertBranch(f, "LeafSub#opaque()Z", "const-field-zero:LeafBase#fancy:Z");
        UnreachableNewRulesTest.assertBranch(f, "DimFactory#create(I)LDimFactory;", "const-factory-arg:");
        UnreachableNewRulesTest.assertBranch(f, "WorldWrap#<init>(IIILDimFactory;)V", "nonnull-ref:");
    }

    private static final String SOURCE = """
            import java.util.HashSet;
            import java.util.Set;
            public final class SimRulesMain {
                public static void main(String[] args) {
                    boolean f = args.length > 0;
                    int n = args.length;
                    SimBox b = new SimBox();
                    b.localNullDead(f);
                    b.localNullLive(f);
                    b.enumDead(f ? TriEnum.A : (n > 1 ? TriEnum.B : TriEnum.C));
                    b.enumNullableLive(f ? TriEnum.A : null);
                    FluidBase fl = f ? new FluidFlow(Mat.WATER) : new FluidStill(Mat.LAVA);
                    fl.rate();
                    OpenFluid of = new OpenFluid(f ? Mat.WATER : new Mat());
                    of.rate();
                    b.loopEarly(n);
                    b.loopOpen(n);
                    b.selfSubDead(n * 1.0F, n * 2.0F);
                    b.selfSubLive(n * 1.0F, n * 2.0F);
                    b.staticArrDead();
                    SimBox.MUT_TYPES = f ? new Class[0] : null;
                    b.mutableArrLive();
                    b.alwaysNullArg(null);
                    b.maybeNullArg(f ? null : b);
                    SubEnt se = new SubEnt();
                    callAlwaysInst(b, se);
                    b.mixedInst(f ? se : new BaseEnt());
                    BaseChunk ch = f ? new BaseChunk() : new SubChunk();
                    ch.needsSave();
                    OpenChunk oc = f ? new OpenChunk() : new OpenSubChunk();
                    oc.needsSave();
                    int d = SimBox.dir(n);
                    b.switchDir(d);
                    b.openSwitch(n);
                    b.boolArgDead(false);
                    b.boolArgLive(f);
                    new LeafSub().opaque();
                    new WorldWrapSub(f ? 0 : -1);
                    if (WorldWrap.class == null) System.out.println(n);
                }
                static void callAlwaysInst(SimBox b, SubEnt se) { b.alwaysInst(se); }
            }
            enum TriEnum { A, B, C }
            class Mat {
                static final Mat WATER = new Mat();
                static final Mat LAVA = new Mat();
            }
            abstract class FluidBase {
                final Mat mat;
                FluidBase(Mat m) { this.mat = m; }
                int rate() {
                    if (this.mat == Mat.WATER) return 5;
                    if (this.mat == Mat.LAVA) return 30;
                    return 0;
                }
            }
            class FluidFlow extends FluidBase { FluidFlow(Mat m) { super(m); } }
            class FluidStill extends FluidBase { FluidStill(Mat m) { super(m); } }
            class OpenFluid {
                final Mat mat;
                OpenFluid(Mat m) { this.mat = m; }
                int rate() {
                    if (this.mat == Mat.WATER) return 5;
                    if (this.mat == Mat.LAVA) return 30;
                    return 0;
                }
            }
            class BaseEnt { }
            class SubEnt extends BaseEnt { }
            class BaseChunk {
                boolean flag;
                int needsSave() { return this.flag ? 1 : 0; }
            }
            class SubChunk extends BaseChunk {
                SubChunk() { this.flag = true; }
                @Override int needsSave() { return 0; }
            }
            class OpenChunk {
                boolean flag;
                int needsSave() { return this.flag ? 1 : 0; }
            }
            class OpenSubChunk extends OpenChunk {
                OpenSubChunk() { this.flag = true; }
            }
            class LeafBase {
                boolean fancy;
                LeafBase(boolean b) { this.fancy = b; }
            }
            class LeafSub extends LeafBase {
                LeafSub() { super(false); }
                boolean opaque() { return !this.fancy; }
            }
            class DimFactory {
                static DimFactory create(int d) {
                    if (d == -1) return new DimHell();
                    if (d == 0) return new DimOver();
                    if (d == 1) return new DimSky();
                    return null;
                }
            }
            class DimHell extends DimFactory { }
            class DimOver extends DimFactory { }
            class DimSky extends DimFactory { }
            class WorldWrap {
                DimFactory p;
                WorldWrap(int a, int b, int c, DimFactory df) {
                    if (df != null) this.p = df; else this.p = DimFactory.create(0);
                }
            }
            class WorldWrapSub extends WorldWrap {
                WorldWrapSub(int dim) { super(1, 2, 3, DimFactory.create(dim)); }
            }
            class SimBox {
                static Set<Object> SET = new HashSet<>();
                static Class<?>[] TYPES = new Class<?>[] { BaseEnt.class, SubEnt.class, SimBox.class };
                static Class<?>[] MUT_TYPES = new Class<?>[] { BaseEnt.class };
                float rx, prx, ry, pry, fall;
                int localNullDead(boolean f) {
                    Object v = null;
                    if (f && v != null) return 1;
                    return 0;
                }
                int localNullLive(boolean f) {
                    Object v = null;
                    if (f) v = this;
                    if (v != null) return 1;
                    return 0;
                }
                int enumDead(TriEnum e) {
                    if (e == TriEnum.A) return 1;
                    if (e == TriEnum.B) return 2;
                    if (e == TriEnum.C) return 3;
                    return 0;
                }
                int enumNullableLive(TriEnum e) {
                    if (e == TriEnum.A) return 1;
                    if (e == TriEnum.B) return 2;
                    if (e == TriEnum.C) return 3;
                    return 0;
                }
                int loopEarly(int x) {
                    int acc = x;
                    for (int i = 0; i < 13; i++) {
                        if (acc == 0) break;
                        if (i == 12) return 0;
                        acc--;
                    }
                    int reuse = acc + 1;
                    return reuse;
                }
                int loopOpen(int x) {
                    int acc = x;
                    for (int i = 0; i < 13; i++) {
                        if (acc == 0) break;
                        acc--;
                    }
                    return acc;
                }
                double selfSubDead(float yaw, float pitch) {
                    this.prx = this.rx = yaw;
                    this.pry = this.ry = pitch;
                    this.fall = 0.0F;
                    double d = (double) (this.prx - yaw);
                    if (d < -180.0D) this.prx += 360.0F;
                    if (d >= 180.0D) this.prx -= 360.0F;
                    return d;
                }
                double selfSubLive(float yaw, float pitch) {
                    this.prx = this.rx = yaw;
                    this.prx = pitch;
                    double d = (double) (this.prx - yaw);
                    if (d < -180.0D) this.prx += 360.0F;
                    return d;
                }
                int staticArrDead() {
                    Class<?>[] a = TYPES;
                    if (a == null || a.length == 0) return 0;
                    return a.length;
                }
                int mutableArrLive() {
                    Class<?>[] a = MUT_TYPES;
                    if (a == null || a.length == 0) return 0;
                    return a.length;
                }
                int alwaysNullArg(Object o) { return o == null ? 1 : 2; }
                int maybeNullArg(Object o) { return o == null ? 1 : 2; }
                int alwaysInst(BaseEnt e) { return e instanceof SubEnt ? 1 : 2; }
                int mixedInst(BaseEnt e) { return e instanceof SubEnt ? 1 : 2; }
                static int dir(int m) { return m & 3; }
                int switchDir(int d) {
                    return switch (d) { case 0 -> 1; case 1 -> 2; case 2 -> 3; case 3 -> 4; default -> 0; };
                }
                int openSwitch(int d) {
                    return switch (d) { case 0 -> 1; case 1 -> 2; case 2 -> 3; case 3 -> 4; default -> 0; };
                }
                int boolArgDead(boolean b) { return b ? 1 : 2; }
                int boolArgLive(boolean b) { return b ? 1 : 2; }
            }
            """;
}
