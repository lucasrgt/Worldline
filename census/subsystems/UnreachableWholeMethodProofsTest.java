import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed fixtures for {@link UnreachableSlotRanges} and {@link UnreachableRepeatProofs}.
 * Every {@code open} method holds a test that some number does pass or fail, so it must keep all its branches.
 */
final class UnreachableWholeMethodProofsTest {
    private UnreachableWholeMethodProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(compile(temp)).findings();
        expect(f, "preview", "whole-method:from-start", 2);
        expect(f, "heldBack", "whole-method", 1);
        expect(f, "narrowed", "whole-method", 1);
        expect(f, "remainder", "whole-method", 1); // an older rule proves the masked one
        expect(f, "level", "asked-before:SEVERE", 1);
        expect(f, "scanTwice", "scanned-before:slot", 1);
        for (String key : f.keySet())
            if (key.startsWith("branch\tWm#open"))
                throw new IllegalStateException("a live branch is called dead: " + f.get(key));
    }

    private static void expect(Map<String, UnreachableAnalyzer.Finding> findings, String method, String proof,
            int count) {
        long found = findings.values().stream().filter(x -> x.obfTarget().startsWith("Wm#" + method + "(")
                && x.proof().startsWith("dead-branch:int-range:" + proof)).count();
        if (found != count)
            throw new IllegalStateException(method + ": " + found + " of " + count + " branches proved: " + findings);
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
        Path bin = Files.createDirectories(temp.resolve("wm-bin"));
        Path file = Files.createDirectories(temp.resolve("wm-src")).resolve("Wm.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        if (exit != 0) throw new IllegalStateException("whole-method fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(bin.resolve("Wm.class")));
        map.put(info.name(), info);
        return map;
    }

    private static final String SOURCE = """
            import java.util.logging.Level;
            public final class Wm {
                static int count;
                public static void main(String[] args) {
                    int n = args.length;
                    int[] d = new int[n];
                    count += preview(n) + heldBack(n) + narrowed(n) + remainder(n) + scanTwice(d)
                            + openSum(n) + openCall(n) + openFar(n) + openLoop(n) + openHeld(n) + openScan(d)
                            + openFlag(d) + openExit(d) + openSmall(n);
                    level(Level.parse(args[0]));
                    openLevel(Level.parse(args[0]));
                }
                static int preview(int x) {
                    int start = x * 16, end = start + 16, n = 0;
                    for (int i = end - 1; i >= start; --i) {
                        int in = i - start;
                        for (int y = 0; y < 128; ++y) {
                            int at = in - y + 160;
                            if (at >= 0) n++;
                            if (in <= 15) n++;
                            if (at < 170) n++;
                        }
                    }
                    return n;
                }
                static int heldBack(int a) {
                    boolean solid = true;
                    if (a == 0) solid = false;
                    if (solid) {
                        if (a == 0) return 1;
                        return 2;
                    }
                    return 3;
                }
                static int narrowed(int a) {
                    if (a > 5) {
                        int b = a - 3;
                        if (b > 2) return 1;
                        return 2;
                    }
                    return 3;
                }
                static int remainder(int a) {
                    int r = a % 6;
                    if (r < 6) count++;
                    if ((a & 7) >= 0) count++;
                    return r < 5 ? 1 : 2;
                }
                static String level(Level l) {
                    if (l == Level.INFO) return "i";
                    else if (l == Level.SEVERE) return "s";
                    else if (l == Level.SEVERE) return "t";
                    return "";
                }
                static int scanTwice(int[] d) {
                    boolean clear = false;
                    for (int i = 0; i < 4; ++i) for (int j = 0; j < 4; ++j) {
                        int p = d[i + j * 4];
                        if ((p >> 24 & 255) < 128) clear = true;
                    }
                    if (!clear) {
                        for (int i = 0; i < 4; ++i) for (int j = 0; j < 4; ++j) {
                            int p = d[i + j * 4];
                            if ((p >> 24 & 255) < 128) clear = true;
                        }
                    }
                    return clear ? 1 : 0;
                }
                static int openSum(int a) {
                    if (a > 5) {
                        if (a + 1 > 0) return 1;
                        return 2;
                    }
                    return 3;
                }
                static int openCall(int a) {
                    if (a > 5) {
                        a = Math.min(a, count);
                        if (a > 4) return 1;
                    }
                    return 3;
                }
                static int openFar(int x) {
                    int start = x * 16;
                    if (start + 40 >= start) return 1;
                    return 2;
                }
                static int openLoop(int a) {
                    int n = 0;
                    for (int i = 0; i < 300; i++) {
                        if (n == 299) return i;
                        n++;
                    }
                    return n;
                }
                static int openHeld(int a) {
                    boolean solid = true;
                    if (a == 1) solid = false;
                    if (solid) {
                        if (a == 0) return 1;
                        return 2;
                    }
                    return 3;
                }
                static int openSmall(int a) {
                    int n = a / 4;
                    if (n < -536870911) return 1;
                    return -a < 0 ? 2 : 3;
                }
                static int openScan(int[] d) {
                    boolean clear = false;
                    for (int i = 0; i < 4; ++i) { int p = d[i]; if (p < 128) clear = true; d[i]--; }
                    if (!clear) {
                        for (int i = 0; i < 4; ++i) { int p = d[i]; if (p < 128) clear = true; d[i]--; }
                    }
                    return clear ? 1 : 0;
                }
                static int openFlag(int[] d) {
                    boolean clear = false;
                    int k = 0;
                    for (int i = 0; i < 4; ++i) { ++k; if (d[k] < 128) clear = true; }
                    if (!clear) {
                        for (int i = 0; i < 4; ++i) { ++k; if (d[k] < 128) clear = true; }
                    }
                    return clear ? 1 : 0;
                }
                static int openExit(int[] d) {
                    boolean clear = false;
                    for (int i = 0; i < 4; ++i) { if (d[i] < 128) clear = true; }
                    if (!clear) {
                        for (int i = 0; i < 5; ++i) { if (d[i] < 128) clear = true; }
                    }
                    return clear ? 1 : 0;
                }
                static String openLevel(Level l) {
                    if (l == Level.INFO) return "i";
                    else if (l == Level.SEVERE) return "s";
                    else if (l == Level.WARNING) return "t";
                    return "";
                }
            }
            """;
}
