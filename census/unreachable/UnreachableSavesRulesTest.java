import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for sequential integer-range
 * tautologies, loop-scoped bitmask-arg bounds across reused local slots, two-arm diamond
 * constructor initialization, throw-guarded constructor writes, and {@code dup2_x1} stack stepping.
 */
final class UnreachableSavesRulesTest {
    private UnreachableSavesRulesTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes =
                UnreachableNewRulesTest.compileFixture(temp, "saves-rules", "SavesRulesMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 1. Sequential int-range tautology (x >= 0 || x < 128) vs valid live conjunction (x >= 0 && x < 128)
        UnreachableNewRulesTest.assertBranch(f, "RangeFix#tautology(I)I", "int-range:seq-slot");
        UnreachableNewRulesTest.assertNone(f, "RangeFix#liveBounds(I)I");

        // 2. Loop-scoped bitmask arg when the loop counter local slot is reused after the loop
        UnreachableNewRulesTest.assertBranch(f, "LoopReuseFix#check(II)Z", "bitmask-range:arg0in[0,31]");
        UnreachableNewRulesTest.assertBranch(f, "LoopReuseFix#check(II)Z", "bitmask-range:arg1in[0,31]");
        UnreachableNewRulesTest.assertNone(f, "LoopReuseFix#mutated(I)Z");

        // 3. Two-arm diamond non-null ctor init (if (s == null) this.name = ""; else this.name = s)
        UnreachableNewRulesTest.assertBranch(f, "DiamondTag#isNull()Z",
                "nonnull-field:DiamondTag#name:Ljava/lang/String;");
        UnreachableNewRulesTest.assertNone(f, "HalfDiamondTag#isNull()Z");

        // 4. Throw-guarded ctor field write (this.val = s; if (s == null) throw IAE) vs caught throw
        UnreachableNewRulesTest.assertBranch(f, "ThrowTag#isNull()Z",
                "nonnull-field:ThrowTag#val:Ljava/lang/String;");
        UnreachableNewRulesTest.assertNone(f, "CaughtThrowTag#isNull()Z");

        // 5. dup2_x1 in caller does not poison non-null field flow
        UnreachableNewRulesTest.assertBranch(f, "Dup2Holder#isMissing()Z",
                "nonnull-field:Dup2Holder#ref:Ljava/lang/Object;");
    }

    private static final String SOURCE = """
            public class SavesRulesMain {
                public static void main(String[] args) {
                    int n = args.length;
                    System.out.println(RangeFix.tautology(n - 5) + RangeFix.liveBounds(n - 5));
                    LoopReuseFix lr = new LoopReuseFix();
                    System.out.println(lr.drive(n) + (lr.driveMutated(n) ? 1 : 0));
                    String maybe = n == 0 ? null : args[0];
                    DiamondTag dt = new DiamondTag(maybe);
                    dt.setName(maybe);
                    HalfDiamondTag ht = new HalfDiamondTag(maybe);
                    ThrowTag tt = new ThrowTag(maybe);
                    CaughtThrowTag ct = new CaughtThrowTag(maybe);
                    Dup2Caller dc = new Dup2Caller(new Object());
                    System.out.println((dt.isNull() ? 1 : 0) + (ht.isNull() ? 2 : 0)
                            + (tt.isNull() ? 4 : 0) + (ct.isNull() ? 8 : 0)
                            + (dc.holder.isMissing() ? 16 : 0) + dc.acc);
                }
            }

            class RangeFix {
                static int tautology(int x) {
                    if (x >= 0 || x < 128) return 1;
                    return 0;
                }
                static int liveBounds(int x) {
                    if (x >= 0 && x < 128) return 1;
                    return 0;
                }
            }

            class LoopReuseFix {
                boolean check(int x, int z) { return x < 0 || x >= 32 || z < 0 || z >= 32; }
                boolean mutated(int z) { return z < 0 || z >= 32; }
                int drive(int n) {
                    int sum = 0;
                    for (int x = 0; x < 32; x++) {
                        for (int z = 0; z < 32; z++) {
                            if (!check(x, z)) sum++;
                        }
                        int reused = n * 3;
                        if (reused > 10) sum += reused;
                    }
                    return sum;
                }
                boolean driveMutated(int n) {
                    boolean any = false;
                    for (int z = 0; z < 32; z++) {
                        if (n > 5) z = n;
                        any |= mutated(z);
                    }
                    return any;
                }
            }

            class DiamondTag {
                String name;
                DiamondTag(String s) {
                    if (s == null) this.name = ""; else this.name = s;
                }
                void setName(String s) {
                    if (s == null) this.name = ""; else this.name = s;
                }
                boolean isNull() { return this.name == null; }
            }

            class HalfDiamondTag {
                String name;
                HalfDiamondTag(String s) {
                    if (s != null) this.name = s;
                }
                boolean isNull() { return this.name == null; }
            }

            class ThrowTag {
                String val;
                ThrowTag(String s) {
                    this.val = s;
                    if (s == null) throw new IllegalArgumentException("null");
                }
                boolean isNull() { return this.val == null; }
            }

            class CaughtThrowTag {
                String val;
                CaughtThrowTag(String s) {
                    try {
                        this.val = s;
                        if (s == null) throw new IllegalArgumentException("null");
                    } catch (IllegalArgumentException ignored) { }
                }
                boolean isNull() { return this.val == null; }
            }

            class Dup2Holder {
                final Object ref;
                Dup2Holder(Object r) { this.ref = r; }
                boolean isMissing() { return this.ref == null; }
            }

            class Dup2Caller {
                long acc = 1L;
                final Dup2Holder holder;
                Dup2Caller(Object r) {
                    this.acc += 5L;
                    this.holder = new Dup2Holder(r);
                }
            }
            """;
}
