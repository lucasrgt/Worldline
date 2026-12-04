import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Computes doc values from wire traces, saves manifests, worldgen suites, and render scenes. */
final class DocValueDomains {
    private static final Pattern WIRE_PKT =
            Pattern.compile("^(?:C\\d+:)?(C2S|S2C)\\s+\\d+\\s+0x([0-9A-Fa-f]{2})\\b");
    private static final Pattern FRAMES_TOK = Pattern.compile("\\bframes=(\\d+)\\b");

    private DocValueDomains() { }

    static void collect(Path root, Map<String, String> out) throws IOException {
        collectWire(root, out);
        emitSaves(root, "b173", "tools/harness/saves/evidence", out);
        emitSaves(root, "125", "evidence/1.2.5/vanilla/saves", out);
        collectWorldgen(root, out);
        collectRender(root, out);
    }

    private static void collectWire(Path root, Map<String, String> out) throws IOException {
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("b173_single", "tools/harness/wire/evidence/session.trace");
        modes.put("b173_multi", "tools/harness/wire/evidence/b1.7.3-multi/session.trace");
        modes.put("b173_rare", "tools/harness/wire/evidence/b1.7.3-rare/session.trace");
        modes.put("b173_rare_multi", "tools/harness/wire/evidence/b1.7.3-rare-multi/session.trace");
        modes.put("125_single", "tools/harness/wire/evidence/1.2.5/session.trace");
        modes.put("125_multi", "tools/harness/wire/evidence/1.2.5-multi/session.trace");
        modes.put("125_rare", "tools/harness/wire/evidence/1.2.5-rare/session.trace");
        modes.put("125_rare_multi", "tools/harness/wire/evidence/1.2.5-rare-multi/session.trace");

        Map<String, Set<String>> seenByGame = new HashMap<>();
        Map<String, Set<String>> baseByGame = new HashMap<>();
        for (Map.Entry<String, String> entry : modes.entrySet()) {
            String mk = entry.getKey();
            String gk = mk.startsWith("b173") ? "b173" : "125";
            boolean isBase = mk.endsWith("_single") || mk.endsWith("_multi");
            Set<String> allSet = seenByGame.computeIfAbsent(gk, k -> new HashSet<>());
            Set<String> baseSet = baseByGame.computeIfAbsent(gk, k -> new HashSet<>());
            for (String line : Files.readAllLines(root.resolve(entry.getValue()), StandardCharsets.UTF_8)) {
                if (line.startsWith("packets ")) {
                    DocValueFormat.put(out, "wire." + mk + ".packets", line.split("\\s+")[1]);
                } else if (line.startsWith("entities ")) {
                    DocValueFormat.put(out, "wire." + mk + ".entities", line.split("\\s+")[1]);
                } else if (line.startsWith("chunks ")) {
                    DocValueFormat.put(out, "wire." + mk + ".chunks", line.split("\\s+")[1]);
                } else {
                    Matcher m = WIRE_PKT.matcher(line);
                    if (m.find()) {
                        String key = m.group(1) + ":" + m.group(2).toUpperCase(Locale.ROOT);
                        allSet.add(key);
                        if (isBase) {
                            baseSet.add(key);
                        }
                    }
                }
            }
        }
        emitWireStats(root, "b173", "evidence/b1.7.3/vanilla/wire/PIN",
                baseByGame.get("b173"), seenByGame.get("b173"), out);
        emitWireStats(root, "125", "evidence/1.2.5/vanilla/wire/PIN",
                baseByGame.get("125"), seenByGame.get("125"), out);
    }

    private static void emitWireStats(Path root, String gk, String pinRel, Set<String> base,
            Set<String> all, Map<String, String> out) throws IOException {
        DocValueFormat.put(out, "wire." + gk + ".base_covered", DocValueFormat.plain(base.size()));
        DocValueFormat.put(out, "wire." + gk + ".base_c2s",
                DocValueFormat.plain(base.stream().filter(s -> s.startsWith("C2S:")).count()));
        DocValueFormat.put(out, "wire." + gk + ".base_s2c",
                DocValueFormat.plain(base.stream().filter(s -> s.startsWith("S2C:")).count()));
        DocValueFormat.put(out, "wire." + gk + ".all_covered", DocValueFormat.plain(all.size()));
        DocValueFormat.put(out, "wire." + gk + ".all_c2s",
                DocValueFormat.plain(all.stream().filter(s -> s.startsWith("C2S:")).count()));
        DocValueFormat.put(out, "wire." + gk + ".all_s2c",
                DocValueFormat.plain(all.stream().filter(s -> s.startsWith("S2C:")).count()));
        Properties pin = DocValueFormat.loadProps(root.resolve(pinRel));
        long[] pairs = DocValueFormat.parseRatio(pin.getProperty("coverage.packet-dirs"));
        long[] reach = DocValueFormat.parseRatio(pin.getProperty("coverage.reachable-packet-dirs"));
        DocValueFormat.put(out, "wire." + gk + ".pairs", DocValueFormat.plain(pairs[1]));
        DocValueFormat.put(out, "wire." + gk + ".reachable", DocValueFormat.plain(reach[1]));
        DocValueFormat.put(out, "wire." + gk + ".unreachable",
                DocValueFormat.plain(pairs[1] - reach[1]));
    }

