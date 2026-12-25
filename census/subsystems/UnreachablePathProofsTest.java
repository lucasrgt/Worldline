import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed fixtures for {@link UnreachablePathProofs}. Each {@code asks} method has a side
 * that no way takes. Each {@code open} method looks alike, but something between the two questions can change
 * the answer, so it must keep all its branches.
 */
final class UnreachablePathProofsTest {
    private UnreachablePathProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableAnalyzer.Finding> found = UnreachableAnalyzer.analyze(compile(temp)).findings();
        for (String method : new String[] {"asksTaken", "asksPair", "asksClamp", "asksCode", "asksOwn", "asksCall"}) {
            long count = found.values().stream().filter(x -> x.obfTarget().startsWith("Pp#" + method + "(")
                    && x.proof().startsWith("dead-branch:one-path:")).count();
            if (count != (method.equals("asksPair") ? 3 : 1))
                throw new IllegalStateException(method + ": " + count + " branches proved: " + found);
        }
        for (Map.Entry<String, UnreachableAnalyzer.Finding> each : found.entrySet())
            if (each.getKey().startsWith("branch\tPp#open"))
                throw new IllegalStateException("a live branch is called dead: " + each.getValue());
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
        Path bin = Files.createDirectories(temp.resolve("pp-bin"));
        Path file = Files.createDirectories(temp.resolve("pp-src")).resolve("Pp.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        if (exit != 0) throw new IllegalStateException("one-path fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(bin)) {
            for (Path each : files.sorted().toList()) {
                UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(each));
                map.put(info.name(), info);
            }
        }
        return map;
    }

    private static final String SOURCE = """
            public final class Pp {
                static final class Box { int size; Box next; Box(int size) { this.size = size; } }
                static Box shared;
                static int count;
                public static void main(String[] args) {
                    int n = args.length;
                    Box a = new Box(n), b = n > 3 ? a : new Box(n * 7);
                    if (n > 5) { shared = a; a.next = b; }
                    if (n > 8) b = null;
                    if (n > 7) a = null;
                    count += asksTaken(a, n) + asksPair(a, b) + asksClamp(n * 0.1F) + asksCode(args[0]) + asksOwn(n)
                            + asksCall(a, n) + openCall(a, n) + openOther(a, b, n) + openShared(a, n)
                            + openPair(a, b) + openClamp(n * 0.1F) + openCode(args[0]) + openOwn(n)
                            + openWrap(n) + openLoop(a) + openCaught(a, args);
                }
                static int asksTaken(Box box, int n) {
                    if (box.size <= n) return 0;
                    box.size -= n;
                    if (box.size == 0) box.next = null;
                    return 1;
                }
                static int asksPair(Box a, Box b) {
                    if (a == null && b == null) return 0;
                    if (a == null || b == null) {
                        if (a == null && b != null || a != null && b == null) return 1;
                        return 2;
                    }
                    return 3;
                }
                static int asksClamp(float x) {
                    if (!(x >= 0.0F)) x = 0.0F;
                    if (x > 1.0F) x = 1.0F;
                    float y = x * 0.5F;
                    return y > 1.0F ? 1 : 0;
                }
                static int asksCode(String text) {
                    int at = "0123456789abcdef".indexOf(text.charAt(0));
                    if (at < 0 || at > 15) at = 15;
                    return at;
                }
                static int asksOwn(int n) {
                    Box box = new Box(n);
                    outside();
                    return box.size == n ? 1 : 2;
                }
                static int asksCall(Box box, int n) {
                    if (small(box, n)) return 0;
                    return box.size < n ? 1 : 2;
                }
                private static boolean small(Box box, int n) { return box.size < n; }
                static void outside() {
                    if (shared != null) shared.size = count * 3;
                }
                static int openCall(Box box, int n) {
                    if (box.size <= n) return 0;
                    outside();
                    return box.size <= n ? 1 : 2;
                }
                static int openOther(Box box, Box other, int n) {
                    if (box.size <= n) return 0;
                    other.size = n;
                    return box.size <= n ? 1 : 2;
                }
                static int openShared(Box box, int n) {
                    if (shared == null) return 0;
                    if (n > 2) shared = box.next;
                    return shared == null ? 1 : 2;
                }
                static int openPair(Box a, Box b) {
                    if (a == null && b == null) return 0;
                    return a == null ? 1 : b == null ? 2 : 3;
                }
                static int openClamp(float x) {
                    if (x < 0.0F) x = 0.0F;
                    if (x > 1.0F) x = 1.0F;
                    return x >= 0.0F ? 1 : 0;
                }
                static int openCode(String text) {
                    int at = "0123456789abcdef".indexOf(text.charAt(0));
                    if (at < 0 || at > 14) at = 14;
                    return at;
                }
                static int openOwn(int n) {
                    Box box = new Box(n);
                    if (n > 4) shared = box;
                    outside();
                    return box.size == n ? 1 : 2;
                }
                static int openWrap(int n) {
                    if (n <= 0) return 0;
                    int next = n * 65536;
                    return next < 0 ? 1 : 2;
                }
                static int openLoop(Box box) {
                    int seen = 0;
                    for (Box at = box; at != null && seen < 9; at = at.next) if (at.size > 3) seen++;
                    return seen == 0 ? 1 : 2;
                }
                static int openCaught(Box box, String[] args) {
                    int step = 0;
                    try {
                        step = 1;
                        box.size = Integer.parseInt(args[0]);
                        step = 2;
                    } catch (RuntimeException error) {
                        return step == 1 ? 1 : box.size == 0 ? 2 : 3;
                    }
                    return step;
                }
            }
            """;
}
