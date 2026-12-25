import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Gate check and generator for the provably unreachable bytecode ledger
 * ({@code census/unreachable/unreachable.tsv}) covering official Beta 1.7.3 and Minecraft
 * 1.2.5 client and dedicated-server JARs.
 */
public final class UnreachableLedgerCheck {
    static final String LEDGER_PATH = "census/unreachable/unreachable.tsv";
    static final String HEADER =
            "game\tside\tkind\tobf_target\tmapped_target\tdead_methods\tdead_branches\tproof";
    private static final List<String> GAMES = List.of("b1.7.3", "1.2.5");
    private static final List<String> SIDES = List.of("server", "client");
    private static final List<String> KINDS = List.of(
            "class", "method", "branch", "handler", "nonterm-branch");
    private static final List<Target> TARGETS = List.of(
            new Target("b1.7.3", "server", "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
                    "local/workspaces/b1.7.3/conf/mappings.tiny", 3, 5),
            new Target("b1.7.3", "client", "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
                    "local/workspaces/b1.7.3/conf/mappings.tiny", 2, 4),
            new Target("1.2.5", "server", "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
                    "local/workspaces/1.2.5/conf/mappings.tiny", 3, 5),
            new Target("1.2.5", "client", "games/1.2.5/artifacts/minecraft-1.2.5-client.properties",
                    "local/workspaces/1.2.5/conf/mappings.tiny", 2, 4));
    static final Comparator<Row> ORDER = Comparator
            .comparingInt((Row r) -> GAMES.indexOf(r.game()))
            .thenComparingInt(r -> SIDES.indexOf(r.side()))
            .thenComparingInt(r -> KINDS.indexOf(r.kind()))
            .thenComparing(Row::obfTarget);

    private UnreachableLedgerCheck() { }

