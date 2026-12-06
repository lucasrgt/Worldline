import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Compares official Beta 1.7.3 JARs against RetroMCP-recompiled classes to detect floating-point
 * comparison NaN-bias inversions ({@code fcmpl}/{@code fcmpg}, {@code dcmpl}/{@code dcmpg})
 * introduced during decompilation and recompilation.
 */
public final class RecompileDefectCheck {
    static final String BASELINE = "quality/recompile-fp-nan-defects.properties";
    private static final String MAPPINGS = "local/workspaces/b1.7.3/conf/mappings.tiny";
    private static final Side[] SIDES = {
            new Side("server", "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties",
                    "local/workspaces/b1.7.3/minecraft_server/bin", 3, 5),
            new Side("client", "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties",
                    "local/workspaces/b1.7.3/minecraft/bin", 2, 4)
    };
    private final Path root;
    private final boolean strict;
    private final boolean report;

    private RecompileDefectCheck(Path root, boolean strict, boolean report) {
        this.root = root; this.strict = strict; this.report = report;
    }

    public static void main(String[] arguments) {
        boolean strict = arguments.length == 1 && "--strict".equals(arguments[0]);
        boolean report = arguments.length == 1 && "--report".equals(arguments[0]);
        if (arguments.length > 1 || (arguments.length == 1 && !strict && !report)) {
            System.err.println("usage: java tools/harness/RecompileDefectCheck.java [--strict|--report]");
            System.exit(2);
        }
        try {
            new RecompileDefectCheck(Path.of("").toAbsolutePath().normalize(), strict, report).execute();
        } catch (Exception error) {
            System.err.println("recompile defect check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    private void execute() throws Exception {
        executeNanFlipAudit();
        RecompileFpArithAudit.execute(root, strict, report);
    }

    private void executeNanFlipAudit() throws Exception {
        Map<String, Integer> baseline = loadBaseline(root.resolve(BASELINE));
        Path mappingsPath = root.resolve(MAPPINGS);
        if (!Files.isRegularFile(mappingsPath)) {
            if (strict) throw new IllegalStateException("missing RetroMCP mappings: " + MAPPINGS);
            System.out.println("  recompile defects: RetroMCP workspace absent; baseline verified ("
                    + baseline.size() + " recorded)");
            return;
        }
        List<String> mappingLines = Files.readAllLines(mappingsPath, StandardCharsets.UTF_8);
        List<String> problems = new ArrayList<>();
        int scannedSides = 0, totalMethods = 0, totalFlips = 0;
        for (Side side : SIDES) {
            Path jar = officialJarPath(root, side.descriptor), bin = root.resolve(side.binDir);
            if (jar == null || !Files.isRegularFile(jar) || !Files.isDirectory(bin)) continue;
            scannedSides++;
            SideScan result = scanSide(side, jar, bin, mappingLines);
            problems.addAll(result.structuralProblems);
            totalMethods += result.matchedMethods; totalFlips += result.totalFlips;
            if (report) result.details.forEach(System.out::println);
            if (strict) result.flips.forEach((key, count) -> problems.add("FP NaN-flip: " + key + "=" + count));
            else problems.addAll(verifyRatchet(result.flips, filterSide(baseline, side.name)));
        }
        if (scannedSides == 0) {
            if (strict) throw new IllegalStateException("no local official JAR and recompiled bin/ pair found");
            System.out.println("  recompile defects: local classes absent; baseline verified ("
                    + baseline.size() + " recorded)");
            return;
        }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  recompile defects: " + scannedSides + " side(s), " + totalMethods
                + " methods checked, " + totalFlips + " recorded FP NaN-flip sites matched baseline");
    }

    static MethodDiff compareMethod(List<BytecodeFpComparisons.Site> official,
            List<BytecodeFpComparisons.Site> mapped) {
        if (official.size() != mapped.size())
            return new MethodDiff(0, List.of(), "FP comparison count changed: "
                    + official.size() + " -> " + mapped.size());
        List<String> transitions = new ArrayList<>();
        for (int i = 0; i < official.size(); i++) {
            BytecodeFpComparisons.Site left = official.get(i), right = mapped.get(i);
            if (left.precision() != right.precision() || !left.cut().equals(right.cut()))
                return new MethodDiff(0, List.of(), "FP comparison cut changed at #" + i + ": "
                        + left.transition(right));
            if (!left.sameSemantics(right)) transitions.add(left.transition(right));
        }
        return new MethodDiff(transitions.size(), transitions, null);
    }

    static List<String> verifyRatchet(Map<String, Integer> actual, Map<String, Integer> recorded) {
        List<String> problems = new ArrayList<>();
        actual.forEach((key, count) -> {
            Integer expected = recorded.get(key);
            if (expected == null) problems.add("new FP NaN-flip defect: " + key + "=" + count);
            else if (count > expected)
                problems.add("FP NaN-flip count grew: " + key + " (" + count + ">" + expected + ")");
            else if (count < expected)
                problems.add("FP NaN-flip shrank: " + key + " (" + count + "<" + expected + "); lower baseline");
        });
        for (String key : recorded.keySet())
            if (!actual.containsKey(key))
                problems.add("fixed FP NaN-flip defect: " + key + "; remove from " + BASELINE);
        return problems;
    }

    static Map<String, Integer> loadBaseline(Path path) throws IOException {
        Properties values = StrictProperties.load(path);
        if (!"1".equals(values.remove("schema"))) throw new IllegalStateException("invalid schema in " + path);
        Map<String, Integer> map = new TreeMap<>();
        for (String key : values.stringPropertyNames()) {
            if (!key.startsWith("server.") && !key.startsWith("client."))
                throw new IllegalStateException("unexpected baseline key prefix: " + key);
            int count = Integer.parseInt(values.getProperty(key).trim());
            if (count <= 0) throw new IllegalStateException("non-positive flip count for " + key);
            map.put(key, count);
        }
        return map;
    }

    private static Map<String, Integer> filterSide(Map<String, Integer> baseline, String side) {
        String prefix = side + ".";
        Map<String, Integer> result = new TreeMap<>();
        baseline.forEach((key, count) -> { if (key.startsWith(prefix)) result.put(key, count); });
        return result;
    }

    static Path officialJarPath(Path root, String descriptorPath) throws IOException {
        Path descriptor = root.resolve(descriptorPath);
        if (!Files.isRegularFile(descriptor)) return null;
        String localPath = StrictProperties.load(descriptor).getProperty("local.path");
        return localPath == null || localPath.isBlank() ? null : root.resolve(localPath.trim()).normalize();
    }

    private static SideScan scanSide(Side side, Path jarPath, Path binDir, List<String> mappingLines)
            throws IOException {
        TinyMappings mappings = TinyMappings.parse(mappingLines, side.classCol, side.memberCol);
        Map<String, BytecodeFpComparisons.ClassSummary> officialClasses = readJar(jarPath,
                BytecodeFpComparisons::read, BytecodeFpComparisons.ClassSummary::name);
        Map<String, Integer> flips = new TreeMap<>();
        List<String> structural = new ArrayList<>(), details = new ArrayList<>();
        int matchedMethods = 0, totalFlips = 0;
        for (BytecodeFpComparisons.ClassSummary official : officialClasses.values()) {
            String namedClass = mappedClassName(official.name(), mappings, binDir);
            Path mappedFile = binDir.resolve(namedClass + ".class");
            if (!Files.isRegularFile(mappedFile)) continue;
            BytecodeFpComparisons.ClassSummary mapped = BytecodeFpComparisons.read(Files.readAllBytes(mappedFile));
            for (var method : official.methods().entrySet()) {
                String mappedKey = resolveMethod(official.name(), method.getKey(), owner -> {
                    BytecodeFpComparisons.ClassSummary c = officialClasses.get(owner);
                    return c == null ? List.of() : parentsOf(c.superName(), c.interfaces());
                }, mappings);
                List<BytecodeFpComparisons.Site> mappedSites = mapped.methods().get(mappedKey);
                if (mappedSites == null) continue;
                matchedMethods++;
                MethodDiff diff = compareMethod(method.getValue(), mappedSites);
                String fullKey = side.name + "." + namedClass + "#" + mappedKey;
                if (diff.error != null) structural.add(fullKey + ": " + diff.error);
                else if (diff.flipCount > 0) {
                    flips.put(fullKey, diff.flipCount);
                    totalFlips += diff.flipCount;
                    details.add(fullKey + " (" + official.name() + "#" + method.getKey() + "): "
                            + diff.flipCount + " " + diff.transitions);
                }
            }
        }
        return new SideScan(flips, structural, details, matchedMethods, totalFlips);
    }

    @FunctionalInterface
    interface ClassDecoder<T> { T decode(byte[] bytes) throws IOException; }

    static <T> Map<String, T> readJar(Path jarPath, ClassDecoder<T> decoder,
            java.util.function.Function<T, String> namer) throws IOException {
        Map<String, T> classes = new TreeMap<>();
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            for (Enumeration<JarEntry> entries = jar.entries(); entries.hasMoreElements(); ) {
                JarEntry entry = entries.nextElement();
                if (!entry.getName().endsWith(".class")) continue;
                try (InputStream in = jar.getInputStream(entry)) {
                    T summary = decoder.decode(in.readAllBytes());
                    classes.put(namer.apply(summary), summary);
                }
            }
        }
        return classes;
    }

