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
        } finally {
            SafeTreeDelete.delete(temp);
        }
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
}
