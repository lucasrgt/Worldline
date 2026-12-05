import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed synthetic bytecode fixtures for {@link UnreachableLocalConstProofs},
 * {@code <init>} parameter range propagation, and arbitrary-signature constant call arguments.
 */
final class UnreachableLocalConstProofsTest {
    private UnreachableLocalConstProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();
        check(f, "LocalProofFixture#zoom(IIII)I", "prior-clause-eq:always-taken");
        checkNone(f, "LocalProofFixture#distinctZoom");
        check(f, "LocalProofFixture#frac([DIIIIII)[D", "pos-half-frac>0:always-taken");
        check(f, "LocalProofFixture#frac([DIIIIII)[D", "pos-half-frac<=1:always-taken");
        checkNoneProof(f, "LocalProofFixture#openFrac([DIIIIII)[D", "pos-half-frac<=1");
        check(f, "LocalProofFixture#reuse(Z)I", "local-const:0:never-taken");
        check(f, "LocalProofFixture#onlyConst(I)I", "local-const-only:0:always-taken");
        checkNoneProof(f, "LocalProofFixture#setLater(I)I", "local-const");
        checkNoneProof(f, "LocalProofFixture#bumped(I)I", "local-const");
        check(f, "CtorHost#multi(ZIII)I", "const-call-arg:CtorHost#multi(ZIII)I:arg3=0");
        checkInitBound(classes);
    }

    private static void checkInitBound(Map<String, UnreachableClassFile.Cls> classes) {
        String mk = "LcpFixtureMain#main([Ljava/lang/String;)V";
        var cfgs = Map.of(mk, UnreachableCfg.analyzeMethod(mk,
                classes.get("LcpFixtureMain").bySig().get("main([Ljava/lang/String;)V"),
                classes, Map.of(), Set.of(), Map.of()));
        var init = UnreachableFieldRangeProofs.indexInitCalls(classes, cfgs.keySet(), cfgs);
        UnreachableClassFile.Mth okCtor = classes.get("CtorHost").bySig().get("<init>(I)V");
        UnreachableCfg.CfgResult okCfg = UnreachableCfg.analyzeMethod(
                "CtorHost#<init>(I)V", okCtor, classes, Map.of(), Set.of(), Map.of());
        int[] b = UnreachableFieldRangeProofs.inferInitParamBound(
                classes, cfgs, "CtorHost", okCtor, okCtor.insns(), 4, okCfg, init);
        if (b == null || b[0] != 4 || b[1] != 6) {
            throw new IllegalStateException("bad inferInitParamBound: " + java.util.Arrays.toString(b));
        }
    }

    private static void check(Map<String, UnreachableAnalyzer.Finding> f, String pre, String sub) {
        if (f.values().stream().noneMatch(x -> "branch".equals(x.kind())
                && x.obfTarget().startsWith(pre) && x.proof().contains(sub))) {
            throw new IllegalStateException("missed " + sub + " on " + pre + ": " + f);
        }
    }

    private static void checkNone(Map<String, UnreachableAnalyzer.Finding> f, String pre) {
        if (f.values().stream().anyMatch(x -> x.obfTarget().startsWith(pre))) {
            throw new IllegalStateException("falsely proved dead on " + pre + ": " + f);
        }
    }

    private static void checkNoneProof(Map<String, UnreachableAnalyzer.Finding> f, String pre, String sub) {
        if (f.values().stream().anyMatch(x -> x.obfTarget().startsWith(pre) && x.proof().contains(sub))) {
            throw new IllegalStateException("falsely proved " + sub + " on " + pre + ": " + f);
        }
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
        Path src = Files.createDirectories(temp.resolve("lcp-src"));
        Path bin = Files.createDirectories(temp.resolve("lcp-bin"));
        Path file = src.resolve("LcpFixtureMain.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        if (exit != 0) throw new IllegalStateException("local-const fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(bin)) {
            for (Path cls : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(info.name(), info);
            }
        }
        return map;
    }

    private static final String SOURCE = """
            import java.util.Random;
            public final class LcpFixtureMain {
                public static void main(String[] args) {
                    Random r = new Random(1L);
                    LocalProofFixture.runAll(args.length, r);
                    CtorHost ch = new CtorHost(4 + r.nextInt(3));
                    ch.multi(args.length > 0, args.length, args.length + 1, 0);
                }
            }
            class LocalProofFixture {
                boolean deadFlag = false;
                static void runAll(int n, Random r) {
                    zoom(n, n + 1, n + 2, n + 3);
                    distinctZoom(n, n + 1, n + 2, n + 3);
                    byte m = 33, hi = (byte) 150;
                    LocalProofFixture inst = new LocalProofFixture();
                    inst.frac(null, n, 0, n, 5, m, 5);
                    inst.openFrac(null, n, 0, n, 5, hi, 5);
                    inst.reuse(n > 0);
                    inst.onlyConst(n);
                    inst.setLater(n);
                    inst.bumped(n);
                }
                static int zoom(int a, int b, int c, int d) {
                    if (a == b && c != d) return a;
                    if (b == a && c != d) return b;
                    return d;
                }
                static int distinctZoom(int a, int b, int c, int d) {
                    if (a == d && b != c) return a;
                    if (b == c && a != d) return b;
                    return d;
                }
                private double[] frac(double[] a, int b, int c, int d, int e, int f, int g) {
                    double[] r = a != null ? a : new double[e * f * g];
                    for (int v = 0; v < f; ++v) {
                        int m = 2;
                        if (v > f / 2 - m) {
                            double d0 = (double) ((float) (v - (f / 2 - m)) / 64.0F);
                            if (d0 < 0.0D) d0 = 0.0D;
                            if (d0 > 1.0D) d0 = 1.0D;
                            r[v] = d0;
                        }
                    }
                    return r;
                }
                private double[] openFrac(double[] a, int b, int c, int d, int e, int f, int g) {
                    double[] r = a != null ? a : new double[e * f * g];
                    for (int v = 0; v < f; ++v) {
                        int m = 2;
                        if (v > f / 2 - m) {
                            double d0 = (double) ((float) (v - (f / 2 - m)) / 64.0F);
                            if (d0 < 0.0D) d0 = 0.0D;
                            if (d0 > 1.0D) d0 = 1.0D;
                            r[v] = d0;
                        }
                    }
                    return r;
                }
                int reuse(boolean f) {
                    int x = 0;
                    if (this.deadFlag) { x = f ? 1 : 2; }
                    return x == 0 ? 7 : 9;
                }
                int onlyConst(int n) {
                    boolean seen = false;
                    int acc = 0;
                    for (int i = 0; i < n; i++) {
                        if (seen && i > 2) acc += i;
                        acc++;
                    }
                    return acc;
                }
                int setLater(int n) {
                    boolean seen = false;
                    for (int i = 0; i < n; i++) {
                        if (seen) return i;
                        seen = i > 3;
                    }
                    return -1;
                }
                int bumped(int n) {
                    int k = 0;
                    for (int i = 0; i < n; i++) {
                        if (k == 0) n--;
                        k++;
                    }
                    return n;
                }
            }
            class CtorHost {
                final int h;
                CtorHost(int h) { this.h = h; }
                int multi(boolean f, int a, int b, int c) { return c == 0 ? a + b : (f ? a : b); }
            }
            """;
}
