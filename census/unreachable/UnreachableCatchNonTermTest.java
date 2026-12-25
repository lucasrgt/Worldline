import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for Rule 7 (unthrowable
 * {@code catch} handlers), Rule 8 (world-border lighting non-terminating loops), and
 * {@link UnreachableLedgerCheck} schema verification for {@code handler} and
 * {@code nonterm-branch} rows.
 */
final class UnreachableCatchNonTermTest {
    private UnreachableCatchNonTermTest() { }

    static void run(Path temp) throws Exception {
        verifyCatchRules(temp);
        verifyNonTermPositive(temp);
        verifyNonTermNegative(temp);
        verifyNewKindSchema();
    }

    private static void verifyCatchRules(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> cls = UnreachableNewRulesTest.compileFixture(
                temp, "catch-rules", "CatchMain.java", CATCH_SRC);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(cls).findings();

        // Positives: empty impl, fixed static array loop, checked IOException without throw, safe newInstance
        requireHandler(f, "CatchMain#emptyCall(LIEmpty;)V@", "java/lang/Exception");
        requireHandler(f, "StaticMapFix#<clinit>()V@", "java/lang/Exception");
        requireHandler(f, "CatchMain#checkedClean(LIEmpty;)V@", "java/io/IOException");
        requireHandler(f, "CatchMain#checkedSwallowed(I)V@", "java/io/IOException");
        requireHandler(f, "SignFix#make()Ljava/lang/Object;@", "java/lang/Exception");

        // Negatives (fail-closed): Throwable, Error, finally, idiv, throwing IO, Constructor.newInstance
        requireNoHandler(f, "CatchMain#catchThrowable");
        requireNoHandler(f, "CatchMain#catchError");
        requireNoHandler(f, "CatchMain#withFinally");
        requireNoHandler(f, "CatchMain#withDiv");
        requireNoHandler(f, "CatchMain#checkedThrows");
        requireNoHandler(f, "CatchMain#reflectThrows");
    }

    private static void verifyNonTermPositive(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> cls = UnreachableNewRulesTest.compileFixture(
                temp, "nt-pos", "BorderSrvMain.java", NONTERM_BASE + NONTERM_SRV);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(cls).findings();
        long count = f.values().stream()
                .filter(x -> "nonterm-branch".equals(x.kind())
                        && x.obfTarget().startsWith("BorderWorld#canSee(III)Z@")
                        && x.proof().startsWith("nonterm-branch:border-light-loop:BorderWorld#drain()Z:R=32000000:"))
                .count();
        if (count != 4) {
            throw new IllegalStateException("expected 4 nonterm-branch guards on BorderWorld, got "
                    + count + ": " + f);
        }
    }

    private static void verifyNonTermNegative(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> cls = UnreachableNewRulesTest.compileFixture(
                temp, "nt-neg", "BorderCliMain.java", NONTERM_BASE + NONTERM_CLI);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(cls).findings();
        boolean any = f.values().stream().anyMatch(x -> "nonterm-branch".equals(x.kind()));
        if (any) throw new IllegalStateException("non-looping client falsely flagged nonterm: " + f);
    }

