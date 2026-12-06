import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Gate check for the client run-loop censuses ({@code census/run-loop/run-loop-census.tsv} for Beta 1.7.3,
 * {@code census/run-loop/run-loop-census-1.2.5.tsv} for 1.2.5).
 *
 * <p>The census lists every call and field write the vanilla Beta 1.7.3 client makes per frame
 * ({@code Minecraft.run}, {@code EntityRenderer.updateCameraAndRender}, {@code
 * EntityRenderer.renderWorld}) and per tick ({@code Minecraft.runTick}), plus every vanilla method
 * the client lockstep boundaries override. Each row says, for the client lockstep driver, the
 * render oracle's twin and the real-window driver, whether the call is {@code replayed},
 * {@code skipped(reason)} or {@code reimplemented(proof)}. The real-window driver runs the vanilla
 * {@code Minecraft.run} itself, so its rows may be {@code replayed(via Minecraft.run()V)}.
 *
 * <p>Checks: the rows of the four loops equal the call sites read from the official client JAR
 * (when it and the RetroMCP mappings are present locally; otherwise only the committed rows are
 * checked); the boundary rows equal the overrides in the driver sources; every {@code replayed}
 * row is called from the driver or twin sources (or reached through a replayed {@code via} row);
 * every {@code reimplemented} proof names a file that exists.
 *
 * <p>The 1.2.5 census has one status column, the 1.2.5 client lockstep driver ({@code driver125}).
 * Its loops are the 1.2.5 frame, which {@code Minecraft.run} hands to {@code Minecraft.runGameLoop},
 * the tick and the same two EntityRenderer methods, read from the official 1.2.5 client JAR with the
 * 1.2.5 RetroMCP mappings.
 */
public final class RunLoopCensusCheck {
    static final String BOUNDARY = "boundary";
    /** The window driver runs the vanilla loop itself: its rows may hang off this root. */
    static final String WINDOW_ROOT = "Minecraft.run()V";
    private static final Pattern STATUS = Pattern.compile(
            "replayed|replayed\\(via \\S+\\)|skipped\\(.+\\)|reimplemented\\(([^ :()]+): .+\\)|-");

    /** One game's census: its file, loops, status columns, driver sources and official inputs. */
    record Game(String id, String census, List<String> columns, Map<String, String[]> methods,
            Map<String, List<String>> sources, List<String> boundarySources, String jarDesc, String tiny) {
        List<String> loops() { return List.copyOf(methods.keySet()); }
        String header() { return "loop\tcall\tcount\t" + String.join("\t", columns); }
    }

    static final Game B173 = new Game("b1.7.3", "census/run-loop/run-loop-census.tsv",
            List.of("clientstep", "render", "window"), ordered(
            "Minecraft.run", new String[] {"net/minecraft/client/Minecraft", "run", "()V"},
            "Minecraft.runTick", new String[] {"net/minecraft/client/Minecraft", "runTick", "()V"},
            "EntityRenderer.updateCameraAndRender",
            new String[] {"net/minecraft/src/EntityRenderer", "updateCameraAndRender", "(F)V"},
            "EntityRenderer.renderWorld", new String[] {"net/minecraft/src/EntityRenderer", "renderWorld", "(FJ)V"}),
            Map.of("clientstep", List.of("oracles/client-simulation/driver"),
                    "render", List.of("oracles/rendering/mapped", "oracles/rendering/common"),
                    "window", List.of("oracles/client-simulation/driver")),
            List.of("oracles/client-simulation/driver/ClientstepBoundaries.java",
                    "oracles/client-simulation/driver/ClientstepFeel.java",
                    "oracles/client-simulation/driver/ClientstepFlatWorld.java",
                    "oracles/client-simulation/driver/ClientstepWindowMain.java"),
            SubsystemExtractor.CLIENT_DESC, SubsystemMappings.TINY_PATH);
    static final Game MC125 = new Game("1.2.5", "census/run-loop/run-loop-census-1.2.5.tsv", List.of("clientstep"),
            ordered(
            "Minecraft.run", new String[] {"net/minecraft/client/Minecraft", "run", "()V"},
            "Minecraft.runGameLoop", new String[] {"net/minecraft/client/Minecraft", "runGameLoop", "()V"},
            "Minecraft.runTick", new String[] {"net/minecraft/client/Minecraft", "runTick", "()V"},
            "EntityRenderer.updateCameraAndRender",
            new String[] {"net/minecraft/src/EntityRenderer", "updateCameraAndRender", "(F)V"},
            "EntityRenderer.renderWorld", new String[] {"net/minecraft/src/EntityRenderer", "renderWorld", "(FJ)V"}),
            Map.of("clientstep", List.of("oracles/client-simulation/driver125")),
            List.of("oracles/client-simulation/driver125/ClientstepBoundaries.java",
                    "oracles/client-simulation/driver125/ClientstepFlatWorld.java"),
            "games/1.2.5/artifacts/minecraft-1.2.5-client.properties", "local/workspaces/1.2.5/conf/mappings.tiny");
    static final List<Game> GAMES = List.of(B173, MC125);

