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

/**
 * Scans official Minecraft Beta 1.7.3 and 1.2.5 client and server JARs against RetroMCP-recompiled
 * classes for float/double constant-folding, reassociation, and literal precision defects, enforced
 * against {@code gate/quality/recompile-fp-arith-defects.tsv}.
 */
final class RecompileFpArithAudit {
    static final String BASELINE = "gate/quality/recompile-fp-arith-defects.tsv";
    static final String HEADER = "game\tside\tobf_class\tmapped_class\tmethod\tkind\tofficial_expr\trecompiled_expr";
    private static final Set<String> GAMES = Set.of("b1.7.3", "1.2.5");
    private static final Set<String> SIDES = Set.of("client", "server");
    private static final Set<String> KINDS = Set.of(
            "constant-unfolding", "fp-reassociation", "literal-precision", "op-sequence-diff");
    static final Comparator<Site> ORDER = Comparator.comparing(Site::game).thenComparing(Site::side)
            .thenComparing(Site::mappedClass).thenComparing(Site::method).thenComparing(Site::obfClass);
    private static final Target[] TARGETS = {
            new Target("b1.7.3", "server", "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
                    "local/workspaces/b1.7.3/minecraft_server/bin",
                    "local/workspaces/b1.7.3/conf/mappings.tiny", 3, 5),
            new Target("b1.7.3", "client", "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
                    "local/workspaces/b1.7.3/minecraft/bin",
                    "local/workspaces/b1.7.3/conf/mappings.tiny", 2, 4),
            new Target("1.2.5", "server", "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
                    "local/workspaces/1.2.5/minecraft_server/bin",
                    "local/workspaces/1.2.5/conf/mappings.tiny", 3, 5),
            new Target("1.2.5", "client", "games/1.2.5/artifacts/minecraft-1.2.5-client.properties",
                    "local/workspaces/1.2.5/minecraft/bin",
                    "local/workspaces/1.2.5/conf/mappings.tiny", 2, 4)
    };

    private RecompileFpArithAudit() { }

    static void generateBaseline(Path root) throws Exception {
        List<Site> all = new ArrayList<>();
        for (Target target : TARGETS) {
            Path jar = RecompileDefectCheck.officialJarPath(root, target.descriptor);
            Path bin = root.resolve(target.binDir), mappings = root.resolve(target.mappingsPath);
            if (jar == null || !Files.isRegularFile(jar) || !Files.isDirectory(bin) || !Files.isRegularFile(mappings))
                throw new IllegalStateException("missing local target: " + target.game + " " + target.side);
            all.addAll(scanTargetWithStats(target, jar, bin, mappings).sites);
        }
        all.sort(ORDER);
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (Site site : all) out.append(site.toTsvRow()).append('\n');
        Files.writeString(root.resolve(BASELINE), out.toString(), StandardCharsets.UTF_8);
        System.out.println("  wrote " + all.size() + " rows to " + BASELINE);
    }