    private static void verifyNewKindSchema() {
        var hOk = new UnreachableLedgerCheck.Row("b1.7.3", "server", "handler",
                "a#m()V@10", "A#m()V@10", 0, 0, "dead-handler:unthrowable-catch:java/lang/Exception");
        var ntOk = new UnreachableLedgerCheck.Row("b1.7.3", "server", "nonterm-branch",
                "a#m(III)Z@3", "A#m(III)Z@3", 0, 1,
                "nonterm-branch:border-light-loop:a#f()Z:R=32000000:never-taken");
        if (!UnreachableLedgerCheck.verify(List.of(hOk, ntOk), Map.of()).isEmpty()) {
            throw new IllegalStateException("valid handler/nonterm-branch rows rejected");
        }
        var hBad = new UnreachableLedgerCheck.Row("b1.7.3", "server", "handler",
                "a#m()V@10", "A#m()V@10", 1, 0, "dead-handler:unthrowable-catch:java/lang/Exception");
        if (UnreachableLedgerCheck.verify(List.of(hBad), Map.of()).isEmpty()) {
            throw new IllegalStateException("handler with dead_methods=1 not rejected");
        }
        var ntBad = new UnreachableLedgerCheck.Row("b1.7.3", "server", "nonterm-branch",
                "a#m(III)Z@3", "A#m(III)Z@3", 0, 0,
                "nonterm-branch:border-light-loop:a#f()Z:R=32000000:never-taken");
        if (UnreachableLedgerCheck.verify(List.of(ntBad), Map.of()).isEmpty()) {
            throw new IllegalStateException("nonterm-branch with dead_branches=0 not rejected");
        }
        var ntBadProof = new UnreachableLedgerCheck.Row("b1.7.3", "server", "nonterm-branch",
                "a#m(III)Z@3", "A#m(III)Z@3", 0, 1, "dead-branch:const-literal:0:always-taken");
        if (UnreachableLedgerCheck.verify(List.of(ntBadProof), Map.of()).isEmpty()) {
            throw new IllegalStateException("nonterm-branch with dead-branch proof not rejected");
        }
    }

    private static void requireHandler(Map<String, UnreachableAnalyzer.Finding> f, String pre, String ex) {
        if (f.values().stream().noneMatch(x -> "handler".equals(x.kind())
                && x.obfTarget().startsWith(pre)
                && ("dead-handler:unthrowable-catch:" + ex).equals(x.proof()))) {
            throw new IllegalStateException("missed handler " + pre + " " + ex + ": " + f);
        }
    }

    private static void requireNoHandler(Map<String, UnreachableAnalyzer.Finding> f, String pre) {
        if (f.values().stream().anyMatch(x -> "handler".equals(x.kind()) && x.obfTarget().startsWith(pre))) {
            throw new IllegalStateException("falsely dead handler on " + pre + ": " + f);
        }
    }

    private static final String CATCH_SRC = """
            import java.io.*;

            public class CatchMain {
                public static void main(String[] args) throws IOException {
                    int n = args.length;
                    IEmpty e = new EmptyImpl();
                    emptyCall(e);
                    checkedClean(e);
                    SignFix sf = new SignFix(SafeTile.class);
                    System.out.println(StaticMapFix.map[n & 255]);
                    System.out.println(sf.make());
                    catchThrowable(e);
                    catchError(e);
                    withFinally(e);
                    withDiv(n);
                    checkedThrows(n);
                    checkedSwallowed(n);
                    reflectThrows(ThrowingTile.class);
                }
                static void emptyCall(IEmpty e) {
                    try { e.noop(); } catch (Exception ex) { ex.printStackTrace(); }
                }
                static void checkedClean(IEmpty e) {
                    try { e.noop(); } catch (IOException ex) { ex.printStackTrace(); }
                }
                static void checkedSwallowed(int n) {
                    try { swallowIo(n); } catch (IOException ex) { ex.printStackTrace(); }
                }
                static void swallowIo(int n) throws IOException {
                    if (n < 0) throw new IllegalStateException("rt");
                    try { maybeThrow(n); } catch (Exception ex) { ex.printStackTrace(); }
                }
                static void catchThrowable(IEmpty e) {
                    try { e.noop(); } catch (Throwable t) { t.printStackTrace(); }
                }
                static void catchError(IEmpty e) throws IOException {
                    try { e.noop(); } catch (Error err) { err.printStackTrace(); }
                }
                static void withFinally(IEmpty e) throws IOException {
                    try { e.noop(); } finally { System.out.println(1); }
                }
                static void withDiv(int n) {
                    try { System.out.println(100 / n); } catch (Exception ex) { ex.printStackTrace(); }
                }
                static void checkedThrows(int n) {
                    try { maybeThrow(n); } catch (IOException ex) { ex.printStackTrace(); }
                }
                static void maybeThrow(int n) throws IOException {
                    if (n == 0) throw new IOException("io");
                }
                static void reflectThrows(Class<?> c) {
                    try { c.getConstructor().newInstance(); } catch (Exception ex) { ex.printStackTrace(); }
                }
                public static class SafeTile { public SafeTile() { } }
                public static class ThrowingTile {
                    public ThrowingTile() { throw new IllegalArgumentException("boom"); }
                }
            }

            interface IEmpty { void noop() throws IOException; }
            class EmptyImpl implements IEmpty { public void noop() { } }

            class StaticMapFix {
                static byte[] map = new byte[256];
                static {
                    try {
                        for (int i = 0; i < 256; i++) map[i] = (byte) i;
                    } catch (Exception ex) { ex.printStackTrace(); }
                }
            }

            class SignFix {
                private Class<?> cls;
                SignFix(Class<?> c) { this.cls = c; }
                Object make() {
                    try { return this.cls.newInstance(); }
                    catch (Exception ex) { throw new RuntimeException(ex); }
                }
            }
            """;

