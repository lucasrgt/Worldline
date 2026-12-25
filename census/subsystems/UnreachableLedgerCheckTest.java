import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Self-tests for {@link UnreachableClassFile}, {@link UnreachableAnalyzer}, and
 * {@link UnreachableLedgerCheck} over synthetic compiled bytecode fixtures.
 */
public final class UnreachableLedgerCheckTest {
    private UnreachableLedgerCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path temp = Files.createTempDirectory("worldline-unreachable-test-");
        try {
            Map<String, UnreachableClassFile.Cls> classes = compileFixture(temp);
            UnreachableAnalyzer.Result result = UnreachableAnalyzer.analyze(classes);
            verifyPositiveDetections(result);
            verifyFailClosedRejections(result);
            UnreachableExtraProofsTest.run(temp);
            UnreachableServerProofsTest.run(temp);
            UnreachableLocalConstProofsTest.run(temp);
            UnreachableShadowedCallerProofsTest.run(temp);
            UnreachableButtonListProofsTest.run(temp);
            UnreachableNewRulesTest.run(temp);
            UnreachableCatchNonTermTest.run(temp);
            UnreachableVirtualGuardProofsTest.run(temp);
            UnreachableSimProofsTest.run(temp);
            UnreachablePhase2ProofsTest.run(temp);
            UnreachablePhase3ProofsTest.run(temp);
            UnreachablePhase4ProofsTest.run(temp);
            UnreachableSavesRulesTest.run(temp);
            UnreachableModTailProofsTest.run(temp);
            UnreachableRenderProofsTest.run(temp);
            UnreachableWholeMethodProofsTest.run(temp);
            UnreachablePathProofsTest.run(temp);
            System.out.println("  unreachable ledger self-test: passed");
        } finally {
            SafeTreeDelete.delete(temp);
        }
    }

    private static void verifyPositiveDetections(UnreachableAnalyzer.Result result) {
        Map<String, UnreachableAnalyzer.Finding> f = result.findings();
        require(f.containsKey("class\tDeadWidget")
                && "dead-class:rta-unreachable".equals(f.get("class\tDeadWidget").proof()),
                "missed DeadWidget: " + f);
        require(f.containsKey("class\tSkyProvider")
                && f.get("class\tSkyProvider").proof().startsWith("dead-class:const-factory-arg:"),
                "missed SkyProvider factory proof: " + f);
        require(!f.containsKey("class\tLiveWidget") && !f.containsKey("class\tSubWidget")
                && !f.containsKey("class\tReflectedEntity"),
                "live class falsely marked dead: " + f);
        require(f.containsKey("method\tBaseWidget#overridden()I")
                && "dead-method:overridden-away".equals(f.get("method\tBaseWidget#overridden()I").proof()),
                "missed overridden-away method: " + f);
        require(!f.containsKey("method\tBaseWidget#calledViaSuper()I"),
                "super-called method falsely marked dead: " + f);
        require(f.containsKey("method\tLiveWidget#unusedHelper(I)I")
                && "dead-method:rta-zero-callers".equals(f.get("method\tLiveWidget#unusedHelper(I)I").proof()),
                "missed zero-caller method: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("const-field-zero:LiveWidget#alwaysFalse:Z")),
                "missed const-field-zero guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("const-field-init:LiveWidget#alwaysOne:I=1")),
                "missed const-field-init guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("dead-instanceof:DeadWidget")),
                "missed dead-instanceof guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().startsWith("dead-branch:const-nextint1:")),
                "missed nextInt(1) guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().startsWith("dead-branch:const-nextint-range:nextInt(3):")),
                "missed nextInt(3) exhaustive guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("int-range:") && x.proof().contains(":vs:0.0:")),
                "missed non-negative loop vs 0.0D guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("int-range:") && x.proof().contains("[0,121]")),
                "missed clamped downward loop guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("int-range:") && x.proof().contains("[1,128]")),
                "missed bounded upward loop guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().contains("int-range:") && x.proof().contains(":ne:+4:")),
                "missed offset downward loop guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().startsWith("dead-branch:double-bound:square-upper<=1.0:")),
                "missed square-upper double guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().startsWith("dead-branch:double-bound:nonneg-affine>=-1.0:")),
                "missed nonneg-affine double guard: " + f);
        require(f.values().stream().anyMatch(x -> "branch".equals(x.kind())
                && x.proof().startsWith("dead-branch:const-call-arg:LiveWidget#scaled(DDD)V:arg0=1.0:")),
                "missed const double call-arg guard: " + f);
        require(f.values().stream().noneMatch(x -> x.obfTarget().startsWith("LiveWidget#varyingScale")),
                "varying double arg falsely proved constant: " + f);
        require(f.values().stream().noneMatch(x -> x.obfTarget().startsWith("LiveWidget#openRange")),
                "unbounded nextInt falsely proved dead: " + f);
        require(f.values().stream().noneMatch(x -> x.proof().contains("LiveWidget#mutableFlag:Z")),
                "mutable field falsely proved constant: " + f);
        require(f.values().stream().noneMatch(x -> x.proof().contains("LiveWidget#flippedLater:Z")),
                "later-written field falsely proved constant: " + f);
        require(f.values().stream().noneMatch(x -> x.proof().contains("dead-instanceof:SubWidget")),
                "live instanceof falsely proved dead: " + f);
    }

    private static void verifyFailClosedRejections(UnreachableAnalyzer.Result result) {
        List<UnreachableLedgerCheck.Row> exact = result.findings().values().stream()
                .map(x -> new UnreachableLedgerCheck.Row("b1.7.3", "server", x.kind(),
                        x.obfTarget(), x.obfTarget(), x.deadMethods(), x.deadBranches(), x.proof()))
                .sorted(UnreachableLedgerCheck.ORDER).toList();
        Map<String, UnreachableAnalyzer.Result> analyzed = Map.of("b1.7.3/server", result);
        List<String> clean = UnreachableLedgerCheck.verify(exact, analyzed);
        require(clean.isEmpty(), "clean fixture ledger failed: " + clean);

        UnreachableLedgerCheck.Row bogusClass = new UnreachableLedgerCheck.Row("b1.7.3", "server",
                "class", "LiveWidget", "LiveWidget", 1, 0, "dead-class:rta-unreachable");
        List<UnreachableLedgerCheck.Row> withBogus = new java.util.ArrayList<>(exact);
        withBogus.add(bogusClass);
        List<String> rejectedBogus = UnreachableLedgerCheck.verify(withBogus, analyzed);
        require(rejectedBogus.stream().anyMatch(p -> p.contains("disproved unreachable claim")),
                "bogus dead class was not rejected: " + rejectedBogus);

        List<UnreachableLedgerCheck.Row> missingOne = exact.subList(1, exact.size());
        List<String> rejectedMissing = UnreachableLedgerCheck.verify(missingOne, analyzed);
        require(rejectedMissing.stream().anyMatch(p -> p.contains("unlisted provably unreachable")),
                "missing unreachable row was not rejected: " + rejectedMissing);

        UnreachableLedgerCheck.Row wrongProof = new UnreachableLedgerCheck.Row("b1.7.3", "server",
                "method", "BaseWidget#overridden()I", "BaseWidget#overridden()I",
                1, 0, "dead-method:rta-zero-callers");
        List<UnreachableLedgerCheck.Row> badProofList = exact.stream()
                .map(r -> r.obfTarget().equals("BaseWidget#overridden()I") ? wrongProof : r).toList();
        List<String> rejectedProof = UnreachableLedgerCheck.verify(badProofList, analyzed);
        require(rejectedProof.stream().anyMatch(p -> p.contains("proof mismatch")),
                "wrong proof was not rejected: " + rejectedProof);
    }

    private static Map<String, UnreachableClassFile.Cls> compileFixture(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "JDK compiler unavailable");
        Path src = Files.createDirectories(temp.resolve("src"));
        Path bin = Files.createDirectories(temp.resolve("bin"));
        Path file = src.resolve("FixtureMain.java");
        Files.writeString(file, FIXTURE_SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        require(exit == 0, "synthetic fixture compilation failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(bin)) {
            for (Path cls : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(info.name(), info);
            }
        }
        return map;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static final String FIXTURE_SOURCE = """
            import java.util.Random;
            public final class FixtureMain {
                public static void main(String[] args) throws Exception {
                    SubWidget sub = new SubWidget(args.length == 0 ? 0 : -1);
                    LiveWidget live = new LiveWidget();
                    live.run(sub, args.length > 1, new Random(1L));
                    live.scaled(1.0D, 1.0D, 1.0D);
                    live.varyingScale(args.length > 0 ? 1.0D : 0.25D);
                    live.boundsFixture(args.length, args.length + 5, args.length * 0.5D, new Random(2L));
                    live.boundedUpLoop(args.length, new Random(4L));
                    live.offsetDownLoop(args.length);
                    live.nonNegVsZero(args.length + 3, args.length * 0.5D);
                    live.openRange(new Random(3L));
                    ReflectedEntity.class.getConstructor(new Class[] { String.class }).newInstance("ok");
                }
            }
            class DeadWidget {
                int deadMethod(int x) { return x > 0 ? 1 : 2; }
            }
            class ReflectedEntity {
                public ReflectedEntity(String name) { if (name == null) throw new RuntimeException(); }
            }
            abstract class ProviderBase {
                static ProviderBase forDim(int dim) {
                    if (dim == -1) return new HellProvider();
                    if (dim == 0) return new OverworldProvider();
                    if (dim == 1) return new SkyProvider();
                    return null;
                }
            }
            class OverworldProvider extends ProviderBase { }
            class HellProvider extends ProviderBase { }
            class SkyProvider extends ProviderBase { }
            class BaseWidget {
                final ProviderBase provider;
                BaseWidget(int dim) { this.provider = ProviderBase.forDim(dim); }
                int overridden() { return 10; }
                int calledViaSuper() { return 20; }
            }
            class SubWidget extends BaseWidget {
                SubWidget(int dim) { super(dim); }
                @Override int overridden() { return 30; }
                @Override int calledViaSuper() { return super.calledViaSuper() + 1; }
            }
            class LiveWidget {
                boolean alwaysFalse = false;
                boolean mutableFlag = false;
                boolean flippedLater;
                int alwaysOne = 1;
                int scaleOut;
                int run(BaseWidget w, boolean flag, Random rng) {
                    int acc = w.overridden() + w.calledViaSuper();
                    if (flag) mutableFlag = true;
                    if (mutableFlag) acc += 1;
                    if (flippedLater) acc += 2;
                    flippedLater = true;
                    if (alwaysFalse) acc += (flag ? 3 : 4);
                    if (alwaysOne == 2) acc += 5;
                    if ((Object) w instanceof DeadWidget) acc += 6;
                    if ((Object) w instanceof SubWidget) acc += 7;
                    if (rng.nextInt(1) == 0) acc += 8;
                    if (rng.nextInt(2) == 0) acc += 9;
                    return acc;
                }
                void scaled(double a, double b, double c) {
                    if (a > 0.5D) scaleOut = (int) (b + c);
                }
                int varyingScale(double a) {
                    return a > 0.5D ? 1 : 0;
                }
                int openRange(Random rng) {
                    int r = rng.nextInt(4);
                    return r == 0 ? 1 : (r == 1 ? 2 : 3);
                }
                int nonNegVsZero(int n, double v) {
                    int acc = 0;
                    double zero = 0.0D;
                    for (int k = 0; k < n; ++k) {
                        if ((double) k < zero) acc += (v > 0.0D ? 1 : 2);
                    }
                    return acc;
                }
                int boundedUpLoop(int base, Random rng) {
                    int h = rng.nextInt(3) + 4;
                    int acc = 0;
                    if (base < 1 || base + h + 1 > 128) return 0;
                    for (int y = base; y <= base + 1 + h; ++y) {
                        if (y >= 0 && y < 128) acc++;
                    }
                    return acc;
                }
                int offsetDownLoop(int base) {
                    byte off = 3;
                    int acc = 0;
                    for (int y = base + off; y >= base - 1; --y) {
                        if (y != base + off + 1) acc++;
                    }
                    return acc;
                }
                int boundsFixture(int base, int hi, double v, Random rng) {
                    int acc = 0;
                    int r = rng.nextInt(3);
                    if (r == 0) acc += 1; else if (r == 1) acc += 2; else if (r == 2) acc += 3;
                    int lo = base;
                    if (lo < 1) lo = 1;
                    if (hi > 120) hi = 120;
                    for (int y = hi + 1; y >= lo - 1; --y) {
                        if (y >= 0 && y < 128) acc++;
                    }
                    double sq = 1.0D - (1.0D - v) * (1.0D - v);
                    if (sq < 0.0D) sq = 0.0D;
                    if (sq > 1.0D) sq = 1.0D;
                    double d = v;
                    if (d < 0.0D) d = -d * 0.3D;
                    d = d * 3.0D - 2.0D;
                    if (d < 0.0D) {
                        d /= 2.0D;
                        if (d < -1.0D) d = -1.0D;
                    }
                    return acc + (int) (sq + d);
                }
                int unusedHelper(int x) { return x > 5 ? x : -x; }
            }
            """;
}
