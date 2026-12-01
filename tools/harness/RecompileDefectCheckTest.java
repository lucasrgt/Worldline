import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/** Self-tests for BytecodeFpComparisons and RecompileDefectCheck. */
public final class RecompileDefectCheckTest {
    private RecompileDefectCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        new RecompileDefectCheckTest().execute();
        System.out.println("  recompile defect self-test: passed");
    }

    private void execute() throws Exception {
        Path temp = Files.createTempDirectory("worldline-recompile-defect-test-");
        try {
            Path official = compile(temp, "official", "Sample", OFFICIAL_SOURCE);
            Path recompiled = compile(temp, "recompiled", "Sample", RECOMPILED_SOURCE);
            BytecodeFpComparisons.ClassSummary left = BytecodeFpComparisons.read(Files.readAllBytes(official));
            BytecodeFpComparisons.ClassSummary right = BytecodeFpComparisons.read(Files.readAllBytes(recompiled));

            RecompileDefectCheck.MethodDiff clean = RecompileDefectCheck.compareMethod(
                    left.methods().get("benignBranch(DD)Z"), right.methods().get("benignBranch(DD)Z"));
            require(clean.error() == null && clean.flipCount() == 0,
                    "benign branch rewrite triggered false positive: " + clean);

            RecompileDefectCheck.MethodDiff overlaps = RecompileDefectCheck.compareMethod(
                    left.methods().get("overlaps(DDDD)Z"), right.methods().get("overlaps(DDDD)Z"));
            require(overlaps.error() == null && overlaps.flipCount() == 2,
                    "expected 2 double NaN flips in overlaps, got: " + overlaps);
            require(overlaps.transitions().equals(List.of("dcmpg/ifle->dcmpl/ifle", "dcmpl/iflt->dcmpg/ifge")),
                    "unexpected transitions in overlaps: " + overlaps.transitions());

            RecompileDefectCheck.MethodDiff threshold = RecompileDefectCheck.compareMethod(
                    left.methods().get("aboveThreshold(FF)Z"), right.methods().get("aboveThreshold(FF)Z"));
            require(threshold.error() == null && threshold.flipCount() == 1,
                    "expected 1 float NaN flip in aboveThreshold, got: " + threshold);

            RecompileDefectCheck.MethodDiff switched = RecompileDefectCheck.compareMethod(
                    left.methods().get("afterSwitches(IDD)Z"), right.methods().get("afterSwitches(IDD)Z"));
            require(switched.error() == null && switched.flipCount() == 1,
                    "expected 1 NaN flip after switches/wide, got: " + switched);

            verifyRatchetBehavior();
            verifyFpArithmetic(temp);
            verifyFpArithRatchet(temp);
        } finally {
            SafeTreeDelete.delete(temp);
        }
    }

    private static void verifyFpArithmetic(Path temp) throws Exception {
        Path official = compile(temp, "arith-off", "ArithSample", ARITH_OFFICIAL);
        Path recompiled = compile(temp, "arith-rec", "ArithSample", ARITH_RECOMPILED);
        BytecodeFpArithmetic.ClassSummary left = BytecodeFpArithmetic.read(Files.readAllBytes(official));
        BytecodeFpArithmetic.ClassSummary right = BytecodeFpArithmetic.read(Files.readAllBytes(recompiled));

        require(BytecodeFpArithmetic.compareMethod(
                left.methods().get("cleanMatch(ZFFDD)D"), right.methods().get("cleanMatch(ZFFDD)D")) == null,
                "clean renumbered/commutative/branch-reordered method triggered false positive");
        require(BytecodeFpArithmetic.compareMethod(
                left.methods().get("growThreshold(I)I"), right.methods().get("growThreshold(I)I")) == null,
                "final constant field inlining triggered false positive");

        BytecodeFpArithmetic.MethodDiff flame = BytecodeFpArithmetic.compareMethod(
                left.methods().get("flameDecay(FI)F"), right.methods().get("flameDecay(FI)F"));
        require(flame != null && "constant-unfolding".equals(flame.kind())
                && flame.officialExpr().contains("0x3f87ae15") && flame.recompiledExpr().contains("0x42d40000"),
                "TextureFlamesFX constant-unfolding not caught: " + flame);

        BytecodeFpArithmetic.MethodDiff addAssoc = BytecodeFpArithmetic.compareMethod(
                left.methods().get("stepHeight(FD)F"), right.methods().get("stepHeight(FD)F"));
        require(addAssoc != null && "fp-reassociation".equals(addAssoc.kind()),
                "Entity.moveEntity add reassociation not caught: " + addAssoc);

        BytecodeFpArithmetic.MethodDiff mulAssoc = BytecodeFpArithmetic.compareMethod(
                left.methods().get("leafScale(DFF)D"), right.methods().get("leafScale(DFF)D"));
        require(mulAssoc != null && "fp-reassociation".equals(mulAssoc.kind()),
                "WorldGenBigTree mul reassociation not caught: " + mulAssoc);

        BytecodeFpArithmetic.MethodDiff lit = BytecodeFpArithmetic.compareMethod(
                left.methods().get("literalDrift(F)F"), right.methods().get("literalDrift(F)F"));
        require(lit != null && "literal-precision".equals(lit.kind())
                && lit.officialExpr().contains("0x3f87ae15") && lit.recompiledExpr().contains("0x3f87ae14"),
                "literal-precision drift not caught: " + lit);

        BytecodeFpArithmetic.MethodDiff fieldDiff = BytecodeFpArithmetic.compareFieldConstants(
                left.finalFpConstants(), right.finalFpConstants());
        require(fieldDiff != null && "literal-precision".equals(fieldDiff.kind()),
                "static final constant field precision drift not caught: " + fieldDiff);
    }

    private static void verifyFpArithRatchet(Path temp) throws Exception {
        RecompileFpArithAudit.Site site = new RecompileFpArithAudit.Site("1.2.5", "client", "nh",
                "net/minecraft/src/TextureFlamesFX", "onTick()V", "constant-unfolding", "off", "rec");
        RecompileFpArithAudit.Site extra = new RecompileFpArithAudit.Site("b1.7.3", "server", "lq",
                "net/minecraft/src/Entity", "moveEntity(DDD)V", "fp-reassociation", "a", "b");
        RecompileFpArithAudit.Site changed = new RecompileFpArithAudit.Site("1.2.5", "client", "nh",
                "net/minecraft/src/TextureFlamesFX", "onTick()V", "op-sequence-diff", "off", "rec2");
        require(RecompileFpArithAudit.verifyRatchet(List.of(site), List.of(site)).isEmpty(), "exact match failed");
        require(RecompileFpArithAudit.verifyRatchet(List.of(site, extra), List.of(site)).size() == 1,
                "new FP arithmetic site not caught");
        require(RecompileFpArithAudit.verifyRatchet(List.of(changed), List.of(site)).size() == 1,
                "changed FP arithmetic site not caught");
        require(RecompileFpArithAudit.verifyRatchet(List.of(), List.of(site)).size() == 1,
                "fixed FP arithmetic site not caught");
        Path tsv = temp.resolve("arith.tsv");
        Files.writeString(tsv, RecompileFpArithAudit.HEADER + "\n" + site.toTsvRow() + "\n" + extra.toTsvRow() + "\n",
                StandardCharsets.UTF_8);
        require(RecompileFpArithAudit.loadBaseline(tsv).size() == 2, "valid baseline failed to load");
        Files.writeString(tsv, RecompileFpArithAudit.HEADER + "\n" + extra.toTsvRow() + "\n" + site.toTsvRow() + "\n",
                StandardCharsets.UTF_8);
        boolean rejected = false;
        try { RecompileFpArithAudit.loadBaseline(tsv); } catch (IllegalStateException expected) { rejected = true; }
        require(rejected, "unsorted baseline was not rejected");
    }

    private static void verifyRatchetBehavior() {
        Map<String, Integer> baseline = Map.of("server.A#m()Z", 2);
        require(RecompileDefectCheck.verifyRatchet(Map.of("server.A#m()Z", 2), baseline).isEmpty(),
                "matching baseline failed");
        List<String> added = RecompileDefectCheck.verifyRatchet(
                Map.of("server.A#m()Z", 2, "server.B#n()Z", 1), baseline);
        require(added.size() == 1 && added.get(0).contains("new FP NaN-flip"), "new defect not caught: " + added);
        List<String> grew = RecompileDefectCheck.verifyRatchet(Map.of("server.A#m()Z", 3), baseline);
        require(grew.size() == 1 && grew.get(0).contains("count grew"), "growing defect not caught: " + grew);
        List<String> shrank = RecompileDefectCheck.verifyRatchet(Map.of("server.A#m()Z", 1), baseline);
        require(shrank.size() == 1 && shrank.get(0).contains("shrank"), "shrunk defect not caught: " + shrank);
        List<String> fixed = RecompileDefectCheck.verifyRatchet(Map.of(), baseline);
        require(fixed.size() == 1 && fixed.get(0).contains("fixed FP NaN-flip"), "fixed defect not caught: " + fixed);
    }

    private static Path compile(Path temp, String label, String className, String source) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        require(compiler != null, "JDK compiler unavailable");
        Path srcDir = Files.createDirectories(temp.resolve(label + "-src"));
        Path outDir = Files.createDirectories(temp.resolve(label + "-bin"));
        Path javaFile = srcDir.resolve(className + ".java");
        Files.writeString(javaFile, source, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", outDir.toString(), javaFile.toString());
        require(exit == 0, "fixture compilation failed for " + label);
        return outDir.resolve(className + ".class");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static final String OFFICIAL_SOURCE = """
            public final class Sample {
                public static boolean benignBranch(double a, double b) {
                    if (a <= b) return false;
                    return true;
                }
                public static boolean overlaps(double minA, double maxA, double minB, double maxB) {
                    if (maxB <= minA || minB >= maxA) return false;
                    return true;
                }
                public static boolean aboveThreshold(float x, float limit) {
                    return !(x < limit);
                }
                public static boolean afterSwitches(int mode, double a, double b) {
                    int acc = 0;
                    switch (mode) {
                        case 0: acc += 1; break;
                        case 1: acc += 2; break;
                        case 2: acc += 3; break;
                        default: acc += 4; break;
                    }
                    switch (mode) {
                        case 10: acc += 300; break;
                        case 1000: acc += 500; break;
                        default: acc += 1; break;
                    }
                    if (a + acc <= b) return false;
                    return true;
                }
            }
            """;

    private static final String RECOMPILED_SOURCE = """
            public final class Sample {
                public static boolean benignBranch(double a, double b) {
                    if (a <= b) {
                        return false;
                    } else {
                        return true;
                    }
                }
                public static boolean overlaps(double minA, double maxA, double minB, double maxB) {
                    return maxB > minA && minB < maxA;
                }
                public static boolean aboveThreshold(float x, float limit) {
                    return x >= limit;
                }
                public static boolean afterSwitches(int mode, double a, double b) {
                    int acc = 0;
                    switch (mode) {
                        case 0: acc += 1; break;
                        case 1: acc += 2; break;
                        case 2: acc += 3; break;
                        default: acc += 4; break;
                    }
                    switch (mode) {
                        case 10: acc += 300; break;
                        case 1000: acc += 500; break;
                        default: acc += 1; break;
                    }
                    return a + acc > b;
                }
            }
            """;

    private static final String ARITH_OFFICIAL = """
            public final class ArithSample {
                public static final double FIELD_K = 0.328D;
                private final float growFactor;
                public ArithSample() { this.growFactor = 0.75F; }
                public int growThreshold(int cap) { return (int) ((float) cap * this.growFactor); }
                public static double cleanMatch(boolean flag, float a, float b, double x, double y) {
                    float s = a + b;
                    if (flag) return (double) (s * 0.5F) + (x * y);
                    return (double) (b * a) + (y + x);
                }
                public static float flameDecay(float sum, int count) {
                    return sum / ((float) count * 1.0600001F);
                }
                public static float stepHeight(float ySize, double step) {
                    return (float) ((double) ySize + (step + 0.01D));
                }
                public static double leafScale(double scale, float f, float r) {
                    return scale * ((double) f * ((double) r + 0.328D));
                }
                public static float literalDrift(float x) { return x * 1.0600001F; }
            }
            """;

    private static final String ARITH_RECOMPILED = """
            public final class ArithSample {
                public static final double FIELD_K = 0.32800000000000007D;
                private final float growFactor = 0.75F;
                public int growThreshold(int cap) { return (int) ((float) cap * this.growFactor); }
                public static double cleanMatch(boolean flag, float a, float b, double x, double y) {
                    float sum = b + a;
                    if (!flag) return (double) (a * b) + (x + y);
                    return (y * x) + (double) (0.5F * sum);
                }
                public static float flameDecay(float sum, int count) {
                    return sum / ((float) count * 0.1F * 0.1F * 106.0F);
                }
                public static float stepHeight(float ySize, double step) {
                    return (float) ((double) ySize + step + 0.01D);
                }
                public static double leafScale(double scale, float f, float r) {
                    return scale * (double) f * ((double) r + 0.328D);
                }
                public static float literalDrift(float x) { return x * 1.06F; }
            }
            """;
}