    private static final String NONTERM_BASE = """
            import java.util.*;

            enum LightKind {
                Sky(15), Block(0);
                final int def;
                LightKind(int d) { this.def = d; }
            }

            class LightBox {
                final LightKind kind;
                int x, y, z;
                LightBox(LightKind k, int x, int y, int z) { this.kind = k; this.x = x; this.y = y; this.z = z; }
                void step(BorderWorld w) {
                    int cur = w.getLight(this.kind, x, y, z);
                    int blk = w.getBlock(x, y, z);
                    int sky = 0;
                    if (this.kind == LightKind.Sky) {
                        if (w.canSee(x, y, z)) sky = 15;
                    }
                    int next = blk == 0 ? sky : 0;
                    if (cur != next) {
                        w.setLight(this.kind, x, y, z, next);
                        w.neighborChanged(this.kind, x, y + 1, z, next);
                    }
                }
            }

            class BorderWorld {
                List<LightBox> queue = new ArrayList<>();
                boolean canSee(int x, int y, int z) {
                    if (x >= -32000000 && z >= -32000000 && x < 32000000 && z <= 32000000) {
                        return y >= 64;
                    }
                    return false;
                }
                int getBlock(int x, int y, int z) {
                    if (x >= -32000000 && z >= -32000000 && x < 32000000 && z <= 32000000) {
                        return y == 0 ? 1 : 0;
                    }
                    return 0;
                }
                int getLight(LightKind k, int x, int y, int z) {
                    if (x >= -32000000 && z >= -32000000 && x < 32000000 && z <= 32000000) {
                        return 0;
                    }
                    return k.def;
                }
                void setLight(LightKind k, int x, int y, int z, int v) {
                    if (x >= -32000000 && z >= -32000000 && x < 32000000 && z <= 32000000) {
                        System.out.println(v);
                    }
                }
                void neighborChanged(LightKind k, int x, int y, int z, int v) {
                    if (k == LightKind.Sky) {
                        if (canSee(x, y, z)) v = 15;
                    }
                    if (getLight(k, x, y, z) != v) {
                        schedule(k, x, y, z, x, y, z);
                    }
                }
                void schedule(LightKind k, int x0, int y0, int z0, int x1, int y1, int z1) {
                    queue.add(new LightBox(k, x0, y0, z0));
                }
                boolean drain() {
                    if (queue.isEmpty()) return false;
                    queue.remove(queue.size() - 1).step(this);
                    return !queue.isEmpty();
                }
            }
            """;

    private static final String NONTERM_SRV = """
            public class BorderSrvMain {
                public static void main(String[] args) {
                    BorderWorld w = new BorderWorld();
                    w.schedule(LightKind.Sky, args.length, 64, 0, args.length, 64, 0);
                    while (w.drain()) { }
                }
            }
            """;

    private static final String NONTERM_CLI = """
            public class BorderCliMain {
                public static void main(String[] args) {
                    BorderWorld w = new BorderWorld();
                    w.schedule(LightKind.Sky, args.length, 64, 0, args.length, 64, 0);
                    w.drain();
                }
            }
            """;
}
