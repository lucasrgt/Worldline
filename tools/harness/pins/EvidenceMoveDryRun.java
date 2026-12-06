import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Dry run of the restructure's evidence moves: copies the tracked tree into a temp directory, moves
 * every file under each old prefix of {@link #MOVES} to its new prefix, rewrites the manifest
 * (paths, the forge variant key, one {@code <entry>.evidence.legacy-prefix} per moved entry) and
 * runs {@code EvidencePin verify} on the copy. It fails unless every PIN hash is unchanged and no
 * hashed file is left outside {@code evidence/}. The real tree is never written.
 *
 * <p>{@code java -cp .worldline/gate/classes EvidenceMoveDryRun [OUT_DIR] [--keep]} writes to
 * {@code OUT_DIR} (default {@code .worldline/phase2}): {@code phase2-moves.tsv} (every moved file),
 * {@code phase2-manifest.properties} (the rewritten manifest) and {@code phase2-immovable.tsv}
 * (every repository path a hashed file names in its bytes; those bytes can never change).
 */
final class EvidenceMoveDryRun {
    /** Old prefix to new prefix; the longest matching old prefix wins. */
    static final Map<String, String> MOVES = moves();
    /** The forge-1.2.5 variant becomes forge: its entry key and its PIN's variant field change too. */
    static final String FORGE_OLD = "1.2.5/forge-1.2.5/";
    static final String FORGE_NEW = "1.2.5/forge/";
    /** Recorder folders the restructure renames once their evidence is gone. */
    static final List<String> RECORDERS = List.of("tools/harness/lockstep/", "tools/harness/clientstep/",
            "tools/harness/terrain/", "tools/harness/render/", "tools/harness/wire/", "tools/harness/saves/");
    private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_.+-]+(?:/[A-Za-z0-9_.+<>-]+)+/?"
            + "|[A-Za-z0-9_+-]+\\.(?:java|md|rs|sh|py|jar|class)\\b");

    private EvidenceMoveDryRun() { }

    private static Map<String, String> moves() {
        Map<String, String> moves = new LinkedHashMap<>();
        moves.put("evidence/b1.7.3/vanilla/server-simulation/", "evidence/b1.7.3/vanilla/server-simulation/");
        moves.put("evidence/b1.7.3/vanilla/client-simulation/", "evidence/b1.7.3/vanilla/client-simulation/");
        moves.put("evidence/b1.7.3/vanilla/saves/", "evidence/b1.7.3/vanilla/saves/");
        moves.put("evidence/b1.7.3/vanilla/worldgen/", "evidence/b1.7.3/vanilla/worldgen/");
        moves.put("evidence/b1.7.3/vanilla/wire/multi/", "evidence/b1.7.3/vanilla/wire/multi/");
        moves.put("evidence/1.2.5/vanilla/wire/multi/", "evidence/1.2.5/vanilla/wire/multi/");
        moves.put("evidence/1.2.5/vanilla/wire/", "evidence/1.2.5/vanilla/wire/");
        moves.put("evidence/b1.7.3/vanilla/wire/", "evidence/b1.7.3/vanilla/wire/");
        moves.put("evidence/b1.7.3/vanilla/protocol/smokes/", "evidence/b1.7.3/vanilla/protocol/smokes/");
        moves.put("evidence/" + FORGE_OLD, "evidence/" + FORGE_NEW);
        return moves;
    }

    public static void main(String[] arguments) throws Exception {
        Path repo = Path.of("").toAbsolutePath().normalize();
        List<String> args = new ArrayList<>(List.of(arguments));
        boolean keep = args.remove("--keep");
        if (args.size() > 1) throw new IllegalArgumentException("usage: EvidenceMoveDryRun [OUT_DIR] [--keep]");
        Path out = args.isEmpty() ? repo.resolve(".worldline/phase2") : Path.of(args.get(0)).toAbsolutePath();
        EvidencePin.verify(repo);
        Properties manifest = EvidencePin.load(repo.resolve(EvidencePin.MANIFEST));
        Map<String, String> sealed = new TreeMap<>();
        Map<String, Set<String>> hashedBy = new TreeMap<>();
        for (String key : entryKeys(manifest)) {
            sealed.put(key, EvidencePin.load(repo.resolve(manifest.getProperty(key + ".pin").trim()))
                    .getProperty("evidence.sha256"));
            for (String file : EvidencePin.list(manifest, key + ".evidence"))
                hashedBy.computeIfAbsent(file, ignored -> new TreeSet<>()).add(key);
        }
        List<String> tracked = git(repo, "ls-files", "-z");
        Map<String, String> moved = new TreeMap<>();
        for (String file : tracked) {
            String target = target(file);
            if (target != null) moved.put(file, target);
        }
        Set<String> staying = new TreeSet<>(tracked);
        staying.removeAll(moved.keySet());
        Set<String> targets = new TreeSet<>();
        for (String target : moved.values()) {
            require(targets.add(target), "two files move to " + target);
            require(!staying.contains(target), "a move overwrites the tracked file " + target);
        }
        for (String file : hashedBy.keySet()) require(tracked.contains(file), "hashed file is not tracked: " + file);

        Path temp = Files.createTempDirectory("worldline-phase2-");
        try {
            for (String file : tracked) {
                Path source = repo.resolve(file);
                if (!Files.isRegularFile(source)) continue; // a deletion not yet staged
                Path target = temp.resolve(moved.getOrDefault(file, file));
                Files.createDirectories(target.getParent());
                Files.copy(source, target);
            }
            String rewritten = rewriteManifest(repo, manifest);
            Files.writeString(temp.resolve(EvidencePin.MANIFEST), rewritten, StandardCharsets.UTF_8);
            Path forgePin = temp.resolve("evidence/" + FORGE_NEW + "server-simulation/PIN");
            if (Files.isRegularFile(forgePin)) {
                List<String> lines = new ArrayList<>(Files.readAllLines(forgePin, StandardCharsets.UTF_8));
                lines.replaceAll(line -> line.equals("variant=forge-1.2.5") ? "variant=forge" : line);
                Files.write(forgePin, lines, StandardCharsets.UTF_8);
            }
            EvidencePin.verify(temp);
            Properties after = EvidencePin.load(temp.resolve(EvidencePin.MANIFEST));
            int equal = 0;
            System.out.println("  entry\tsealed\tafter the moves\twithout the legacy-prefix");
            for (Map.Entry<String, String> entry : sealed.entrySet()) {
                String key = renamed(entry.getKey());
                String hash = EvidencePin.evidenceHash(temp, EvidencePin.list(after, key + ".evidence"),
                        LegacyPrefix.parse(after, key));
                boolean same = hash.equals(entry.getValue());
                if (same) equal++;
                boolean bare = EvidencePin.evidenceHash(temp, EvidencePin.list(after, key + ".evidence"))
                        .equals(entry.getValue());
                System.out.println("  " + key + "\t" + entry.getValue().substring(0, 12) + "\t"
                        + (same ? "equal" : "DIFFERENT " + hash.substring(0, 12)) + "\t"
                        + (bare ? "equal" : "changed"));
                for (String file : EvidencePin.list(after, key + ".evidence"))
                    require(file.startsWith("evidence/"), key + " still hashes a file outside evidence/: " + file);
            }
            require(equal == sealed.size(), (sealed.size() - equal) + " PIN hashes changed");
            docsCheck(temp, moved, hashedBy);
            Files.createDirectories(out);
            writeMoves(out.resolve("phase2-moves.tsv"), moved, hashedBy);
            Files.writeString(out.resolve("phase2-manifest.properties"), rewritten, StandardCharsets.UTF_8);
            int immovable = writeImmovable(repo, out.resolve("phase2-immovable.tsv"), hashedBy,
                    new TreeSet<>(tracked));
            long hashedMoves = moved.keySet().stream().filter(hashedBy::containsKey).count();
            System.out.println("  phase 2 dry run: " + moved.size() + " files moved (" + hashedMoves + " hashed), "
                    + equal + "/" + sealed.size() + " PIN hashes equal, " + immovable
                    + " immovable-content rows; reports in " + out);
        } finally {
            if (keep) System.out.println("  kept the moved copy in " + temp);
            else SafeTreeDelete.delete(temp);
        }
    }

    /** DocsCheck on the moved copy: its findings on hashed files are bytes no edit may fix. */
    private static void docsCheck(Path temp, Map<String, String> moved, Map<String, Set<String>> hashedBy) {
        Set<String> hashedTargets = new TreeSet<>();
        hashedBy.keySet().forEach(file -> hashedTargets.add(moved.getOrDefault(file, file)));
        try {
            DocsCheck.execute(temp);
            System.out.println("  DocsCheck on the moved copy: passed");
        } catch (Exception failure) {
            List<String> hashed = new ArrayList<>();
            int others = 0;
            for (String problem : String.valueOf(failure.getMessage()).split("; ")) {
                String file = problem.substring(problem.lastIndexOf(' ') + 1);
                if (hashedTargets.contains(file)) hashed.add(file);
                else others++;
            }
            System.out.println("  DocsCheck on the moved copy: " + others + " findings on editable files, "
                    + hashed.size() + " on hashed files " + hashed);
        }
    }

    /** The new path of {@code file}, or null when no move covers it. */
    static String target(String file) {
        String best = null;
        for (String prefix : MOVES.keySet())
            if (file.startsWith(prefix) && (best == null || prefix.length() > best.length())) best = prefix;
        return best == null ? null : MOVES.get(best) + file.substring(best.length());
    }

    private static String renamed(String key) {
        return key.startsWith(FORGE_OLD) ? FORGE_NEW + key.substring(FORGE_OLD.length()) : key;
    }

    /** Every entry key, {@code variant/domain} for the default game and {@code game/variant/domain} else. */
    static List<String> entryKeys(Properties manifest) {
        List<String> keys = new ArrayList<>(EvidencePin.list(manifest, "entries"));
        String defaultGame = manifest.getProperty("game", "").trim();
        for (String game : EvidencePin.list(manifest, "games"))
            if (!game.equals(defaultGame))
                for (String entry : EvidencePin.list(manifest, game + ".entries")) keys.add(game + "/" + entry);
        return keys;
    }

    /**
     * The manifest with every path token under a moved prefix rewritten, the forge variant renamed and
     * a legacy-prefix line after each {@code .evidence=} line whose files moved.
     */
    static String rewriteManifest(Path repo, Properties manifest) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String line : Files.readAllLines(repo.resolve(EvidencePin.MANIFEST), StandardCharsets.UTF_8)) {
            int equals = line.indexOf('=');
            if (line.isBlank() || line.startsWith("#") || equals < 0) {
                text.append(line).append('\n');
                continue;
            }
            require(!line.endsWith("\\"), "manifest continuation lines are not supported: " + line);
            String key = line.substring(0, equals);
            List<String> values = new ArrayList<>();
            for (String token : line.substring(equals + 1).split(",", -1)) {
                String moved = target(token.trim());
                values.add(key.endsWith(".entries") && token.startsWith("forge-1.2.5/")
                        ? "forge/" + token.substring("forge-1.2.5/".length()) : moved == null ? token : moved);
            }
            String newKey = renamed(key);
            text.append(newKey).append('=').append(String.join(",", values)).append('\n');
            if (!key.endsWith(".evidence")) continue;
            String entry = key.substring(0, key.length() - ".evidence".length());
            List<String> pairs = new ArrayList<>();
            for (String file : EvidencePin.list(manifest, entry + ".evidence")) {
                String target = target(file);
                if (target == null) continue;
                String oldPrefix = MOVES.keySet().stream().filter(file::startsWith)
                        .max((a, b) -> Integer.compare(a.length(), b.length())).orElseThrow();
                String pair = MOVES.get(oldPrefix) + "|" + oldPrefix;
                if (!pairs.contains(pair)) pairs.add(pair);
            }
            if (!pairs.isEmpty())
                text.append(renamed(entry)).append(LegacyPrefix.KEY).append('=')
                        .append(String.join(",", pairs)).append('\n');
        }
        return text.toString();
    }

    private static void writeMoves(Path path, Map<String, String> moved, Map<String, Set<String>> hashedBy)
            throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# Evidence moves of the restructure, computed by EvidenceMoveDryRun. hashed_by names the");
        lines.add("# manifest entries whose PIN hashes the file (- when no PIN does). Prefix rules:");
        MOVES.forEach((from, to) -> lines.add("#   " + from + " -> " + to));
        lines.add("old_path\tnew_path\thashed_by");
        moved.forEach((from, to) -> lines.add(from + "\t" + to + "\t"
                + String.join(",", hashedBy.getOrDefault(from, Set.of("-")))));
        Files.write(path, lines, StandardCharsets.UTF_8);
    }

    /**
     * Lists every repository path that a hashed file names in its own bytes. Those bytes cannot
     * change without a reseal, so the named path has to keep existing (or stay stale on purpose).
     */
    private static int writeImmovable(Path repo, Path path, Map<String, Set<String>> hashedBy, Set<String> tracked)
            throws Exception {
        Set<String> roots = new TreeSet<>(List.of("local", ".worldline"));
        for (String file : tracked) if (file.contains("/")) roots.add(file.substring(0, file.indexOf('/')));
        List<String> lines = new ArrayList<>();
        lines.add("# Paths named inside the bytes of PIN-hashed files (EvidenceMoveDryRun). after_restructure says");
        lines.add("# what the planned moves do to the named path; the hashed file itself can still move.");
        lines.add("hashed_file\tline\tembedded\texists_now\tafter_restructure\tpins\ttext");
        int count = 0;
        for (Map.Entry<String, Set<String>> hashed : hashedBy.entrySet()) {
            String text = utf8(Files.readAllBytes(repo.resolve(hashed.getKey())));
            if (text == null) continue; // binary
            String[] fileLines = text.split("\n", -1);
            for (int index = 0; index < fileLines.length; index++)
                if (fileLines[index].toLowerCase(java.util.Locale.ROOT).contains("milestone")) {
                    lines.add(row(hashed, index, "(the word milestone)", "-", "DocsCheck scans evidence/ for it:"
                            + " exempt hashed files before the move", fileLines[index].strip()));
                    count++;
                }
            for (int index = 0; index < fileLines.length; index++) {
                String line = fileLines[index];
                if (line.startsWith("smoke\t") && hashed.getKey().endsWith("suite.tsv")) {
                    long ids = java.util.Arrays.stream(fileLines).skip(index + 1L)
                            .filter(row -> !row.isBlank() && !row.startsWith("#")).count();
                    lines.add(row(hashed, index, "evidence/b1.7.3/vanilla/protocol/smokes/<id> x" + ids, "yes",
                            "ids frozen: smoke directories may move, never be renamed", "column smoke"));
                    count++;
                    break;
                }
                Matcher matcher = PATH.matcher(line);
                while (matcher.find()) {
                    String token = matcher.group().replaceAll("[.]+$", "");
                    String first = token.contains("/") ? token.substring(0, token.indexOf('/')) : null;
                    if (first != null ? !roots.contains(first) : !token.matches(".*\\.(java|md|rs|sh|py)")) continue;
                    String exists = token.contains("<") ? "pattern"
                            : (first == null ? tracked.stream().anyMatch(file -> file.endsWith("/" + token))
                                    : Files.exists(repo.resolve(token))) ? "yes" : "no";
                    lines.add(row(hashed, index, token, exists, effect(token, first), line.strip()));
                    count++;
                }
            }
        }
        Files.write(path, lines, StandardCharsets.UTF_8);
        return count;
    }

    private static String effect(String token, String first) {
        if (first == null) return "bare file name: keep it unique and in place";
        if (first.equals("local") || first.equals(".worldline")) return "untracked path: keep the local layout";
        if (target(token) != null) return "moved by the restructure: stale unless a copy stays at " + token;
        for (String recorder : RECORDERS)
            if (token.startsWith(recorder)) return "inside a renamed recorder: stale unless a stub stays";
        if (token.equals("tools/harness/Gate.java") || token.equals("tools/smoke/ClientCycle.java"))
            return "must stay (approved one-line stub)";
        return "must keep existing at this path";
    }

    private static String row(Map.Entry<String, Set<String>> hashed, int index, String embedded, String exists,
            String effect, String text) {
        String clipped = text.length() <= 160 ? text : text.substring(0, 160) + "...";
        return hashed.getKey() + "\t" + (index + 1) + "\t" + embedded + "\t" + exists + "\t" + effect + "\t"
                + String.join(",", hashed.getValue()) + "\t" + clipped.replace('\t', ' ');
    }

    private static String utf8(byte[] bytes) {
        for (byte value : bytes) if (value == 0) return null;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException binary) {
            return null;
        }
    }

    private static List<String> git(Path root, String... arguments) throws Exception {
        List<String> command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).directory(root.toFile())
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(process.waitFor() == 0, "git " + String.join(" ", arguments) + " failed");
        List<String> files = new ArrayList<>();
        for (String file : output.split("\0")) if (!file.isEmpty()) files.add(file);
        return files;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
