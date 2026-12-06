import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gate check for the server main-prefix censuses ({@code census/run-loop/server-main-census.tsv} for Beta
 * 1.7.3, {@code census/run-loop/server-main-census-1.2.5.tsv} for 1.2.5).
 *
 * <p>Every harness oracle that builds a server without running {@code MinecraftServer.main}
 * replaces what the official main does before the tick loop: {@code MinecraftServer.main} itself
 * (StatList init at offset 0, which class-initializes Block and Item) and {@code startServer}
 * (console handler, property loading, listener, configuration manager, entity trackers). Each
 * census row is one call site or field write of those two methods, read from the official server
 * JAR in RetroMCP names, with a status per oracle: {@code replayed}, {@code replayed(via CALL)},
 * {@code skipped(reason)} or {@code reimplemented(PATH: proof)}, checked like the client run-loop
 * census (RunLoopCensusCheck) against the oracle's mapped-twin sources.
 *
 * <p>A second check covers the official twins too: in every harness source that constructs
 * {@code new MinecraftServer()}, a StatList init call ({@code gg.a()} in Beta 1.7.3, {@code ky.a()}
 * in 1.2.5, {@code StatList.func_27092_a()} in mapped sources) comes before the first construction.
 */
public final class ServerMainCensusCheck {
    private static final String SERVER = "net/minecraft/server/MinecraftServer";
    static final RunLoopCensusCheck.Game B173 = new RunLoopCensusCheck.Game("b1.7.3",
            "census/run-loop/server-main-census.tsv", List.of("lockstep", "saves", "terrain", "census"), loops(),
            Map.of("lockstep", List.of("oracles/server-simulation/mapped"),
                    "saves", List.of("oracles/saves/mapped"),
                    "terrain", List.of("oracles/worldgen/mapped"),
                    "census", List.of("census/functional/recorder/mapped")),
            List.of(), SubsystemExtractor.SERVER_DESC, SubsystemMappings.TINY_PATH);
    static final RunLoopCensusCheck.Game MC125 = new RunLoopCensusCheck.Game("1.2.5",
            "census/run-loop/server-main-census-1.2.5.tsv", List.of("lockstep", "saves", "terrain"), loops(),
            Map.of("lockstep", List.of("oracles/server-simulation/mapped125"),
                    "saves", List.of("oracles/saves/mapped125"),
                    "terrain", List.of("oracles/worldgen/mapped125")),
            List.of(), "games/1.2.5/artifacts/minecraft-1.2.5-server.properties",
                    "local/workspaces/1.2.5/conf/mappings.tiny");
    private static final Pattern CONSTRUCT = Pattern.compile("new\\s+MinecraftServer\\s*\\(\\s*\\)");
    private static final Pattern STAT_INIT =
            Pattern.compile("(?<![\\w.])(?:gg|ky)\\.a\\(\\)|StatList\\.func_27092_a\\(\\)");

    private ServerMainCensusCheck() { }

    private static Map<String, String[]> loops() {
        return RunLoopCensusCheck.ordered(
                "MinecraftServer.main", new String[] {SERVER, "main", "([Ljava/lang/String;)V"},
                "MinecraftServer.startServer", new String[] {SERVER, "startServer", "()Z"});
    }

