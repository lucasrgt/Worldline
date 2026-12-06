import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;

/** Fails when a path, smoke, key, or binary rule that an external oracle consumer relies on breaks. */
final class OracleConsumerCheck {
    static final String CONTRACT = "gate/architecture/oracle-consumers.properties";
    /** Official or mod archives, compiled classes, and AppCDS archives (they embed game classes). */
    static final List<String> BINARY = List.of(".jar", ".zip", ".class", ".litemod", ".jsa");

    private OracleConsumerCheck() { }

    public static void main(String[] arguments) throws Exception {
        execute(Path.of("").toAbsolutePath().normalize());
    }

    static void execute(Path root) throws Exception {
        Properties contract = load(root.resolve(CONTRACT));
        List<String> missing = new ArrayList<>();
        require(root, missing, contract.getProperty("root.marker", ""), true);
        String census = required(contract, "census.path");
        require(root, missing, census, true);
        for (String file : list(contract, "census.files")) require(root, missing, census + "/" + file, false);
        String columns = required(contract, "census.columns");
        for (String file : List.of("b1.7.3/claims.tsv", "b1.7.3/entities/claims.tsv")) {
            Path path = root.resolve(census).resolve(file);
            if (Files.isRegularFile(path) && !firstLine(path).equals(columns.replace(',', '\t')))
                missing.add(census + "/" + file + " header");
        }
        require(root, missing, required(contract, "jar.client"), null);
        require(root, missing, required(contract, "jar.server"), null);
        String lockstep = required(contract, "lockstep.dir");
        for (String name : list(contract, "lockstep.names")) {
            require(root, missing, lockstep + "/" + name + ".script", false);
            require(root, missing, lockstep + "/" + name + ".sha256", false);
        }
        for (String file : list(contract, "published.files")) require(root, missing, file, false);
        List<String> smokes = new ArrayList<>(list(contract, "lazuli.smokes"));
        smokes.addAll(list(contract, "census.smokes"));
        for (String id : smokes) {
            Path descriptor = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id)
                    .resolve("smoke.properties");
            if (!Files.isRegularFile(descriptor)) { missing.add("evidence/b1.7.3/vanilla/protocol/smokes/" + id
                    + "/smoke.properties"); continue; }
            Properties smoke = load(descriptor);
            for (String key : list(contract, "smoke." + id + ".keys"))
                if (smoke.getProperty(key) == null) missing.add(id + ":" + key);
        }
        if (!missing.isEmpty())
            throw new IllegalStateException("oracle consumer contract broken: " + String.join(", ", missing));
        List<String> binaries = trackedBinaries(root);
        if (!binaries.isEmpty())
            throw new IllegalStateException("tracked binary files are forbidden: " + String.join(", ", binaries));
        System.out.println("  oracle consumers: " + smokes.size() + " smokes, "
                + list(contract, "published.files").size() + " published files, "
                + list(contract, "lockstep.names").size() + " lockstep scripts; no tracked binaries");
    }

    /** {@code directory}: true for a directory, false for a regular file, null for local-only paths. */
    private static void require(Path root, List<String> missing, String relative, Boolean directory) {
        if (relative.isBlank() || relative.contains("..")) { missing.add("<invalid " + relative + ">"); return; }
        if (directory == null) return;
        Path path = root.resolve(relative);
        if (directory ? !Files.isDirectory(path) : !Files.isRegularFile(path)) missing.add(relative);
    }

    static List<String> trackedBinaries(Path root) throws Exception {
        return trackedBinaries(new ProcessBuilder("git", "ls-files", "-z").directory(root.toFile()));
    }

    /** {@code git}: a ProcessBuilder for {@code git ls-files -z}, so a self-test can isolate its environment. */
    static List<String> trackedBinaries(ProcessBuilder git) throws Exception {
        Process process = git.redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (process.waitFor() != 0) throw new IllegalStateException("git ls-files failed: " + output.trim());
        List<String> found = new ArrayList<>();
        for (String path : output.split("\0"))
            if (forbidden(path)) found.add(path);
        return found;
    }

    static boolean forbidden(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        return BINARY.stream().anyMatch(lower::endsWith);
    }

    private static String firstLine(Path path) throws IOException {
        try (var lines = Files.lines(path, StandardCharsets.UTF_8)) { return lines.findFirst().orElse(""); }
    }

    private static List<String> list(Properties properties, String key) {
        String value = properties.getProperty(key, "").trim();
        return value.isEmpty() ? List.of() : Arrays.stream(value.split(",")).map(String::trim).toList();
    }

    private static String required(Properties properties, String key) {
        String value = properties.getProperty(key);
        if (value == null || value.isBlank()) throw new IllegalStateException(CONTRACT + " lacks " + key);
        return value.trim();
    }

    static Properties load(Path path) throws IOException {
        Properties properties = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) { properties.load(reader); }
        return properties;
    }
}
