import java.util.ArrayList;
import java.util.List;

/** Self-tests of {@link UntestedLedgerCheck}: the account closes, and each kind of wrong row is refused. */
public final class UntestedLedgerCheckTest {
    private static final String TARGET = "ab#a(I)V";

    private UntestedLedgerCheckTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        var guard = row("server", "guard", TARGET, 2, "4:0 9:1");
        var gap = row("server", "rare-state", TARGET, 1, "9:0");
        var library = row("client", "library", "lib/Decoder", 7, "*");
        accepts(List.of(guard, gap, library), 7);
        refuses(List.of(guard, gap, library), 8, "does not close");
        refuses(List.of(gap, guard, library), 7, "unsorted");
        refuses(List.of(row("server", "guard", TARGET, 3, "4:0 9:1"), library), 7, "differs from the edges");
        refuses(List.of(guard, row("server", "rare-state", TARGET, 1, "9:1"), library), 7, "listed twice");
        refuses(List.of(row("server", "guard", TARGET, 3, "4:0 9:1 12:1"), library), 7, "proved dead");
        refuses(List.of(row("server", "guard", "zz#b()V", 3, "1:0,1 5:0"), library), 7, "in dead code");
        refuses(List.of(row("server", "unknown", TARGET, 3, "4:0,1 9:1"), library), 7, "unknown side or category");
        refuses(List.of(row("server", "guard", "ab", 3, "*"), library), 7, "only a library class");
        try {
            UntestedLedgerCheck.edges("4");
            throw new IllegalStateException("accepted an edge without an index");
        } catch (IllegalStateException expected) {
            require(expected.getMessage().startsWith("bad edge"), expected.getMessage());
        }
        System.out.println("  untested ledger self-test: passed");
    }

    private static UntestedLedgerCheck.Row row(String side, String category, String target, int branches,
            String edges) {
        return new UntestedLedgerCheck.Row(side, category, target,
                side.equals("client") ? "paulscode/Mapped" : "Mapped",
                branches, edges, "a reason");
    }

    /** The server has 3 listed and 4 dead branches; one more is a copy. */
    private static List<String> verify(List<UntestedLedgerCheck.Row> rows, int listedAndDead) {
        var accounts = List.of(new UntestedLedgerCheck.Account("server", 101 + listedAndDead, 100, 1, 7),
                new UntestedLedgerCheck.Account("client", 10, 10, 0, 0),
                new UntestedLedgerCheck.Account("library", 17, 10, 0, 0));
        var dead = new ArrayList<UnreachableLedgerCheck.Row>();
        dead.add(dead("class", "zz", 3, "dead-class:rta-unreachable"));
        dead.add(dead("branch", TARGET + "@12", 1, "dead-branch:const-field-zero:ab#c:Z:never-taken"));
        return UntestedLedgerCheck.verify(rows, accounts, dead);
    }

    private static UnreachableLedgerCheck.Row dead(String kind, String target, int branches, String proof) {
        return new UnreachableLedgerCheck.Row("b1.7.3", "server", kind, target, "Mapped", 0, branches, proof);
    }

    private static void accepts(List<UntestedLedgerCheck.Row> rows, int listedAndDead) {
        List<String> problems = verify(rows, listedAndDead);
        require(problems.isEmpty(), "refused a valid ledger: " + problems);
    }

    private static void refuses(List<UntestedLedgerCheck.Row> rows, int listedAndDead, String reason) {
        List<String> problems = verify(rows, listedAndDead);
        require(problems.stream().anyMatch(problem -> problem.contains(reason)),
                "accepted (" + reason + "): " + problems);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