    private static void emitSaves(Path root, String gk, String relDir, Map<String, String> out)
            throws IOException {
        Path dir = root.resolve(relDir);
        long cases = Files.readAllLines(dir.resolve("index.txt"), StandardCharsets.UTF_8).stream()
                .filter(l -> l.startsWith("case ")).count();
        long diffs = Files.readAllLines(dir.resolve("index.txt"), StandardCharsets.UTF_8).stream()
                .filter(l -> l.startsWith("diff ")).count();
        int schemas = DocValueFormat.countFiles(dir.resolve("schemas"), ".schema");
        DocValueFormat.put(out, "saves." + gk + ".cases", DocValueFormat.plain(cases));
        DocValueFormat.put(out, "saves." + gk + ".diffs", DocValueFormat.plain(diffs));
        DocValueFormat.put(out, "saves." + gk + ".schemas", DocValueFormat.plain(schemas));
    }

    private static void collectWorldgen(Path root, Map<String, String> out) throws IOException {
        int bSeeds = DocValueFormat.readNonCommentLines(
                root.resolve("tools/harness/terrain/evidence/digests.sha256")).size();
        int bHalo = DocValueFormat.readNonCommentLines(
                root.resolve("tools/harness/terrain/evidence/origin-halo-digests.sha256")).size();
        int bReal = DocValueFormat.readNonCommentLines(
                root.resolve("tools/harness/terrain/evidence/real-start-digests.sha256")).size();
        int bTargeted = DocValueFormat.readNonCommentLines(
                root.resolve("tools/harness/terrain/evidence/targeted-digests.sha256")).size();
        DocValueFormat.put(out, "worldgen.b173.base_seeds", DocValueFormat.plain(bSeeds));
        DocValueFormat.put(out, "worldgen.b173.origin_halo", DocValueFormat.plain(bHalo));
        DocValueFormat.put(out, "worldgen.b173.real_start", DocValueFormat.plain(bReal));
        DocValueFormat.put(out, "worldgen.b173.targeted", DocValueFormat.plain(bTargeted));
        DocValueFormat.put(out, "worldgen.b173.traces",
                DocValueFormat.plain(bSeeds + bHalo + bReal + bTargeted));
        DocValueFormat.put(out, "worldgen.b173.classes",
                DocValueFormat.plain(DocValueClassSets.B173_WORLDGEN.size()));

        int mSeeds = DocValueFormat.readNonCommentLines(
                root.resolve("evidence/1.2.5/vanilla/worldgen/digests.sha256")).size();
        int mReal = DocValueFormat.readNonCommentLines(
                root.resolve("evidence/1.2.5/vanilla/worldgen/real-start-digests.sha256")).size();
        int mTargeted = DocValueFormat.readNonCommentLines(
                root.resolve("evidence/1.2.5/vanilla/worldgen/targeted-digests.sha256")).size();
        DocValueFormat.put(out, "worldgen.125.seeds", DocValueFormat.plain(mSeeds));
        DocValueFormat.put(out, "worldgen.125.real_start", DocValueFormat.plain(mReal));
        DocValueFormat.put(out, "worldgen.125.targeted", DocValueFormat.plain(mTargeted));
        DocValueFormat.put(out, "worldgen.125.traces",
                DocValueFormat.plain(mSeeds + mReal + mTargeted));
        DocValueFormat.put(out, "worldgen.125.classes",
                DocValueFormat.plain(DocValueClassSets.MC125_WORLDGEN.size()));
    }

    private static void collectRender(Path root, Map<String, String> out) throws IOException {
        long still = 0, seq = 0, seqFrames = 0;
        Path renderDir = root.resolve("tools/harness/render/evidence");
        try (Stream<Path> files = Files.list(renderDir)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                if (!p.getFileName().toString().endsWith(".evidence")) {
                    continue;
                }
                List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
                if (lines.isEmpty()) {
                    continue;
                }
                if ("render-evidence 1".equals(lines.get(0))) {
                    still++;
                } else if ("render-evidence 2".equals(lines.get(0))) {
                    seq++;
                    for (String line : lines) {
                        if (line.startsWith("sequence ")) {
                            Matcher m = FRAMES_TOK.matcher(line);
                            if (m.find()) {
                                seqFrames += Long.parseLong(m.group(1));
                            }
                        }
                    }
                }
            }
        }
        DocValueFormat.put(out, "render.b173.still", DocValueFormat.plain(still));
        DocValueFormat.put(out, "render.b173.sequences", DocValueFormat.plain(seq));
        DocValueFormat.put(out, "render.b173.scenes", DocValueFormat.plain(still + seq));
        DocValueFormat.put(out, "render.b173.seq_frames", DocValueFormat.comma(seqFrames));
        DocValueFormat.put(out, "render.b173.seq_frames.plain", DocValueFormat.plain(seqFrames));
        DocValueFormat.put(out, "render.b173.total_frames", DocValueFormat.comma(still + seqFrames));
        DocValueFormat.put(out, "render.b173.total_frames.plain",
                DocValueFormat.plain(still + seqFrames));
        DocValueFormat.put(out, "render.b173.classes", DocValueFormat.plain(
                DocValueClassSets.B173_RENDER.values().stream().mapToInt(Set::size).sum()));
    }
}