    static Map<String, String[]> ordered(Object... pairs) {
        Map<String, String[]> out = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2)
            out.put((String) pairs[index], (String[]) pairs[index + 1]);
        return out;
    }

    private RunLoopCensusCheck() { }

    public static void main(String[] arguments) {
        boolean print = arguments.length == 1 && "--print".equals(arguments[0]);
        boolean strict = arguments.length == 1 && "--strict".equals(arguments[0]);
        try {
            Path root = Path.of("").toAbsolutePath().normalize();
            if (print || arguments.length == 2 && "--print".equals(arguments[0])) {
                Game game = arguments.length == 2 ? game(arguments[1]) : B173;
                for (Map.Entry<String, Integer> entry : extract(root, game).entrySet())
                    System.out.println(entry.getKey() + "\t" + entry.getValue());
                return;
            }
            if (arguments.length > 0 && !strict)
                throw new IllegalArgumentException("usage: RunLoopCensusCheck [--strict|--print [GAME]]");
            for (Game game : GAMES) execute(root, game, strict);
        } catch (Exception error) {
            System.err.println("run-loop census check failed: " + error.getMessage());
            System.exit(1);
        }
    }

    static Game game(String id) {
        for (Game game : GAMES) if (game.id.equals(id)) return game;
        throw new IllegalArgumentException("unknown game " + id);
    }

    static void execute(Path root, Game game, boolean strict) throws IOException {
        Map<String, Row> rows = read(root.resolve(game.census), game);
        List<String> problems = new ArrayList<>();
        Map<String, Integer> sites = null;
        if (inputsPresent(root, game)) sites = extract(root, game);
        else if (strict)
            throw new IllegalStateException(game.id + " official client JAR or RetroMCP mappings absent");
        if (sites != null) {
            for (Map.Entry<String, Integer> site : sites.entrySet()) {
                Row row = rows.get(site.getKey());
                if (row == null) problems.add("vanilla call site not in the census: " + site.getKey());
                else if (row.count != site.getValue())
                    problems.add(site.getKey() + " has " + site.getValue() + " call sites, census says " + row.count);
            }
            for (Row row : rows.values())
                if (!row.loop.equals(BOUNDARY) && !sites.containsKey(row.key()))
                    problems.add("census row is not a vanilla call site: " + row.key());
        }
        Map<String, Integer> overrides = overrides(root, game);
        for (String key : overrides.keySet())
            if (!rows.containsKey(key)) problems.add("boundary override not in the census: " + key);
        for (Row row : rows.values())
            if (row.loop.equals(BOUNDARY) && !overrides.containsKey(row.key()))
                problems.add("census boundary row has no override: " + row.key());
            else if (row.loop.equals(BOUNDARY) && overrides.get(row.key()) != row.count)
                problems.add(row.key() + " has " + overrides.get(row.key()) + " overrides, census says " + row.count);
        for (String column : game.columns) {
            String sources = sources(root, game, column);
            for (Row row : rows.values())
                check(root, rows, row, column, row.status(column), sources, problems);
        }
        if (!problems.isEmpty()) throw new IllegalStateException(game.id + " " + problems.size() + " problems:\n  "
                + String.join("\n  ", problems));
        long replayed = rows.values().stream().filter(r -> r.status("clientstep").startsWith("replayed")).count();
        System.out.println("  run-loop census " + game.id + " (" + (sites != null ? "bytecode-verified" : "rows-only")
                + "): " + rows.size() + " rows, " + replayed + " replayed by the client lockstep");
    }

    static void check(Path root, Map<String, Row> rows, Row row, String column, String status,
            String sources, List<String> problems) {
        Matcher matcher = STATUS.matcher(status);
        if (!matcher.matches()) {
            problems.add(row.key() + " " + column + " status is malformed: " + status);
            return;
        }
        if (status.equals("-")) {
            if (!row.loop.equals(BOUNDARY) || column.equals("clientstep"))
                problems.add(row.key() + " " + column + " needs a status");
        } else if (status.equals("replayed") && row.loop.equals(BOUNDARY)) {
            String name = row.call.substring(row.call.indexOf('.') + 1, row.call.indexOf('/'));
            if (!sources.contains("super." + name + "("))
                problems.add(row.key() + " is marked replayed but the override never calls the vanilla body");
        } else if (status.equals("replayed")) {
            if (!called(sources, row.call))
                problems.add(row.key() + " is marked replayed but the " + column + " sources never make it");
        } else if (status.startsWith("replayed(via ")) {
            String via = status.substring("replayed(via ".length(), status.length() - 1);
            boolean reached = column.equals("window") && via.equals(WINDOW_ROOT)
                    && called(sources, "Minecraft.startGame()V")
                    || rows.values().stream().anyMatch(other -> !other.loop.equals(BOUNDARY)
                    && other.call.equals(via) && other.status(column).startsWith("replayed"));
            if (!reached)
                problems.add(row.key() + " " + column + " is replayed via " + via + ", which is not replayed");
        } else if (matcher.group(1) != null && !proofExists(root, matcher.group(1))) {
            problems.add(row.key() + " " + column + " proof does not exist: " + matcher.group(1));
        }
    }

    /** A proof is a file, or FILE#anchor naming one of its Markdown headings. */
    static boolean proofExists(Path root, String proof) {
        int hash = proof.indexOf('#');
        Path file = root.resolve(hash < 0 ? proof : proof.substring(0, hash));
        if (!Files.isRegularFile(file)) return false;
        if (hash < 0) return true;
        String anchor = proof.substring(hash + 1);
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8))
                if (line.startsWith("#") && line.replaceFirst("^#+\\s*", "").toLowerCase(java.util.Locale.ROOT)
                        .replaceAll("[^a-z0-9 -]", "").replace(' ', '-').equals(anchor)) return true;
        } catch (IOException error) {
            return false;
        }
        return false;
    }

    /** True when the sources call the method, or write the field, a census call names. */
    static boolean called(String sources, String call) {
        String name;
        boolean put = call.startsWith("put ");
        String member = put ? call.substring(4) : call.substring(0, call.indexOf('('));
        name = member.substring(member.lastIndexOf('.') + 1);
        if (name.equals("<init>")) {
            String type = member.substring(0, member.lastIndexOf('.'));
            type = type.substring(type.lastIndexOf('/') + 1);
            String pattern = "new\\s+(?:[\\w.]+\\.)?" + Pattern.quote(type) + "\\s*\\(";
            return Pattern.compile(pattern).matcher(sources).find();
        }
        String quoted = Pattern.quote(name);
        Pattern pattern = put ? Pattern.compile("\\." + quoted + "\\s*=[^=]|:" + quoted + "\"")
                : Pattern.compile("\\." + quoted + "\\s*\\(|:" + quoted + ":|\"" + quoted + "\"");
        return pattern.matcher(sources).find();
    }

    static String sources(Path root, Game game, String column) throws IOException {
        StringBuilder text = new StringBuilder();
        for (String directory : game.sources.get(column))
            try (Stream<Path> files = Files.list(root.resolve(directory))) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).sorted().toList())
                    text.append(Files.readString(file, StandardCharsets.UTF_8)).append('\n');
            }
        return text.toString();
    }

    /** Every vanilla method a boundary class overrides, as {@code boundary\tOwner.name}. */
    static Map<String, Integer> overrides(Path root, Game game) throws IOException {
        Pattern type = Pattern.compile(
                "class\\s+(\\w+)(?:\\s+extends\\s+([\\w.]+))?(?:\\s+implements\\s+([\\w.]+))?");
        Pattern method = Pattern.compile("@Override\\s+public\\s+[\\w.<>\\[\\]]+\\s+(\\w+)\\s*\\(([^)]*)\\)");
        Map<String, Integer> out = new TreeMap<>();
        for (String file : game.boundarySources) {
            String text = Files.readString(root.resolve(file), StandardCharsets.UTF_8);
            Matcher classes = type.matcher(text);
            List<int[]> spans = new ArrayList<>();
            List<String> owners = new ArrayList<>();
            while (classes.find()) {
                spans.add(new int[] {classes.start()});
                String owner = classes.group(2) != null ? classes.group(2)
                        : classes.group(3) != null ? classes.group(3) : classes.group(1);
                owners.add(owner.substring(owner.lastIndexOf('.') + 1));
            }
            Matcher methods = method.matcher(text);
            while (methods.find()) {
                String owner = null;
                for (int index = 0; index < spans.size(); index++)
                    if (spans.get(index)[0] < methods.start()) owner = owners.get(index);
                if (owner == null) continue;
                int arity = methods.group(2).isBlank() ? 0 : methods.group(2).split(",").length;
                out.merge(BOUNDARY + "\t" + owner + "." + methods.group(1) + "/" + arity, 1, Integer::sum);
            }
        }
        return out;
    }

    /** True when the game's official client JAR and its RetroMCP mappings are present locally. */
    static boolean inputsPresent(Path root, Game game) throws IOException {
        Path jar = SubsystemExtractor.officialJar(root, game.jarDesc);
        if (game == B173 && !SubsystemExtractor.localInputsPresent(root)) return false;
        return jar != null && Files.isRegularFile(jar) && Files.isRegularFile(root.resolve(game.tiny));
    }

    /** The call sites and field writes of the loop methods in the game's official client JAR. */
    static Map<String, Integer> extract(Path root, Game game) throws IOException {
        Path jar = SubsystemExtractor.officialJar(root, game.jarDesc);
        if (jar == null || !Files.isRegularFile(jar)) throw new IllegalStateException("missing official client JAR");
        return extract(SubsystemClassFile.readJar(jar), SubsystemMappings.loadClient(root.resolve(game.tiny)), game);
    }

    /** The call sites and field writes of the game's loop methods in one official JAR's classes. */
    static Map<String, Integer> extract(Map<String, SubsystemClassFile.ClassInfo> classes, SubsystemMappings map,
            Game game) {
        Map<String, Integer> out = new TreeMap<>();
        for (String loop : game.loops()) {
            String[] target = game.methods.get(loop);
            SubsystemClassFile.ClassInfo owner = classes.get(map.obfClass(target[0]));
            if (owner == null) throw new IllegalStateException("official JAR has no " + target[0]);
            SubsystemClassFile.MethodInfo found = null;
            for (SubsystemClassFile.MethodInfo method : owner.methods())
                if (map.methodName(owner.name(), method.name(), method.desc(), classes).equals(target[1])
                        && map.descToNamed(method.desc()).equals(target[2])) found = method;
            if (found == null) throw new IllegalStateException("official JAR has no " + loop);
            for (SubsystemClassFile.Insn insn : found.insns()) {
                String call;
                if (insn.isInvoke()) {
                    call = shortName(map.className(insn.owner())) + "."
                            + map.methodName(insn.owner(), insn.name(), insn.desc(), classes)
                            + shortDesc(map.descToNamed(insn.desc()));
                } else if (insn.op() == SubsystemClassFile.OP_PUTFIELD
                        || insn.op() == SubsystemClassFile.OP_PUTSTATIC) {
                    call = "put " + shortName(map.className(insn.owner())) + "."
                            + map.fieldName(insn.owner(), insn.name(), insn.desc(), classes);
                } else {
                    continue;
                }
                out.merge(loop + "\t" + call, 1, Integer::sum);
            }
        }
        return out;
    }

    static String shortName(String named) {
        return named.replace("net/minecraft/src/", "").replace("net/minecraft/client/", "")
                .replace("net/minecraft/server/", "");
    }

    static String shortDesc(String desc) {
        return desc.replace("Lnet/minecraft/src/", "L").replace("Lnet/minecraft/client/", "L")
                .replace("Lnet/minecraft/server/", "L");
    }

    static Map<String, Row> read(Path file, Game game) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        Map<String, Row> rows = new LinkedHashMap<>();
        boolean header = false;
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            if (line.isBlank() || line.startsWith("#")) continue;
            if (!header) {
                if (!line.equals(game.header()))
                    throw new IllegalStateException(game.census + " header must be: " + game.header());
                header = true;
                continue;
            }
            String[] cells = line.split("\t", -1);
            int width = 3 + game.columns.size();
            if (cells.length != width)
                throw new IllegalStateException(game.census + ":" + (index + 1) + " needs " + width
                        + " tab-separated cells");
            if (!game.methods.containsKey(cells[0]) && !cells[0].equals(BOUNDARY))
                throw new IllegalStateException(game.census + ":" + (index + 1) + " unknown loop " + cells[0]);
            Map<String, String> statuses = new LinkedHashMap<>();
            for (int column = 0; column < game.columns.size(); column++)
                statuses.put(game.columns.get(column), cells[3 + column]);
            Row row = new Row(cells[0], cells[1], Integer.parseInt(cells[2]), statuses);
            if (rows.put(row.key(), row) != null)
                throw new IllegalStateException(game.census + ":" + (index + 1) + " duplicates " + row.key());
        }
        if (rows.isEmpty()) throw new IllegalStateException(game.census + " has no rows");
        return rows;
    }

    record Row(String loop, String call, int count, Map<String, String> statuses) {
        String key() { return loop + "\t" + call; }
        String status(String column) { return statuses.get(column); }
    }
}
