import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Gate check of the branch account of the official Beta 1.7.3 JARs. Every branch is counted once: run by
 * a frozen case, proved dead in {@code unreachable.tsv}, or listed in {@code untested.tsv} with a
 * category and a reason. {@code account.tsv} holds the measured totals; the check fails when the three
 * parts do not add up, when a listed branch is also proved dead, or, with the JARs present, when a
 * listed branch is not in the bytecode.
 */
public final class UntestedLedgerCheck {
    static final String LEDGER_PATH = "census/unreachable/untested.tsv";
    static final String ACCOUNT_PATH = "census/unreachable/account.tsv";
    static final String HEADER = "side\tcategory\tobf_target\tmapped_target\tbranches\tedges\treason";
    static final String ACCOUNT_HEADER = "part\ttotal\ttested\tcopies\tcalled";
    static final String GAME = "b1.7.3";
    /** From "cannot happen in play" to "known gap"; see docs/reference/unreachable-code.md. */
    static final List<String> CATEGORIES = List.of("guard", "border", "other-side", "crafted-save",
            "host-fault", "real-window", "library", "witnessed", "rare-state");
    private static final List<String> SIDES = List.of("server", "client");
    /** The client JAR has two parts: the game, and the sound, Ogg and JSON libraries bundled with it. */
    private static final List<String> PARTS = List.of("server", "client", "library");
    static final Comparator<Row> ORDER = Comparator.comparingInt((Row r) -> SIDES.indexOf(r.side()))
            .thenComparingInt(r -> CATEGORIES.indexOf(r.category()))
            .thenComparing(Row::obfTarget).thenComparing(Row::reason);

    private UntestedLedgerCheck() { }

    record Row(String side, String category, String obfTarget, String mappedTarget, int branches,
            String edges, String reason) {
        String key() { return side + ":" + category + ":" + obfTarget; }
    }

    /**
     * {@code copies}: branches of a repeated {@code finally} block, which JaCoCo counts once. {@code called}: the
     * tested branches that only a direct call over a made-up state runs, and no play or changed save.
     */
    record Account(String part, int total, int tested, int copies, int called) { }

