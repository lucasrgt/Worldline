import java.nio.file.Path;
import java.util.Map;

/**
 * Synthetic bytecode tests for the closed button-list cascade rule: the last identifier test of an
 * else-if chain is decided, the last test of plain consecutive ifs is not.
 */
final class UnreachableButtonListProofsTest {
    private UnreachableButtonListProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "button-list", "BtlMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();
        UnreachableNewRulesTest.assertBranch(f, "BtlChain#pressed(LBtlButton;)V", "BtlButton#id:I=2");
        // A matched block that runs on into the next test still carries its own identifier there.
        UnreachableNewRulesTest.assertNone(f, "BtlPlain#pressed(LBtlButton;)V");
    }

    private static final String SOURCE = """
            import java.util.ArrayList;
            import java.util.List;
            public class BtlMain {
                public static void main(String[] args) {
                    BtlScreen[] all = {new BtlChain(), new BtlPlain()};
                    for (BtlScreen s : all) { s.init(); s.click(args.length); }
                }
            }
            class BtlButton {
                public int id;
                BtlButton(int id, int x) { this.id = id; }
            }
            class BtlScreen {
                protected List controls = new ArrayList();
                void init() { }
                protected void pressed(BtlButton b) { }
                void click(int x) {
                    for (int i = 0; i < this.controls.size(); i++) {
                        BtlButton b = (BtlButton) this.controls.get(i);
                        if (x >= 0) this.pressed(b);
                    }
                }
            }
            class BtlChain extends BtlScreen {
                void init() {
                    this.controls.add(new BtlButton(1, 5));
                    this.controls.add(new BtlButton(2, 5));
                }
                protected void pressed(BtlButton b) {
                    if (b.id == 1) System.out.println("one");
                    else if (b.id == 2) System.out.println("two");
                }
            }
            class BtlPlain extends BtlScreen {
                void init() {
                    this.controls.add(new BtlButton(1, 5));
                    this.controls.add(new BtlButton(2, 5));
                }
                protected void pressed(BtlButton b) {
                    if (b.id == 1) System.out.println("one");
                    if (b.id == 2) System.out.println("two");
                }
            }
            """;
}
