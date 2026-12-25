import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for coinductive zero fields,
 * bounded int-field ranges, clamped int guards, constant int call args, distinct static reference
 * field sets, and non-escaping object / narrow interface proofs.
 */
final class UnreachableServerProofsTest {
    private UnreachableServerProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        UnreachableAnalyzer.Result result = UnreachableAnalyzer.analyze(classes);
        Map<String, UnreachableAnalyzer.Finding> f = result.findings();

        require(hasProof(f, "CoindFixture#tick()I", "const-field-zero:CoindFixture#deadCnt:I"),
                "missed coinductive zero-field proof: " + f);
        require(noneProof(f, "CoindFixture#tick()I", "liveCnt"),
                "live decrementing field falsely proved zero: " + f);
        require(hasProof(f, "RangeFixture#checkDiff()I", "int-field-range:RangeFixture#diff:Iin[0,1]"),
                "missed int-field-range proof: " + f);
        require(noneTarget(f, "RangeFixture#checkOpenDiff"),
                "unbounded int field falsely proved ranged: " + f);
        require(hasProof(f, "RangeFixture#clamped(I)I", "int-range:slot1in[0,127]:never-taken"),
                "missed clamped int-range proof: " + f);
        require(noneTarget(f, "RangeFixture#unclamped"),
                "unclamped int param falsely proved ranged: " + f);
        require(hasProof(f, "TexSub#tex(I)I", "const-call-arg:TexSub#tex(I)I:arg0=2"),
                "missed const int call-arg proof: " + f);
        require(hasProof(f, "TexPair#tex2(II)I", "const-call-arg:TexPair#tex2(II)I:arg1=0"),
                "missed 2-arg const int call-arg proof: " + f);
        require(noneTarget(f, "TexSub#openTex"),
                "varying int call-arg falsely proved constant: " + f);
        require(hasProof(f, "WoodOnly#<init>(LMatFix;)V", "const-ref-field:"),
                "missed const-ref-field ctor proof: " + f);
        require(hasProof(f, "WoodOnly#open()Z", "const-ref-field:"),
                "missed const-ref-field super-field proof: " + f);
        require(noneTarget(f, "DualMat#open"),
                "dual-material class falsely proved const-ref-field: " + f);
        require(f.containsKey("method\tPrivEntry#equals(Ljava/lang/Object;)Z"),
                "missed non-escaping Object.equals proof: " + f);
        require(!f.containsKey("method\tEscEntry#equals(Ljava/lang/Object;)Z"),
                "escaping Object.equals falsely marked dead: " + f);
        require(f.containsKey("method\tNarrowCache#isSolid(I)Z"),
                "missed narrow-interface unused method proof: " + f);
        require(!f.containsKey("method\tNarrowCache#getId(I)I"),
                "called narrow-interface method falsely marked dead: " + f);
        require(!f.containsKey("method\tWideCache#isSolid(I)Z"),
                "escaping interface impl falsely narrowed: " + f);
        require(hasProof(f, "AtkHost#hit(LAtkBase;)I", "arg-type:AtkArrow"),
                "missed arg-type disjoint instanceof proof: " + f);
        require(noneTarget(f, "AtkHost#pickup"),
                "live instanceof arg falsely proved dead: " + f);
        require(hasProof(f, "BitFix#chain(I)I", "bitmask-range:mask=3"),
                "missed bitmask-range proof: " + f);
        require(hasProof(f, "BitFix#sw(I)I", "bitmask-switch:mask=3:dead-default"),
                "missed bitmask-switch proof: " + f);
        require(noneTarget(f, "BitFix#partial"),
                "partial bitmask switch falsely proved dead: " + f);
        require(hasProof(f, "InitFix#check()I", "const-field-init:InitFix#solid:Z=1"),
                "missed const-field-init after prim invokestatic: " + f);
        require(noneTarget(f, "LeakInitFix#check"),
                "escaping ctor init falsely proved constant: " + f);
    }

    private static boolean hasProof(Map<String, UnreachableAnalyzer.Finding> f, String pre, String sub) {
        return f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.obfTarget().startsWith(pre) && x.proof().contains(sub));
    }

    private static boolean noneTarget(Map<String, UnreachableAnalyzer.Finding> f, String pre) {
        return f.values().stream().noneMatch(x -> x.obfTarget().startsWith(pre));
    }

    private static boolean noneProof(Map<String, UnreachableAnalyzer.Finding> f, String pre, String sub) {
        return f.values().stream().noneMatch(x -> x.obfTarget().startsWith(pre) && x.proof().contains(sub));
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "JDK compiler unavailable");
        Path src = Files.createDirectories(temp.resolve("srv-src"));
        Path bin = Files.createDirectories(temp.resolve("srv-bin"));
        Path file = src.resolve("SrvFixtureMain.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        require(exit == 0, "server fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(bin)) {
            for (Path cls : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls parsed = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(parsed.name(), parsed);
            }
        }
        return map;
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }

    private static final String SOURCE = """
            public class SrvFixtureMain {
                public static void main(String[] args) {
                    int n = args.length;
                    CoindFixture cf = new CoindFixture();
                    cf.bump(n > 0);
                    int r = cf.tick();
                    RangeFixture rf = new RangeFixture(n > 0, n);
                    r += rf.checkDiff() + rf.checkOpenDiff() + rf.clamped(n) + rf.unclamped(n);
                    TexBase tb = n > 0 ? new TexSub() : new TexBase();
                    r += tb.tex(2) + new TexSub().openTex(n) + new TexPair().tex2(2, 0);
                    r += new WoodOnly(MatFix.WOOD).open() ? 1 : 0;
                    DualMat dm = n > 0 ? new DualMat(MatFix.WOOD) : new DualMat(MatFix.IRON);
                    r += dm.open() ? 1 : 0;
                    PrivEntry[] arr = new PrivEntry[2];
                    arr[0] = new PrivEntry(n);
                    r += arr[0].key;
                    Object esc = new EscEntry(n);
                    r += esc.hashCode();
                    PathHolder ph = new PathHolder(new NarrowCache(n));
                    r += ph.step(n) + useWide(n);
                    AtkHost ah = new AtkHost();
                    r += ah.hit(n > 0 ? new AtkMob() : null)
                            + ah.pickup(n > 0 ? new AtkArrow() : new AtkMob());
                    BitFix bf = new BitFix();
                    r += bf.chain(n) + bf.sw(n) + bf.partial(n);
                    r += new InitFix().check() + new LeakInitFix().check();
                    if (r == 999999) System.out.println(r);
                }
                static int useWide(int n) {
                    WideHolder wh = new WideHolder(new WideCache(n));
                    return wh.leak().getId(n) + (wh.leak().isSolid(n) ? 1 : 0);
                }
            }
            class CoindFixture {
                int deadCnt;
                int liveCnt;
                void bump(boolean b) { if (b) this.liveCnt = 3; }
                int tick() {
                    int s = 0;
                    if (this.deadCnt > 0) { --this.deadCnt; s += 1; }
                    if (this.liveCnt > 0) { --this.liveCnt; s += 2; }
                    return s;
                }
            }
            class RangeFixture {
                int diff;
                int openDiff;
                RangeFixture(boolean mobs, int n) {
                    this.diff = mobs ? 1 : 0;
                    this.openDiff = n;
                }
                int checkDiff() { return this.diff >= 2 ? 9 : 1; }
                int checkOpenDiff() { return this.openDiff >= 2 ? 9 : 1; }
                int clamped(int y) {
                    if (y < 0) y = 0;
                    if (y >= 128) y = 127;
                    return (y >= 0 && y < 128) ? y : -1;
                }
                int unclamped(int y) {
                    if (y < 0) y = 0;
                    return y < 128 ? y : -1;
                }
            }
            class TexBase {
                int tex(int side) { return side; }
            }
            class TexSub extends TexBase {
                int tex(int side) {
                    if (side == 0) return new TexBase().tex(0);
                    return side == 1 ? 10 : 20;
                }
                int openTex(int side) { return side == 1 ? 10 : 20; }
            }
            class TexPair {
                int tex2(int side, int meta) {
                    if (meta == 0 && side == 1) return 1;
                    return side == 2 ? 2 : 3;
                }
            }
            class MatFix {
                static final MatFix WOOD = new MatFix().tag();
                static final MatFix IRON = new MatFix().tag();
                private MatFix tag() { return this; }
            }
            class BaseBlk {
                final MatFix mat;
                BaseBlk(MatFix m) { this.mat = m; }
            }
            class WoodOnly extends BaseBlk {
                int icon;
                WoodOnly(MatFix m) {
                    super(m);
                    if (m == MatFix.IRON) this.icon = 2;
                }
                boolean open() { return this.mat != MatFix.IRON; }
            }
            class DualMat extends BaseBlk {
                DualMat(MatFix m) { super(m); }
                boolean open() { return this.mat != MatFix.IRON; }
            }
            class PrivEntry {
                final int key;
                PrivEntry(int k) { this.key = k; }
                public boolean equals(Object o) { return o instanceof PrivEntry && ((PrivEntry) o).key == key; }
                public int hashCode() { return key; }
                public String toString() { return "p"; }
            }
            class EscEntry {
                final int key;
                EscEntry(int k) { this.key = k; }
                public boolean equals(Object o) { return o instanceof EscEntry && ((EscEntry) o).key == key; }
                public int hashCode() { return key; }
            }
            interface GridAccess {
                int getId(int x);
                boolean isSolid(int x);
            }
            class NarrowCache implements GridAccess {
                final int[][] grid;
                NarrowCache(int n) { this.grid = new int[2][2]; this.grid[0][0] = n; }
                public int getId(int x) { return grid[0][0] + x; }
                public boolean isSolid(int x) { return x > 0 ? grid[0][0] > 0 : false; }
            }
            class PathHolder {
                private final GridAccess g;
                PathHolder(GridAccess g) { this.g = g; }
                int step(int x) { return this.g.getId(x); }
            }
            class WideCache implements GridAccess {
                final int v;
                WideCache(int n) { this.v = n; }
                public int getId(int x) { return v + x; }
                public boolean isSolid(int x) { return x > 0 ? v > 0 : false; }
            }
            class WideHolder {
                private final GridAccess g;
                WideHolder(GridAccess g) { this.g = g; }
                GridAccess leak() { return this.g; }
            }
            class AtkBase { }
            class AtkMob extends AtkBase { }
            class AtkArrow extends AtkBase { }
            class AtkHost {
                int hit(AtkBase e) { return e instanceof AtkArrow ? 9 : 1; }
                int pickup(AtkBase e) { return e instanceof AtkArrow ? 7 : 2; }
            }
            class BitFix {
                int chain(int x) {
                    int v = x & 3;
                    return v == 0 ? 1 : (v == 1 ? 2 : (v == 2 ? 3 : (v == 3 ? 4 : 0)));
                }
                int sw(int x) {
                    int v = x & 3;
                    switch (v) {
                        case 0: return 1; case 1: return 2; case 2: return 3; case 3: return 4;
                        default: return 0;
                    }
                }
                int partial(int x) {
                    int v = x & 7;
                    switch (v) {
                        case 0: return 1; case 1: return 2; case 2: return 3; case 3: return 4;
                        default: return 0;
                    }
                }
            }
            class InitFix {
                final Object box;
                boolean solid;
                InitFix() { this.box = mkBox(0.0); this.solid = true; }
                static Object mkBox(double d) { return Double.valueOf(d); }
                int check() { return !this.solid ? 9 : 1; }
            }
            class LeakInitFix {
                static int seen;
                boolean solid;
                LeakInitFix() { touch(this); this.solid = true; }
                static void touch(LeakInitFix f) { if (!f.solid) seen++; }
                int check() { return !this.solid ? 9 : seen; }
            }
            """;
}