    static void execute(Path root, boolean strict, boolean report) throws Exception {
        List<Site> baseline = loadBaseline(root.resolve(BASELINE));
        List<String> problems = new ArrayList<>();
        int scannedTargets = 0, totalMethods = 0, totalSites = 0;
        for (Target target : TARGETS) {
            Path jar = RecompileDefectCheck.officialJarPath(root, target.descriptor);
            Path bin = root.resolve(target.binDir), mappings = root.resolve(target.mappingsPath);
            if (jar == null || !Files.isRegularFile(jar) || !Files.isDirectory(bin) || !Files.isRegularFile(mappings))
                continue;
            scannedTargets++;
            TargetScan scan = scanTargetWithStats(target, jar, bin, mappings);
            totalMethods += scan.matchedMethods;
            totalSites += scan.sites.size();
            if (report) {
                for (Site site : scan.sites)
                    System.out.println("  [fp-arith] " + site.game + " " + site.side + " " + site.mappedClass + "#"
                            + site.method + " (" + site.obfClass + ") [" + site.kind + "] OFF="
                            + site.officialExpr + " REC=" + site.recompiledExpr);
            }
            if (strict) {
                for (Site site : scan.sites)
                    problems.add("FP arithmetic defect: " + site.key() + " [" + site.kind + "]");
            } else {
                problems.addAll(verifyRatchet(scan.sites, filterTarget(baseline, target.game, target.side)));
            }
        }
        if (scannedTargets == 0) {
            if (strict)
                throw new IllegalStateException("no official JAR and recompiled bin/ pair found for FP arith");
            System.out.println("  recompile fp arithmetic: local classes absent; baseline verified ("
                    + baseline.size() + " recorded)");
            return;
        }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  recompile fp arithmetic: " + scannedTargets + " target(s), " + totalMethods
                + " methods checked, " + totalSites + " recorded FP arithmetic sites matched baseline");
    }

    public static void main(String[] args) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        if (args.length == 1 && "--generate".equals(args[0])) generateBaseline(root);
        else execute(root, args.length == 1 && "--strict".equals(args[0]),
                args.length == 1 && "--report".equals(args[0]));
    }

    static List<Site> loadBaseline(Path path) throws IOException {
        List<String> lines = Files.readAllLines(path, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !HEADER.equals(lines.get(0)))
            throw new IllegalStateException("invalid header in " + path);
        List<Site> sites = new ArrayList<>();
        Map<String, Site> seen = new LinkedHashMap<>();
        Site previous = null;
        for (int lineNo = 2; lineNo <= lines.size(); lineNo++) {
            String line = lines.get(lineNo - 1);
            if (line.isBlank()) throw new IllegalStateException("blank line in " + path + ":" + lineNo);
            String[] cols = line.split("\t", -1);
            if (cols.length != 8) throw new IllegalStateException("expected 8 columns in " + path + ":" + lineNo);
            Site site = new Site(cols[0], cols[1], cols[2], cols[3], cols[4], cols[5], cols[6], cols[7]);
            validateSite(site, path + ":" + lineNo);
            if (seen.put(site.key(), site) != null)
                throw new IllegalStateException("duplicate FP arithmetic site in " + path + ":" + lineNo);
            if (previous != null && ORDER.compare(previous, site) >= 0)
                throw new IllegalStateException("unsorted FP arithmetic row in " + path + ":" + lineNo);
            previous = site;
            sites.add(site);
        }
        return sites;
    }

    static List<String> verifyRatchet(List<Site> actual, List<Site> recorded) {
        Map<String, Site> actualMap = index(actual), recordedMap = index(recorded);
        List<String> problems = new ArrayList<>();
        for (Site site : actual) {
            Site expected = recordedMap.get(site.key());
            if (expected == null)
                problems.add("new FP arithmetic defect: " + site.key() + " [" + site.kind + "]");
            else if (!expected.equals(site))
                problems.add("changed FP arithmetic defect: " + site.key() + " [" + expected.kind + "->" + site.kind
                        + "]");
        }
        for (Site expected : recorded)
            if (!actualMap.containsKey(expected.key()))
                problems.add("fixed FP arithmetic defect: " + expected.key() + "; remove from " + BASELINE);
        return problems;
    }

    static List<Site> scanTarget(Target target, Path jarPath, Path binDir, Path mappingsPath) throws IOException {
        return scanTargetWithStats(target, jarPath, binDir, mappingsPath).sites;
    }

    private static TargetScan scanTargetWithStats(Target target, Path jarPath, Path binDir, Path mappingsPath)
            throws IOException {
        List<String> mappingLines = Files.readAllLines(mappingsPath, StandardCharsets.UTF_8);
        RecompileDefectCheck.TinyMappings mappings = RecompileDefectCheck.TinyMappings.parse(
                mappingLines, target.classCol, target.memberCol);
        Map<String, BytecodeFpArithmetic.ClassSummary> officialClasses = RecompileDefectCheck.readJar(
                jarPath, BytecodeFpArithmetic::read, BytecodeFpArithmetic.ClassSummary::name);
        List<Site> sites = new ArrayList<>();
        int matchedMethods = 0;
        for (BytecodeFpArithmetic.ClassSummary official : officialClasses.values()) {
            String namedClass = RecompileDefectCheck.mappedClassName(official.name(), mappings, binDir);
            Path mappedFile = binDir.resolve(namedClass + ".class");
            if (!Files.isRegularFile(mappedFile)) continue;
            BytecodeFpArithmetic.ClassSummary mapped = BytecodeFpArithmetic.read(Files.readAllBytes(mappedFile));
            BytecodeFpArithmetic.MethodDiff fieldDiff = BytecodeFpArithmetic.compareFieldConstants(
                    official.finalFpConstants(), mapped.finalFpConstants());
            if (fieldDiff != null)
                sites.add(new Site(target.game, target.side, official.name(), namedClass, "<fields>",
                        fieldDiff.kind(), fieldDiff.officialExpr(), fieldDiff.recompiledExpr()));
            for (var method : official.methods().entrySet()) {
                String mappedKey = RecompileDefectCheck.resolveMethod(official.name(), method.getKey(), owner -> {
                    BytecodeFpArithmetic.ClassSummary c = officialClasses.get(owner);
                    return c == null ? List.of() : RecompileDefectCheck.parentsOf(c.superName(), c.interfaces());
                }, mappings);
                List<String> mappedTrees = mapped.methods().get(mappedKey);
                if (mappedTrees == null) continue;
                matchedMethods++;
                BytecodeFpArithmetic.MethodDiff diff = BytecodeFpArithmetic.compareMethod(
                        method.getValue(), mappedTrees);
                if (diff != null)
                    sites.add(new Site(target.game, target.side, official.name(), namedClass, mappedKey,
                            diff.kind(), diff.officialExpr(), diff.recompiledExpr()));
            }
        }
        sites.sort(ORDER);
        return new TargetScan(sites, matchedMethods);
    }

    private static void validateSite(Site site, String where) {
        if (!GAMES.contains(site.game))
            throw new IllegalStateException("unknown game at " + where + ": " + site.game);
        if (!SIDES.contains(site.side))
            throw new IllegalStateException("unknown side at " + where + ": " + site.side);
        if (!KINDS.contains(site.kind))
            throw new IllegalStateException("unknown kind at " + where + ": " + site.kind);
        if (site.obfClass.isBlank() || site.mappedClass.isBlank() || site.method.isBlank()
                || site.officialExpr.isBlank() || site.recompiledExpr.isBlank())
            throw new IllegalStateException("empty field at " + where);
    }

    private static List<Site> filterTarget(List<Site> baseline, String game, String side) {
        List<Site> out = new ArrayList<>();
        for (Site site : baseline) if (game.equals(site.game) && side.equals(site.side)) out.add(site);
        return out;
    }

    private static Map<String, Site> index(List<Site> sites) {
        Map<String, Site> out = new LinkedHashMap<>(sites.size());
        for (Site site : sites) out.put(site.key(), site);
        return out;
    }

    record Site(String game, String side, String obfClass, String mappedClass, String method,
            String kind, String officialExpr, String recompiledExpr) {
        String key() { return game + "/" + side + "/" + mappedClass + "#" + method; }
        String toTsvRow() {
            return String.join("\t", game, side, obfClass, mappedClass, method, kind, officialExpr, recompiledExpr);
        }
    }

    record Target(String game, String side, String descriptor, String binDir, String mappingsPath,
            int classCol, int memberCol) { }

    private record TargetScan(List<Site> sites, int matchedMethods) { }
}