    public static void main(String[] arguments) {
        try {
            String mode = arguments.length == 0 ? "--verify" : arguments[0];
            if (arguments.length > 1) throw new IllegalArgumentException("too many arguments");
            Path root = Path.of("").toAbsolutePath().normalize();
            switch (mode) {
                case "--verify" -> execute(root, false);
                case "--strict" -> execute(root, true);
                case "--generate" -> generate(root);
                case "--summary" -> summary(root);
                default -> throw new IllegalArgumentException(
                        "usage: UnreachableLedgerCheck [--verify|--strict|--generate|--summary]");
            }
        } catch (Exception error) {
            System.err.println("unreachable ledger check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static void execute(Path root, boolean strict) throws IOException {
        List<Row> rows = readRows(root.resolve(LEDGER_PATH));
        Map<String, Path> jars = new LinkedHashMap<>();
        for (Target target : TARGETS) {
            Path jar = SubsystemExtractor.officialJar(root, target.descriptor());
            if (jar != null && Files.isRegularFile(jar)) {
                jars.put(target.key(), jar);
            } else if (strict) {
                throw new IllegalStateException("missing official JAR for --strict: " + target.key());
            }
        }
        Map<String, UnreachableAnalyzer.Result> analyzed = analyze(root, jars);
        List<String> problems = verify(rows, analyzed);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        int classes = 0, methods = 0, branches = 0, handlers = 0, nonterm = 0;
        for (Row r : rows) {
            switch (r.kind()) {
                case "class" -> classes++;
                case "method" -> methods++;
                case "handler" -> handlers++;
                case "nonterm-branch" -> nonterm++;
                default -> branches++;
            }
        }
        String mode = analyzed.isEmpty() ? "schema-only" : "bytecode-verified " + analyzed.size() + "/4 JARs";
        System.out.println("  unreachable ledger (" + mode + "): " + rows.size() + " rows ("
                + classes + " classes, " + methods + " methods, " + branches + " branch guards, "
                + handlers + " handlers, " + nonterm + " nonterm guards)");
    }

    /** Analyses each JAR on its own thread and keeps the results in the order of {@code jars}. */
    private static Map<String, UnreachableAnalyzer.Result> analyze(Path root, Map<String, Path> jars)
            throws IOException {
        Map<String, UnreachableAnalyzer.Result> analyzed = new LinkedHashMap<>();
        ExecutorService threads = Executors.newFixedThreadPool(Math.max(1, jars.size()));
        try {
            UnreachableFindingsCache cache = UnreachableFindingsCache.of(root);
            Map<String, Future<UnreachableAnalyzer.Result>> running = new LinkedHashMap<>();
            jars.forEach((key, jar) -> running.put(key, threads.submit(
                    () -> new UnreachableAnalyzer.Result(cache.findings(jar), Set.of(), Set.of()))));
            for (Map.Entry<String, Future<UnreachableAnalyzer.Result>> entry : running.entrySet()) {
                analyzed.put(entry.getKey(), entry.getValue().get());
            }
        } catch (Exception error) {
            throw error instanceof IOException io ? io
                    : new IOException("unreachable analysis failed: " + error, error);
        } finally {
            threads.shutdownNow();
        }
        return analyzed;
    }

    static List<String> verify(List<Row> rows, Map<String, UnreachableAnalyzer.Result> analyzed) {
        List<String> problems = new ArrayList<>();
        if (rows.isEmpty()) { problems.add("unreachable.tsv has no rows"); return problems; }
        Map<String, Map<String, Row>> byTarget = new LinkedHashMap<>();
        Row prev = null;
        for (Row row : rows) {
            validateSchema(row, problems);
            if (prev != null && ORDER.compare(prev, row) >= 0) {
                problems.add("unsorted or duplicate row: " + row.key());
            }
            prev = row;
            String tk = row.game() + "/" + row.side();
            if (byTarget.computeIfAbsent(tk, k -> new LinkedHashMap<>())
                    .put(row.kind() + "\t" + row.obfTarget(), row) != null) {
                problems.add("duplicate target entry: " + row.key());
            }
        }
        for (Map.Entry<String, UnreachableAnalyzer.Result> entry : analyzed.entrySet()) {
            String tk = entry.getKey();
            Map<String, Row> recorded = byTarget.getOrDefault(tk, Map.of());
            Map<String, UnreachableAnalyzer.Finding> actual = entry.getValue().findings();
            for (Map.Entry<String, Row> rec : recorded.entrySet()) {
                UnreachableAnalyzer.Finding found = actual.get(rec.getKey());
                Row r = rec.getValue();
                if (found == null) {
                    problems.add("disproved unreachable claim in " + tk + ": " + r.kind() + " "
                            + r.obfTarget() + " (" + r.mappedTarget() + ") claimed " + r.proof());
                } else if (!found.proof().equals(r.proof())) {
                    problems.add("proof mismatch in " + tk + " " + r.obfTarget() + ": ledger="
                            + r.proof() + " actual=" + found.proof());
                } else if (found.deadMethods() != r.deadMethods()
                        || found.deadBranches() != r.deadBranches()) {
                    problems.add("count mismatch in " + tk + " " + r.obfTarget() + ": ledger="
                            + r.deadMethods() + "/" + r.deadBranches() + " actual="
                            + found.deadMethods() + "/" + found.deadBranches());
                }
            }
            for (Map.Entry<String, UnreachableAnalyzer.Finding> act : actual.entrySet()) {
                if (!recorded.containsKey(act.getKey())) {
                    problems.add("unlisted provably unreachable item in " + tk + ": "
                            + act.getValue().kind() + " " + act.getValue().obfTarget()
                            + " [" + act.getValue().proof() + "]");
                }
            }
        }
        return problems;
    }

    private static void validateSchema(Row row, List<String> problems) {
        if (!GAMES.contains(row.game())) problems.add("unknown game: " + row.game());
        if (!SIDES.contains(row.side())) problems.add("unknown side: " + row.side());
        if (!KINDS.contains(row.kind())) problems.add("unknown kind: " + row.kind());
        if (row.obfTarget().isBlank() || row.mappedTarget().isBlank() || row.proof().isBlank())
            problems.add("blank field in row: " + row.key());
        if (row.deadMethods() < 0 || row.deadBranches() < 0)
            problems.add("negative counts in row: " + row.key());
        if ("method".equals(row.kind()) && row.deadMethods() != 1)
            problems.add("method row must have dead_methods=1: " + row.key());
        if ("branch".equals(row.kind()) && (row.deadMethods() != 0 || row.deadBranches() < 1))
            problems.add("branch row must have dead_methods=0 and dead_branches>=1: " + row.key());
        if ("handler".equals(row.kind()) && row.deadMethods() != 0)
            problems.add("handler row must have dead_methods=0: " + row.key());
        if ("nonterm-branch".equals(row.kind()) && (row.deadMethods() != 0 || row.deadBranches() < 1))
            problems.add("nonterm-branch row must have dead_methods=0 and dead_branches>=1: " + row.key());
        if (!validProofSyntax(row.kind(), row.proof()))
            problems.add("invalid proof syntax for " + row.key() + ": " + row.proof());
    }

    private static final List<String> BRANCH_PROOFS = List.of(
            "const-field-zero:", "const-field-init:", "dead-instanceof:", "const-nextint1:",
            "const-nextint-range:", "int-range:", "one-path:", "double-bound:", "const-call-arg:",
            "call-arg-range:", "fresh-single-use-zero:", "const-size-buffer:", "implied-can-place:",
            "byte-array-value-set:", "int-field-range:", "const-ref-field:", "arg-type:",
            "bitmask-range:", "bitmask-switch:", "nonnull-field:", "nonnull-ref:", "local-null:",
            "enum-exhaustive:", "const-null-arg:", "always-instanceof:", "subclass-only-field:",
            "const-call-ret:", "string-prefix:", "list-elem-id:", "load-excl-field:",
            "const-list-id:", "const-literal:", "const-factory-arg:");

    private static boolean validProofSyntax(String kind, String proof) {
        return switch (kind) {
            case "class" -> proof.equals("dead-class:rta-unreachable")
                    || proof.startsWith("dead-class:const-factory-arg:");
            case "method" -> proof.equals("dead-method:overridden-away")
                    || proof.equals("dead-method:rta-zero-callers");
            case "handler" -> proof.startsWith("dead-handler:unthrowable-catch:");
            case "nonterm-branch" -> proof.startsWith("nonterm-branch:border-light-loop:");
            case "branch" -> proof.startsWith("dead-branch:")
                    && BRANCH_PROOFS.stream().anyMatch(p -> proof.startsWith(p, 12));
            default -> false;
        };
    }

    private static void generate(Path root) throws IOException {
        List<Row> rows = new ArrayList<>();
        for (Target target : TARGETS) {
            Path jar = SubsystemExtractor.officialJar(root, target.descriptor());
            if (jar == null || !Files.isRegularFile(jar)) {
                throw new IllegalStateException("missing official JAR: " + target.key());
            }
            Map<String, UnreachableClassFile.Cls> classes = UnreachableClassFile.readJar(jar);
            Path tiny = root.resolve(target.tinyPath());
            SubsystemMappings mappings = Files.isRegularFile(tiny)
                    ? SubsystemMappings.parse(Files.readAllLines(tiny, StandardCharsets.UTF_8),
                            target.classCol(), target.memberCol())
                    : SubsystemMappings.empty();
            UnreachableAnalyzer.Result result = UnreachableAnalyzer.analyze(classes);
            for (UnreachableAnalyzer.Finding f : result.findings().values()) {
                String mapped = mapTarget(f.kind(), f.obfTarget(), classes, mappings);
                rows.add(new Row(target.game(), target.side(), f.kind(), f.obfTarget(), mapped,
                        f.deadMethods(), f.deadBranches(), f.proof()));
            }
        }
        rows.sort(ORDER);
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (Row r : rows) {
            out.append(r.game()).append('\t').append(r.side()).append('\t').append(r.kind())
                    .append('\t').append(r.obfTarget()).append('\t').append(r.mappedTarget())
                    .append('\t').append(r.deadMethods()).append('\t').append(r.deadBranches())
                    .append('\t').append(r.proof()).append('\n');
        }
        Files.writeString(root.resolve(LEDGER_PATH), out.toString(), StandardCharsets.UTF_8);
        System.out.println("wrote " + rows.size() + " rows to " + LEDGER_PATH);
    }

    private static String mapTarget(String kind, String obfTarget,
            Map<String, UnreachableClassFile.Cls> classes, SubsystemMappings mappings) {
        if ("class".equals(kind)) return mappings.className(obfTarget);
        String suffix = "";
        String member = obfTarget;
        int at = obfTarget.indexOf('@');
        if (at >= 0) { suffix = obfTarget.substring(at); member = obfTarget.substring(0, at); }
        int hash = member.indexOf('#');
        String owner = member.substring(0, hash);
        String sig = member.substring(hash + 1);
        int paren = sig.indexOf('(');
        String name = sig.substring(0, paren), desc = sig.substring(paren);
        String mappedName = resolveMappedMethod(owner, name, desc, classes, mappings);
        return mappings.className(owner) + "#" + mappedName + mappings.descToNamed(desc) + suffix;
    }

    private static String resolveMappedMethod(String owner, String name, String desc,
            Map<String, UnreachableClassFile.Cls> classes, SubsystemMappings mappings) {
        if ("<init>".equals(name) || "<clinit>".equals(name)) return name;
        Map<String, SubsystemClassFile.ClassInfo> stub = new LinkedHashMap<>();
        for (UnreachableClassFile.Cls c : classes.values()) {
            stub.put(c.name(), new SubsystemClassFile.ClassInfo(
                    c.access(), c.name(), c.superName(), c.interfaces(), List.of(), List.of()));
        }
        return mappings.methodName(owner, name, desc, stub);
    }

    private static void summary(Path root) throws IOException {
        List<Row> rows = readRows(root.resolve(LEDGER_PATH));
        Map<String, int[]> byTarget = new TreeMap<>();
        Map<String, Integer> byProof = new TreeMap<>();
        for (Row r : rows) {
            int[] c = byTarget.computeIfAbsent(r.game() + "/" + r.side(), k -> new int[8]);
            switch (r.kind()) {
                case "class" -> { c[0]++; c[5] += r.deadMethods(); c[6] += r.deadBranches(); }
                case "method" -> { c[1]++; c[5] += r.deadMethods(); c[6] += r.deadBranches(); }
                case "handler" -> { c[3]++; c[6] += r.deadBranches(); }
                case "nonterm-branch" -> { c[4]++; c[7] += r.deadBranches(); }
                default -> { c[2]++; c[6] += r.deadBranches(); }
            }
            String[] p = r.proof().split(":");
            byProof.merge(p[0] + ":" + p[1], 1, Integer::sum);
        }
        System.out.println("target\tclasses\tmethods\tguards\thandlers\tnonterm\tdead_methods"
                + "\tdead_branches\tnonterm_branches");
        for (Map.Entry<String, int[]> e : byTarget.entrySet()) {
            int[] c = e.getValue();
            System.out.println(e.getKey() + "\t" + c[0] + "\t" + c[1] + "\t" + c[2] + "\t" + c[3]
                    + "\t" + c[4] + "\t" + c[5] + "\t" + c[6] + "\t" + c[7]);
        }
        System.out.println("proof_categories=" + byProof);
    }

    static List<Row> readRows(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.get(0))) {
            throw new IllegalStateException("unreachable ledger header drifted: " + path);
        }
        List<Row> rows = new ArrayList<>(lines.size());
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            String[] cols = line.split("\t", -1);
            if (cols.length != 8) {
                throw new IllegalStateException("row " + (i + 1) + " has " + cols.length + " cols");
            }
            rows.add(new Row(cols[0], cols[1], cols[2], cols[3], cols[4],
                    Integer.parseInt(cols[5]), Integer.parseInt(cols[6]), cols[7]));
        }
        return List.copyOf(rows);
    }

    private record Target(String game, String side, String descriptor, String tinyPath,
            int classCol, int memberCol) {
        String key() { return game + "/" + side; }
    }

    record Row(String game, String side, String kind, String obfTarget, String mappedTarget,
            int deadMethods, int deadBranches, String proof) {
        String key() { return game + "/" + side + ":" + kind + ":" + obfTarget; }
    }
}