    public static void main(String[] arguments) {
        try {
            Path root = Path.of("").toAbsolutePath().normalize();
            if (arguments.length == 2 && "--print".equals(arguments[0])) {
                RunLoopCensusCheck.Game game = arguments[1].equals("1.2.5") ? MC125 : B173;
                for (Map.Entry<String, Integer> entry : extract(root, game).entrySet())
                    System.out.println(entry.getKey() + "\t" + entry.getValue());
                return;
            }
            if (arguments.length > 0)
                throw new IllegalArgumentException("usage: ServerMainCensusCheck [--print GAME]");
            for (RunLoopCensusCheck.Game game : List.of(B173, MC125)) execute(root, game);
            prefixes(root);
        } catch (Exception error) {
            System.err.println("server main census check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static void execute(Path root, RunLoopCensusCheck.Game game) throws IOException {
        Map<String, RunLoopCensusCheck.Row> rows = RunLoopCensusCheck.read(root.resolve(game.census()), game);
        List<String> problems = new ArrayList<>();
        Map<String, Integer> sites = inputsPresent(root, game) ? extract(root, game) : null;
        if (sites != null) {
            for (Map.Entry<String, Integer> site : sites.entrySet()) {
                RunLoopCensusCheck.Row row = rows.get(site.getKey());
                if (row == null) problems.add("vanilla call site not in the census: " + site.getKey());
                else if (row.count() != site.getValue())
                    problems.add(site.getKey() + " has " + site.getValue() + " call sites, census says "
                            + row.count());
            }
            for (RunLoopCensusCheck.Row row : rows.values())
                if (!sites.containsKey(row.key()))
                    problems.add("census row is not a vanilla call site: " + row.key());
        }
        for (String column : game.columns()) {
            String sources = RunLoopCensusCheck.sources(root, game, column);
            for (RunLoopCensusCheck.Row row : rows.values())
                if (row.loop().equals(RunLoopCensusCheck.BOUNDARY)) problems.add("no boundary rows: " + row.key());
                else RunLoopCensusCheck.check(root, rows, row, column, row.status(column), sources, problems);
        }
        if (!problems.isEmpty()) throw new IllegalStateException(game.id() + " " + problems.size() + " problems:\n  "
                + String.join("\n  ", problems));
        long replayed = rows.values().stream().filter(r -> r.status("lockstep").startsWith("replayed")).count();
        System.out.println("  server main census " + game.id() + " (" + (sites != null ? "bytecode-verified"
                : "rows-only") + "): " + rows.size() + " rows, " + replayed + " replayed by the server lockstep");
    }

    /** Every tracked harness source that constructs a MinecraftServer runs StatList init first. */
    static void prefixes(Path root) throws Exception {
        List<String> missing = new ArrayList<>();
        int checked = 0;
        String tracked = ProcessCapture.require(root, List.of("git", "ls-files", "tools/harness"), 60);
        for (String relative : tracked.lines().filter(line -> line.endsWith(".java")).sorted().toList()) {
            Path file = root.resolve(relative);
            if (!Files.isRegularFile(file)) continue;
            String text = Files.readString(file, StandardCharsets.UTF_8);
            Matcher construct = CONSTRUCT.matcher(text);
            if (!construct.find() || file.getFileName().toString().equals("ServerMainCensusCheck.java")) continue;
            checked++;
            Matcher init = STAT_INIT.matcher(text);
            if (!init.find() || init.start() > construct.start()) missing.add(relative);
        }
        if (!missing.isEmpty()) throw new IllegalStateException("new MinecraftServer() without StatList init first "
                + "(MinecraftServer.main offset 0):\n  " + String.join("\n  ", missing));
        System.out.println("  server main prefix: " + checked
                + " sources run StatList init before new MinecraftServer()");
    }

    static boolean inputsPresent(Path root, RunLoopCensusCheck.Game game) throws IOException {
        Path jar = SubsystemExtractor.officialJar(root, game.jarDesc());
        return jar != null && Files.isRegularFile(jar) && Files.isRegularFile(root.resolve(game.tiny()));
    }

    static Map<String, Integer> extract(Path root, RunLoopCensusCheck.Game game) throws IOException {
        Path jar = SubsystemExtractor.officialJar(root, game.jarDesc());
        if (jar == null || !Files.isRegularFile(jar)) throw new IllegalStateException("missing official server JAR");
        return RunLoopCensusCheck.extract(SubsystemClassFile.readJar(jar),
                SubsystemMappings.loadServer(root.resolve(game.tiny())), game);
    }
}
