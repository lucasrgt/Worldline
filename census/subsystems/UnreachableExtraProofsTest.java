import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative bytecode fixtures for the interprocedural math, loop-range,
 * fresh-instance, constant-size-buffer, implied-placement, and fresh byte[] value-set proofs.
 */
final class UnreachableExtraProofsTest {
    private UnreachableExtraProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        UnreachableAnalyzer.Result result = UnreachableAnalyzer.analyze(classes);
        Map<String, UnreachableAnalyzer.Finding> f = result.findings();

        require(hasProof(f, "NoiseFixture#sample(DDD)D", "nonneg-floor:arg2=0.0:always-taken"),
                "missed nonneg-floor proof: " + f);
        require(noneTarget(f, "NoiseFixture#openSample"),
                "varying arg2 falsely proved nonneg-floor: " + f);
        require(hasProof(f, "TreeFixture#plan()V", "double-bound:frac-mul<0.618:always-taken"),
                "missed frac-mul proof: " + f);
        require(hasProof(f, "TreeFixture#plan()V", "double-bound:pow2-add>=1:always-taken"),
                "missed pow2-add proof: " + f);
        require(hasProof(f, "TreeFixture#leafLayer(I)F", "arg0in[0,TreeFixture#n:I):never-taken"),
                "missed offset-loop lower proof: " + f);
        require(hasProof(f, "TreeFixture#leafLayer(I)F", "arg0in[0,TreeFixture#n:I):always-taken"),
                "missed offset-loop upper proof: " + f);
        require(hasProof(f, "TreeFixture#branchSize(I)F", "arg0in(0,TreeFixture#e:I):always-taken"),
                "missed down-loop sym-abs proof: " + f);
        require(hasProof(f, "TreeFixture#grow(Ljava/util/Random;)Z",
                        "fresh-single-use-zero:TreeFixture#e:I:never-taken"),
                "missed fresh-single-use-zero proof: " + f);
        require(noneTarget(f, "CachedTreeFixture#grow"),
                "cached-in-field instance falsely proved fresh-zero: " + f);
        require(hasProof(f, "BufferFixture#fixedBuf([DIIII)[D",
                        "const-size-buffer:BufferFixture#fixedBuf([DIIII)[D:always-taken"),
                "missed const-size-buffer proof: " + f);
        require(noneTarget(f, "BufferFixture#varyingBuf"),
                "varying-size buffer falsely proved const-size: " + f);
        require(hasProof(f, "PumpkinFixture#place(LWorldFixture;III)Z",
                        "implied-can-place:PumpkinBlk:never-taken"),
                "missed implied-can-place proof: " + f);
        require(hasProof(f, "PumpkinFixture#placeDelegated(LWorldFixture;III)Z",
                        "implied-can-place:DelegatedPumpkinBlk:never-taken"),
                "missed delegated implied-can-place proof: " + f);
        require(noneTarget(f, "PumpkinFixture#placeBadDelegated"),
                "non-array delegated cube helper falsely proved implied-can-place: " + f);
        require(hasProof(f, "CaveFixture#carve(II[B)I", "byte-array-value-set:absent=8:always-taken"),
                "missed byte-array-value-set absent=8 proof: " + f);
        require(noneProof(f, "CaveFixture#carve(II[B)I", "absent=1"),
                "present stone id=1 falsely proved absent: " + f);
    }

    private static boolean hasProof(Map<String, UnreachableAnalyzer.Finding> f, String prefix, String sub) {
        return f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.obfTarget().startsWith(prefix) && x.proof().contains(sub));
    }

    private static boolean noneTarget(Map<String, UnreachableAnalyzer.Finding> f, String prefix) {
        return f.values().stream().noneMatch(x -> x.obfTarget().startsWith(prefix));
    }

    private static boolean noneProof(Map<String, UnreachableAnalyzer.Finding> f, String prefix, String sub) {
        return f.values().stream().noneMatch(x -> x.obfTarget().startsWith(prefix)
                && x.proof().contains(sub));
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "JDK compiler unavailable");
        Path src = Files.createDirectories(temp.resolve("extra-src"));
        Path bin = Files.createDirectories(temp.resolve("extra-bin"));
        Path file = src.resolve("ExtraFixtureMain.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        require(exit == 0, "extra fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(bin)) {
            for (Path cls : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(info.name(), info);
            }
        }
        return map;
    }

    private static void require(boolean ok, String msg) {
        if (!ok) throw new IllegalStateException(msg);
    }

    private static final String SOURCE = """
            import java.util.Random;
            public final class ExtraFixtureMain {
                static CachedTreeFixture cached = new CachedTreeFixture();
                public static void main(String[] args) {
                    Random r = new Random(1L);
                    NoiseFixture nf = new NoiseFixture(r);
                    nf.sample2d(args.length, args.length + 1);
                    nf.openSample(args.length, args.length, args.length - 5.0);
                    TreeFixture tf = new TreeFixture();
                    tf.scale(1.0, 1.0, 1.0);
                    tf.grow(r);
                    cached.grow(r);
                    BufferFixture bf = new BufferFixture();
                    bf.run(args.length);
                    PumpkinFixture.place(new WorldFixture(args.length), 1, 2, 3);
                    PumpkinFixture.placeDelegated(new WorldFixture(args.length), 1, 2, 3);
                    PumpkinFixture.placeBadDelegated(new WorldFixture(args.length), 1, 2, 3);
                    new ProviderFixture().provide(args.length);
                }
            }
            class NoiseFixture {
                double zCoord;
                NoiseFixture(Random r) { this.zCoord = r.nextDouble() * 256.0; }
                double sample2d(double x, double y) { return sample(x, y, 0.0); }
                double sample(double x, double y, double z) {
                    double d = z + this.zCoord;
                    int i = (int) d;
                    if (d < (double) i) --i;
                    return x + y + i;
                }
                double openSample(double x, double y, double z) {
                    double d = z + this.zCoord;
                    int i = (int) d;
                    if (d < (double) i) --i;
                    return x + y + i;
                }
            }
            class TreeFixture {
                int[] base = new int[] { 0, 10, 0 };
                int e = 0, f, m = 12, n = 4;
                double g = 0.618, k = 1.0;
                void scale(double a, double b, double c) { if (a > 0.5) n = 5; k = c; }
                boolean grow(Random r) {
                    if (this.e == 0) this.e = 5 + r.nextInt(this.m);
                    plan();
                    placeLeaves(0, 10, 0);
                    return true;
                }
                void plan() {
                    this.f = (int) ((double) this.e * this.g);
                    if (this.f >= this.e) this.f = this.e - 1;
                    int cnt = (int) (1.382 + Math.pow(this.k * (double) this.e / 13.0, 2.0));
                    if (cnt < 1) cnt = 1;
                    int y = this.base[1] + this.e - this.n;
                    int rel = y - this.base[1];
                    while (rel >= 0) {
                        branchSize(rel);
                        --rel;
                    }
                }
                float branchSize(int v) {
                    if ((double) v < (double) (float) this.e * 0.3) return -1.618F;
                    float half = (float) this.e / 2.0F;
                    float diff = (float) this.e / 2.0F - (float) v;
                    float r;
                    if (diff == 0.0F) r = half;
                    else if (Math.abs(diff) >= half) r = 0.0F;
                    else r = half - Math.abs(diff);
                    return r * 0.5F;
                }
                void placeLeaves(int x, int y, int z) {
                    int yy = y;
                    for (int lim = y + this.n; yy < lim; ++yy) leafLayer(yy - y);
                }
                float leafLayer(int layer) {
                    if (layer < 0 || layer >= this.n) return -1.0F;
                    return 2.0F;
                }
            }
            class CachedTreeFixture {
                int e = 0;
                boolean grow(Random r) {
                    if (this.e == 0) this.e = 5 + r.nextInt(12);
                    return this.e > 0;
                }
            }
            class BufferFixture {
                double[] a, b;
                void run(int sz) {
                    this.a = fixedBuf(this.a, 0, 0, 16, 16);
                    this.b = varyingBuf(this.b, 0, 0, 1, 1);
                    this.b = varyingBuf(this.b, 0, 0, sz + 4, sz + 4);
                }
                double[] fixedBuf(double[] buf, int x, int z, int w, int h) {
                    if (buf == null || buf.length < w * h) buf = new double[w * h];
                    return buf;
                }
                double[] varyingBuf(double[] buf, int x, int z, int w, int h) {
                    if (buf == null || buf.length < w * h) buf = new double[w * h];
                    return buf;
                }
            }
            class MatFixture {
                static final MatFixture GRASS = new MatFixture();
                boolean trans;
                boolean solid() { return true; }
                boolean opaque() { if (this.trans) return false; return this.solid(); }
            }
            class BlkFixture {
                static final BlkFixture[] LIST = new BlkFixture[16];
                static final BlkFixture STONE = new BlkFixture(1, MatFixture.GRASS);
                static final GrassBlk GRASS = new GrassBlk(2);
                static final BlkFixture WATER_MOV = new BlkFixture(8, MatFixture.GRASS);
                static final BlkFixture PUMPKIN = new PumpkinBlk(9);
                static final BlkFixture DELEGATED = new DelegatedPumpkinBlk(10);
                static final BlkFixture BAD_DEL = new BadDelegatedPumpkinBlk(11);
                final int id;
                final MatFixture mat;
                BlkFixture(int id, MatFixture mat) { this.id = id; this.mat = mat; LIST[id] = this; }
                static boolean isNormalCube(int id) {
                    BlkFixture b = LIST[id];
                    if (b == null) return false;
                    return b.mat.opaque() && b.isNormal();
                }
                static boolean badCube(int id) { return id != 0; }
                boolean isNormal() { return true; }
                boolean canPlace(WorldFixture w, int x, int y, int z) { return true; }
            }
            class GrassBlk extends BlkFixture { GrassBlk(int id) { super(id, MatFixture.GRASS); } }
            class PumpkinBlk extends BlkFixture {
                PumpkinBlk(int id) { super(id, MatFixture.GRASS); }
                @Override boolean canPlace(WorldFixture w, int x, int y, int z) {
                    int c = w.getId(x, y, z); return (c == 0 || c == 15) && w.isOpaque(x, y - 1, z);
                }
            }
            class DelegatedPumpkinBlk extends BlkFixture {
                DelegatedPumpkinBlk(int id) { super(id, MatFixture.GRASS); }
                @Override boolean canPlace(WorldFixture w, int x, int y, int z) {
                    int c = w.getId(x, y, z); return (c == 0 || c == 15) && w.isOpaqueDelegated(x, y - 1, z);
                }
            }
            class BadDelegatedPumpkinBlk extends BlkFixture {
                BadDelegatedPumpkinBlk(int id) { super(id, MatFixture.GRASS); }
                @Override boolean canPlace(WorldFixture w, int x, int y, int z) {
                    int c = w.getId(x, y, z); return (c == 0 || c == 15) && w.isOpaqueBad(x, y - 1, z);
                }
            }
            class WorldFixture {
                int v; WorldFixture(int v) { this.v = v; }
                int getId(int x, int y, int z) { return (x + y + z + v) & 3; }
                boolean isAir(int x, int y, int z) { return getId(x, y, z) == 0; }
                boolean isOpaque(int x, int y, int z) {
                    BlkFixture b = BlkFixture.LIST[getId(x, y, z)];
                    return b != null && b.mat.opaque() && b.isNormal();
                }
                boolean isOpaqueDelegated(int x, int y, int z) { return BlkFixture.isNormalCube(getId(x, y, z)); }
                boolean isOpaqueBad(int x, int y, int z) { return BlkFixture.badCube(getId(x, y, z)); }
            }
            class PumpkinFixture {
                static boolean place(WorldFixture w, int x, int y, int z) {
                    return w.isAir(x, y, z) && w.getId(x, y - 1, z) == BlkFixture.GRASS.id
                            && BlkFixture.PUMPKIN.canPlace(w, x, y, z);
                }
                static boolean placeDelegated(WorldFixture w, int x, int y, int z) {
                    return w.isAir(x, y, z) && w.getId(x, y - 1, z) == BlkFixture.GRASS.id
                            && BlkFixture.DELEGATED.canPlace(w, x, y, z);
                }
                static boolean placeBadDelegated(WorldFixture w, int x, int y, int z) {
                    return w.isAir(x, y, z) && w.getId(x, y - 1, z) == BlkFixture.GRASS.id
                            && BlkFixture.BAD_DEL.canPlace(w, x, y, z);
                }
            }
            class CaveFixture {
                int carve(int cx, int cz, byte[] data) {
                    int hit = 0;
                    if (data[0] == BlkFixture.WATER_MOV.id) hit += 1;
                    if (data[0] == BlkFixture.STONE.id) hit += 2;
                    data[0] = 0;
                    return hit;
                }
            }
            class ProviderFixture {
                CaveFixture cave = new CaveFixture();
                int provide(int idx) {
                    byte[] buf = new byte[16];
                    fill(buf, idx);
                    return cave.carve(0, 0, buf);
                }
                void fill(byte[] buf, int idx) { buf[idx & 15] = (byte) BlkFixture.STONE.id; }
            }
            """;
}
