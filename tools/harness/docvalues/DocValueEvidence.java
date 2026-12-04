import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;

/** Computes doc values from evidence manifests, schema-2/3 PINs, variants, and protocol suites. */
final class DocValueEvidence {
    private static final Set<String> REPLAYABLE_RUNNERS = Set.of(
            "DataDrivenCycle", "CompositeCycle", "FurnaceFuelSetCycle", "FurnaceRestSmeltsCycle",
            "RemainingFurnaceSmeltsCycle", "NetherExitCreateSetCycle", "PistonPushLimitCycle",
            "AtlasCycle", "ServerBootstrapCycle", "NativeInventoryRenderCycle", "Run");

    private DocValueEvidence() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        collectManifestAndPins(root, out);
        collectVariants(root, out);
        collectProtocol(root, out);
    }

    static String gameKey(String game) {
        return game.replace(".", "");
    }

    private static void collectManifestAndPins(Path root, Map<String, String> out) throws IOException {
        Properties mf = DocValueFormat.loadProps(root.resolve("evidence/manifest.properties"));
        List<String> games = DocValueFormat.splitCsv(mf.getProperty("games"));
        String defGame = mf.getProperty("game", "b1.7.3").trim();
        Map<String, List<String>> byGame = new LinkedHashMap<>();
        for (String g : games) {
            byGame.put(g, new ArrayList<>());
        }
        int totalEntries = 0;
        for (String e : DocValueFormat.splitCsv(mf.getProperty("entries"))) {
            byGame.computeIfAbsent(defGame, k -> new ArrayList<>()).add(e);
            totalEntries++;
            emitEntry(root, mf, defGame, e, e, out);
        }
        for (String g : games) {
            for (String e : DocValueFormat.splitCsv(mf.getProperty(g + ".entries"))) {
                byGame.get(g).add(e);
                totalEntries++;
                emitEntry(root, mf, g, e, g + "/" + e, out);
            }
            DocValueFormat.put(out, "manifest." + gameKey(g) + ".entries",
                    DocValueFormat.plain(byGame.get(g).size()));
        }
        DocValueFormat.put(out, "manifest.games", DocValueFormat.plain(games.size()));
        DocValueFormat.put(out, "manifest.entries", DocValueFormat.plain(totalEntries));
    }

    private static void emitEntry(Path root, Properties mf, String game, String vd,
            String keyPrefix, Map<String, String> out) throws IOException {
        String id = gameKey(game) + "." + vd.replace('/', '.');
        List<String> cases = DocValueFormat.splitCsv(mf.getProperty(keyPrefix + ".cases"));
        if (!cases.isEmpty()) {
            DocValueFormat.put(out, "manifest." + id + ".cases", DocValueFormat.plain(cases.size()));
            if (vd.endsWith("/client-simulation")) {
                long headless = 0, connect = 0, window = 0;
                for (String c : cases) {
                    if (c.startsWith("connect-") || c.startsWith("connect/")) {
                        connect++;
                    } else if (c.startsWith("window-") || c.startsWith("window/")) {
                        window++;
                    } else {
                        headless++;
                    }
                }
                DocValueFormat.put(out, "manifest." + id + ".headless", DocValueFormat.plain(headless));
                DocValueFormat.put(out, "manifest." + id + ".connect", DocValueFormat.plain(connect));
                DocValueFormat.put(out, "manifest." + id + ".window", DocValueFormat.plain(window));
            }
        }
        List<String> evFiles = DocValueFormat.splitCsv(mf.getProperty(keyPrefix + ".evidence"));
        if (!evFiles.isEmpty()) {
            DocValueFormat.put(out, "manifest." + id + ".evidence_files",
                    DocValueFormat.plain(evFiles.size()));
        }
        String pinRel = mf.getProperty(keyPrefix + ".pin");
        if (pinRel != null && !pinRel.isBlank()) {
            emitPin(root.resolve(pinRel.trim()), id, out);
        }
    }

    private static void emitPin(Path pinPath, String id, Map<String, String> out) throws IOException {
        Properties pin = DocValueFormat.loadProps(pinPath);
        addIfPresent(pin, "jdk", "pin." + id + ".jdk", out);
        addIfPresent(pin, "qualified.commit", "pin." + id + ".qualified_commit", out);
        addIfPresent(pin, "evidence.sha256", "pin." + id + ".evidence_sha256", out);
        for (String key : pin.stringPropertyNames()) {
            if (key.startsWith("coverage.floor.")) {
                String m = key.substring("coverage.floor.".length());
                String v = pin.getProperty(key).trim();
                DocValueFormat.put(out, "pin." + id + ".floor." + m, v);
                DocValueFormat.put(out, "pin." + id + ".floor." + m + ".pct", v + "%");
            } else if (key.startsWith("coverage.")) {
                String m = key.substring("coverage.".length());
                String raw = pin.getProperty(key).trim();
                long[] pair = DocValueFormat.parseRatio(raw);
                String pk = "pin." + id + ".cov." + m;
                DocValueFormat.put(out, pk, raw);
                DocValueFormat.put(out, pk + ".comma", DocValueFormat.ratio(pair[0], pair[1]));
                DocValueFormat.put(out, pk + ".comma_compact",
                        DocValueFormat.comma(pair[0]) + "/" + DocValueFormat.comma(pair[1]));
                DocValueFormat.put(out, pk + ".pct", DocValueFormat.pct1(pair[0], pair[1]));
                DocValueFormat.put(out, pk + ".ratio_pct", DocValueFormat.ratioPct1(pair[0], pair[1]));
            }
        }
    }

    private static void addIfPresent(Properties props, String srcKey, String dstKey,
            Map<String, String> out) {
        String value = props.getProperty(srcKey);
        if (value != null && !value.isBlank()) {
            DocValueFormat.put(out, dstKey, value.trim());
        }
    }

    private static void collectVariants(Path root, Map<String, String> out) throws IOException {
        for (String game : List.of("b1.7.3", "1.2.5")) {
            Path gameDir = root.resolve("evidence").resolve(game);
            try (Stream<Path> variants = Files.list(gameDir)) {
                for (Path vDir : variants.filter(Files::isDirectory).sorted().toList()) {
                    String variant = vDir.getFileName().toString();
                    try (Stream<Path> domains = Files.list(vDir)) {
                        for (Path dDir : domains.filter(Files::isDirectory).sorted().toList()) {
                            Path traces = dDir.resolve("traces.sha256");
                            if (Files.isRegularFile(traces)) {
                                int n = DocValueFormat.readNonCommentLines(traces).size();
                                String k = "variant." + gameKey(game) + "." + variant + "."
                                        + dDir.getFileName() + ".cases";
                                DocValueFormat.put(out, k, DocValueFormat.plain(n));
                            }
                        }
                    }
                }
            }
        }
    }

    private static void collectProtocol(Path root, Map<String, String> out) throws IOException {
        List<String[]> bRows = DocValueFormat.readTsv(
                root.resolve("evidence/b1.7.3/vanilla/protocol/suite.tsv"), true);
        long replayable = 0, mRows = 0, bRowsCnt = 0, provRows = 0;
        for (String[] r : bRows) {
            if (REPLAYABLE_RUNNERS.contains(r[1])) {
                replayable++;
                if (r[0].startsWith("b173-")) {
                    bRowsCnt++;
                } else {
                    mRows++;
                }
                if (r.length > 3 && r[3].contains("provider=")) {
                    provRows++;
                }
            }
        }
        DocValueFormat.put(out, "protocol.b173.total", DocValueFormat.plain(bRows.size()));
        DocValueFormat.put(out, "protocol.b173.replayable", DocValueFormat.plain(replayable));
        DocValueFormat.put(out, "protocol.b173.non_replayable",
                DocValueFormat.plain(bRows.size() - replayable));
        DocValueFormat.put(out, "protocol.b173.replayable_m", DocValueFormat.plain(mRows));
        DocValueFormat.put(out, "protocol.b173.replayable_b173", DocValueFormat.plain(bRowsCnt));
        DocValueFormat.put(out, "protocol.b173.replayable_provider", DocValueFormat.plain(provRows));
        Properties bRec = DocValueFormat.loadProps(
                root.resolve("evidence/b1.7.3/vanilla/protocol/receipt.properties"));
        long replayed = Long.parseLong(bRec.getProperty("replayed"));
        long passed = Long.parseLong(bRec.getProperty("passed"));
        long failed = Long.parseLong(bRec.getProperty("failed"));
        DocValueFormat.put(out, "protocol.b173.receipt.replayed", DocValueFormat.plain(replayed));
        DocValueFormat.put(out, "protocol.b173.receipt.passed", DocValueFormat.plain(passed));
        DocValueFormat.put(out, "protocol.b173.receipt.failed", DocValueFormat.plain(failed));
        DocValueFormat.put(out, "protocol.b173.receipt.passed_of_replayed", passed + "/" + replayed);
        DocValueFormat.put(out, "protocol.b173.receipt.commit",
                bRec.getProperty("commit").trim().substring(0, 9));

        List<String[]> m125Rows = DocValueFormat.readTsv(
                root.resolve("evidence/1.2.5/vanilla/protocol/suite.tsv"), true);
        Map<String, Integer> pillars = new TreeMap<>();
        for (String[] r : m125Rows) {
            pillars.merge(r[1], Integer.valueOf(1), Integer::sum);
        }
        DocValueFormat.put(out, "protocol.125.total", DocValueFormat.plain(m125Rows.size()));
        DocValueFormat.put(out, "protocol.125.pillars", DocValueFormat.plain(pillars.size()));
        for (Map.Entry<String, Integer> e : pillars.entrySet()) {
            DocValueFormat.put(out, "protocol.125.pillar." + e.getKey(),
                    DocValueFormat.plain(e.getValue().longValue()));
        }
        Properties rec125 = DocValueFormat.loadProps(
                root.resolve("evidence/1.2.5/vanilla/protocol/receipt.properties"));
        DocValueFormat.put(out, "protocol.125.receipt.passed_of_scenarios",
                rec125.getProperty("passed") + "/" + rec125.getProperty("scenarios"));
    }
}