    static List<String> parentsOf(String superName, List<String> interfaces) {
        List<String> parents = new ArrayList<>(interfaces.size() + 1);
        if (superName != null) parents.add(superName);
        parents.addAll(interfaces);
        return parents;
    }

    static String mappedClassName(String obf, TinyMappings mappings, Path binDir) {
        String mapped = mappings.obfToNamed.get(obf);
        if (mapped != null) return mapped;
        if (obf.indexOf('/') < 0 && Files.isRegularFile(binDir.resolve("net/minecraft/src/" + obf + ".class")))
            return "net/minecraft/src/" + obf;
        return obf;
    }

    static String resolveMethod(String obfOwner, String obfMethodKey,
            java.util.function.Function<String, List<String>> parentsLookup, TinyMappings mappings) {
        int paren = obfMethodKey.indexOf('(');
        String name = obfMethodKey.substring(0, paren), desc = obfMethodKey.substring(paren);
        if ("<init>".equals(name) || "<clinit>".equals(name))
            return name + remapDescriptor(desc, mappings.obfToNamed);
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(obfOwner);
        while (!queue.isEmpty()) {
            String owner = queue.poll();
            if (!seen.add(owner)) continue;
            Map<String, String> ownerMethods = mappings.obfMethodToNamed.get(owner);
            if (ownerMethods != null && ownerMethods.containsKey(obfMethodKey)) return ownerMethods.get(obfMethodKey);
            queue.addAll(parentsLookup.apply(owner));
        }
        return name + remapDescriptor(desc, mappings.obfToNamed);
    }