    public static void main(String[] arguments) {
        try {
            if (arguments.length != 0) throw new IllegalArgumentException("usage: UntestedLedgerCheck");
            execute(Path.of("").toAbsolutePath().normalize());
        } catch (Exception error) {
            System.err.println("untested ledger check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static void execute(Path root) throws IOException {
        List<Row> rows = readRows(root.resolve(LEDGER_PATH));
        List<Account> accounts = readAccounts(root.resolve(ACCOUNT_PATH));
        List<UnreachableLedgerCheck.Row> dead = UnreachableLedgerCheck.readRows(
                root.resolve(UnreachableLedgerCheck.LEDGER_PATH));
        List<String> problems = verify(rows, accounts, dead);
        int read = 0;
        for (String side : SIDES) {
            Path jar = SubsystemExtractor.officialJar(root, "games/" + GAME + "/artifacts/minecraft-" + GAME
                    + "-" + side + ".properties");
            if (jar == null || !Files.isRegularFile(jar)) continue;
            int total = accounts.stream().filter(account -> account.part().equals("server") == side.equals("server"))
                    .mapToInt(Account::total).sum();
            problems.addAll(verifyBytecode(rows, side, total, UnreachableClassFile.readJar(jar)));
            read++;
        }
        if (!problems.isEmpty())
            throw new IllegalStateException(String.join("; ", problems.subList(0, Math.min(20, problems.size()))));
        String mode = read == 0 ? "schema-only" : "bytecode-verified " + read + "/2 JARs";
        for (Account account : accounts)
            System.out.println("  branch account (" + mode + "): " + account.part() + " " + account.total() + " = "
                    + account.tested() + " tested (" + account.called() + " only by a direct call) + "
                    + deadBranches(dead, account.part()) + " dead + "
                    + listed(rows, account.part(), null) + " listed (" + listed(rows, account.part(), "rare-state")
                    + " known gaps) + " + account.copies() + " copies");
    }

    static List<String> verify(List<Row> rows, List<Account> accounts, List<UnreachableLedgerCheck.Row> dead) {
        List<String> problems = new ArrayList<>();
        Map<String, Set<String>> deadEdges = deadEdges(dead), seen = new HashMap<>();
        Row previous = null;
        for (Row row : rows) {
            if (previous != null && ORDER.compare(previous, row) >= 0)
                problems.add("unsorted or duplicate row: " + row.key());
            previous = row;
            if (!SIDES.contains(row.side()) || !CATEGORIES.contains(row.category()))
                problems.add("unknown side or category: " + row.key());
            if (row.reason().isBlank() || row.reason().length() > 120 || row.mappedTarget().isBlank())
                problems.add("a row needs a mapped target and a reason of at most 120 letters: " + row.key());
            String target = row.side() + ":" + row.obfTarget();
            boolean wholeClass = row.edges().equals("*");
            if (wholeClass == row.obfTarget().contains("#") || wholeClass != row.category().equals("library"))
                problems.add("only a library class is listed as a whole: " + row.key());
            Set<String> taken = seen.computeIfAbsent(target, key -> new TreeSet<>());
            List<String> edges = wholeClass ? List.of("*") : edges(row.edges());
            for (String edge : edges)
                if (!taken.add(edge)) problems.add("branch listed twice: " + target + "@" + edge);
            if (wholeClass ? row.branches() < 1 : row.branches() != edges.size() || edges.isEmpty())
                problems.add("branch count differs from the edges: " + row.key());
            String owner = row.side() + ":" + row.obfTarget().split("#")[0];
            if (deadEdges.containsKey(owner) || deadEdges.getOrDefault(target, Set.of()).contains("*"))
                problems.add("listed branch is in dead code: " + target);
            for (String edge : deadEdges.getOrDefault(target, Set.of()))
                if (edges.contains(edge)) problems.add("listed branch is proved dead: " + target + "@" + edge);
        }
        for (Account account : accounts) {
            int proved = deadBranches(dead, account.part()), listed = listed(rows, account.part(), null);
            if (account.tested() + proved + listed + account.copies() != account.total())
                problems.add("the " + account.part() + " account does not close: " + account.tested()
                        + " tested + " + proved + " dead + " + listed + " listed + " + account.copies()
                        + " copies is not " + account.total());
            if (account.called() < 0 || account.called() > account.tested())
                problems.add("the " + account.part() + " account has more called than tested branches");
        }
        return problems;
    }

    /** Each listed edge must name a branching instruction, and the total must be the JAR's. */
    static List<String> verifyBytecode(List<Row> rows, String side, int expected,
            Map<String, UnreachableClassFile.Cls> classes) {
        List<String> problems = new ArrayList<>();
        int total = 0;
        Map<String, Map<Integer, Integer>> outcomes = new HashMap<>();
        for (UnreachableClassFile.Cls type : classes.values()) {
            total += branches(type);
            for (UnreachableClassFile.Mth method : type.methods()) {
                Map<Integer, Integer> at = new HashMap<>();
                for (UnreachableClassFile.Insn insn : method.insns())
                    at.put(insn.pc(), outcomes(insn));
                outcomes.put(type.name() + "#" + method.name() + method.desc(), at);
            }
        }
        if (total != expected) problems.add("the " + side + " JAR has " + total + " branches, not " + expected);
        for (Row row : rows) {
            if (!row.side().equals(side)) continue;
            if (row.edges().equals("*")) {
                UnreachableClassFile.Cls type = classes.get(row.obfTarget());
                if (type == null || branches(type) < row.branches())
                    problems.add("no such class or fewer branches: " + row.key());
                continue;
            }
            Map<Integer, Integer> at = outcomes.getOrDefault(row.obfTarget(), Map.of());
            for (String edge : edges(row.edges())) {
                String[] parts = edge.split(":");
                if (at.getOrDefault(Integer.parseInt(parts[0]), 0) <= Math.max(1, Integer.parseInt(parts[1])))
                    problems.add("no such branch: " + row.key() + "@" + edge);
            }
        }
        return problems;
    }

    static int branches(UnreachableClassFile.Cls type) {
        return type.methods().stream().flatMap(method -> method.insns().stream())
                .mapToInt(UntestedLedgerCheck::outcomes).sum();
    }

    /** JaCoCo's count: a switch has one branch for each distinct target. */
    private static int outcomes(UnreachableClassFile.Insn insn) {
        if (insn.switchCases() == 0) return UnreachableClassFile.branchOutcomes(insn);
        return Math.max(2, (int) java.util.Arrays.stream(insn.branchTargets()).distinct().count());
    }

    /** Edges as {@code pc:index}: index 0 falls through (a switch: its default), 1 and up jumps. */
    static List<String> edges(String text) {
        List<String> edges = new ArrayList<>();
        for (String token : text.split(" ")) {
            if (!token.matches("\\d+:\\d+(,\\d+)*")) throw new IllegalStateException("bad edge: " + token);
            String pc = token.substring(0, token.indexOf(':'));
            for (String index : token.substring(pc.length() + 1).split(",")) edges.add(pc + ":" + index);
        }
        return edges;
    }

    /** Proved edges by {@code side:target}; "*" stands for a whole class or method. */
    private static Map<String, Set<String>> deadEdges(List<UnreachableLedgerCheck.Row> dead) {
        Map<String, Set<String>> edges = new HashMap<>();
        for (UnreachableLedgerCheck.Row row : dead) {
            if (!row.game().equals(GAME)) continue;
            String target = row.obfTarget(), edge = "*";
            int at = target.indexOf('@');
            if (at >= 0) {
                if (row.kind().equals("handler")) continue;
                edge = target.substring(at + 1) + (row.proof().contains("never-taken") ? ":1" : ":0");
                target = target.substring(0, at);
            }
            edges.computeIfAbsent(row.side() + ":" + target, key -> new TreeSet<>()).add(edge);
        }
        return edges;
    }

    static int deadBranches(List<UnreachableLedgerCheck.Row> dead, String part) {
        return dead.stream().filter(row -> row.game().equals(GAME)
                && part(row.side(), row.mappedTarget()).equals(part))
                .mapToInt(UnreachableLedgerCheck.Row::deadBranches).sum();
    }

    static int listed(List<Row> rows, String part, String category) {
        return rows.stream().filter(row -> part(row.side(), row.mappedTarget()).equals(part)
                && (category == null || row.category().equals(category))).mapToInt(Row::branches).sum();
    }

    static String part(String side, String mapped) {
        return side.equals("client") && mapped.matches("(paulscode/|com/jcraft/|net/minecraft/src/J_).*")
                ? "library" : side;
    }

    static List<Row> readRows(Path path) throws IOException {
        List<Row> rows = new ArrayList<>();
        for (String[] c : table(path, HEADER, 7))
            rows.add(new Row(c[0], c[1], c[2], c[3], Integer.parseInt(c[4]), c[5], c[6]));
        return List.copyOf(rows);
    }

    static List<Account> readAccounts(Path path) throws IOException {
        List<Account> accounts = new ArrayList<>();
        for (String[] c : table(path, ACCOUNT_HEADER, 5))
            accounts.add(new Account(c[0], Integer.parseInt(c[1]), Integer.parseInt(c[2]),
                    Integer.parseInt(c[3]), Integer.parseInt(c[4])));
        if (!accounts.stream().map(Account::part).toList().equals(PARTS))
            throw new IllegalStateException("account.tsv needs the rows server, client and library");
        return List.copyOf(accounts);
    }

    private static List<String[]> table(Path path, String header, int columns) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals(header))
            throw new IllegalStateException("ledger header drifted: " + path.getFileName());
        List<String[]> rows = new ArrayList<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] row = line.split("\t", -1);
            if (row.length != columns)
                throw new IllegalStateException("bad row in " + path.getFileName() + ": " + line);
            rows.add(row);
        }
        return rows;
    }
}
