package worldline.atlas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One record per game class with its branch account: tested by a frozen case, proved unreachable, listed
 * with a reason, or open. Beta 1.7.3 has a checked account of the whole JAR
 * ({@code census/unreachable/account.tsv}), so what is neither dead nor listed there is tested. Minecraft
 * 1.2.5 has no such account: its rows hold what the simulation cases alone reach, and the rest is open.
 */
final class AtlasCodeImport {
    private static final String LEDGER = "census/unreachable/unreachable.tsv";
    private static final String LISTED = "census/unreachable/untested.tsv";
    private static final String CLIENT = "census/subsystems/client-coverage-";

    private AtlasCodeImport() {}

    static List<AtlasRecord> load(Path root) throws IOException {
        Map<String, Integer> dead = new LinkedHashMap<String, Integer>();
        for (AtlasTable.Row row : AtlasTable.read(root.resolve(LEDGER)))
            add(dead, row.get("game") + "/" + row.get("side"), row, "dead_branches");
        Map<String, Integer> listed = new LinkedHashMap<String, Integer>();
        for (AtlasTable.Row row : AtlasTable.read(root.resolve(LISTED)))
            add(listed, AtlasSchema.SCOPE + "/" + row.get("side"), row, "branches");
        List<AtlasRecord> records = new ArrayList<AtlasRecord>();
        for (String game : new String[] {AtlasSchema.SCOPE, AtlasSchema.SCOPE_125}) {
            String client = CLIENT + (AtlasSchema.SCOPE.equals(game) ? "b173" : "125") + ".tsv";
            String server = "evidence/" + game + "/vanilla/server-simulation/coverage.tsv";
            records.addAll(classes(root, game, "server", server, "class", dead, listed));
            records.addAll(classes(root, game, "client", client, "named", dead, listed));
        }
        return Collections.unmodifiableList(records);
    }

    private static List<AtlasRecord> classes(Path root, String game, String side, String table,
            String column, Map<String, Integer> dead, Map<String, Integer> listed) throws IOException {
        List<AtlasRecord> records = new ArrayList<AtlasRecord>();
        Set<String> names = new HashSet<String>();
        for (AtlasTable.Row row : AtlasTable.read(root.resolve(table))) {
            String name = row.get(column), official = row.get("official");
            String key = game + "/" + side + "/" + official;
            int[] branches = pair(row, "branches", "branch_covered", "branch_total");
            int[] methods = pair(row, "methods", "methods_covered", "methods_total");
            Account account = new Account(AtlasSchema.SCOPE.equals(game), methods[0], branches[0],
                    branches[1], count(dead, key), count(listed, key));
            String id = "atlas.code." + game + "." + side + "." + AtlasSchema.token(name)
                    + (names.add(name) ? "" : "." + AtlasSchema.token(official));
            List<String> evidence = new ArrayList<String>();
            evidence.add(table);
            if (account.dead > 0) evidence.add(LEDGER);
            if (account.listed > 0) evidence.add(LISTED);
            records.add(AtlasRecord.of(id, AtlasKind.CODE, account.status(),
                    AtlasSchema.artifact(game, side), game, name + ": " + account.text(),
                    account.control(game, side), 0, evidence,
                    AtlasTopics.refs(Collections.singletonList(AtlasTopics.ofClass(packaged(name, official))))));
        }
        return records;
    }

    /** Bundled libraries keep their package in the official name, and the table names them without it. */
    private static String packaged(String name, String official) {
        return official.indexOf('/') < 0 ? name : official;
    }

    private static void add(Map<String, Integer> counts, String prefix, AtlasTable.Row row, String column) {
        String target = row.get("obf_target");
        int member = target.indexOf('#');
        String key = prefix + "/" + (member < 0 ? target : target.substring(0, member));
        counts.put(key, count(counts, key) + row.number(column));
    }

    private static int count(Map<String, Integer> counts, String key) {
        Integer value = counts.get(key);
        return value == null ? 0 : value;
    }

    private static int[] pair(AtlasTable.Row row, String ratio, String covered, String total) {
        if (!row.has(ratio)) return new int[] {row.number(covered), row.number(total)};
        String[] parts = row.get(ratio).split("/");
        return new int[] {Integer.parseInt(parts[0]), Integer.parseInt(parts[1])};
    }

    private static final class Account {
        final boolean closed;
        final int methods, total, tested, dead, listed, open;

        Account(boolean closed, int methods, int covered, int total, int dead, int listed) {
            this.closed = closed; this.methods = methods; this.total = total; this.dead = dead; this.listed = listed;
            this.tested = closed ? total - dead - listed : covered;
            this.open = Math.max(0, total - tested - dead - listed);
            if (tested < 0) throw new IllegalArgumentException("more dead and listed branches than branches");
        }

        String status() {
            if (open > 0 || listed > 0) return tested > 0 ? AtlasStatus.PARTIAL : AtlasStatus.UNKNOWN;
            if (total > 0) return AtlasStatus.STRONG;
            if (methods > 0) return AtlasStatus.STRONG;
            return closed ? AtlasStatus.NOT_APPLICABLE : AtlasStatus.UNKNOWN;
        }

        String text() {
            if (total == 0) return "no branches; " + methods + " methods run";
            return tested + " of " + total + " branches tested; " + dead + " proved unreachable; " + listed
                    + " listed; " + open + " open";
        }

        String control(String game, String side) {
            return "game=" + game + ";side=" + side + ";branches=" + total + ";tested=" + tested + ";dead="
                    + dead + ";listed=" + listed + ";open=" + open;
        }
    }
}