    static String remapDescriptor(String descriptor, Map<String, String> classMap) {
        StringBuilder out = new StringBuilder(descriptor.length());
        for (int i = 0; i < descriptor.length(); i++) {
            char ch = descriptor.charAt(i);
            if (ch == 'L') {
                int semi = descriptor.indexOf(';', i);
                String name = descriptor.substring(i + 1, semi);
                out.append('L').append(classMap.getOrDefault(name, name)).append(';');
                i = semi;
            } else out.append(ch);
        }
        return out.toString();
    }

    record MethodDiff(int flipCount, List<String> transitions, String error) { }
    private record Side(String name, String descriptor, String binDir, int classCol, int memberCol) { }
    private record SideScan(Map<String, Integer> flips, List<String> structuralProblems,
            List<String> details, int matchedMethods, int totalFlips) { }

    record TinyMappings(Map<String, String> obfToNamed, Map<String, Map<String, String>> obfMethodToNamed) {
        static TinyMappings parse(List<String> lines, int classCol, int memberCol) {
            Map<String, String> obfToNamed = new HashMap<>(), namedToObf = new HashMap<>();
            for (String line : lines) {
                String[] parts = line.split("\t", -1);
                if ("c".equals(parts[0]) && parts.length > classCol && !parts[classCol].isEmpty()) {
                    obfToNamed.put(parts[classCol], parts[1]);
                    namedToObf.put(parts[1], parts[classCol]);
                }
            }
            Map<String, Map<String, String>> methods = new HashMap<>();
            String currentObf = "";
            for (String line : lines) {
                String[] parts = line.split("\t", -1);
                if ("c".equals(parts[0])) currentObf = parts.length > classCol ? parts[classCol] : "";
                else if (!currentObf.isEmpty() && parts.length > memberCol
                        && !parts[memberCol].isEmpty() && "m".equals(parts[1])) {
                    methods.computeIfAbsent(currentObf, ignored -> new HashMap<>())
                            .put(parts[memberCol] + remapDescriptor(parts[2], namedToObf), parts[3] + parts[2]);
                }
            }
            return new TinyMappings(obfToNamed, methods);
        }
    }
}
