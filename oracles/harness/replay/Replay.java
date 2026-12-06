import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Repository launcher for the stable Worldline replay, trace, and mod CLI. */
public final class Replay {
    private final Path root = Paths.get("").toAbsolutePath().normalize();

    public static void main(String[] arguments) {
        try { System.exit(new Replay().execute(arguments)); }
        catch (Exception error) { System.err.println("worldline launcher failed: " + error.getMessage());
            System.exit(1); }
    }

    private int execute(String[] arguments) throws Exception {
        boolean replay = arguments.length == 2 && arguments[0].equals("replay");
        boolean trace = (arguments.length == 3 && arguments[0].equals("trace")
                && arguments[1].equals("show")) || (arguments.length == 4
                && arguments[0].equals("trace") && arguments[1].equals("diff"))
                || (arguments.length >= 4 && arguments.length <= 5
                && arguments[0].equals("trace") && arguments[1].equals("html"));
        boolean mod = (arguments.length == 3 && arguments[0].equals("mod")
                && arguments[1].equals("inspect")) || (arguments.length == 6
                && arguments[0].equals("mod") && arguments[1].equals("test")
                && arguments[2].equals("record")) || (arguments.length == 5
                && arguments[0].equals("mod") && arguments[1].equals("test")
                && arguments[2].equals("diff")) || (arguments.length == 7
                && arguments[0].equals("mod") && arguments[1].equals("test")
                && arguments[2].equals("run"));
        boolean scenario = (arguments.length >= 3 && arguments[0].equals("scenario")
                && arguments[1].equals("create")) || (arguments.length == 3
                && arguments[0].equals("scenario") && arguments[1].equals("inspect"))
                || (arguments.length == 3 && arguments[0].equals("scenario")
                && arguments[1].equals("validate"));
        boolean scenarioRun = arguments.length == 5 && arguments[0].equals("scenario")
                && arguments[1].equals("run");
        boolean modRun = arguments.length == 7 && arguments[0].equals("mod")
                && arguments[1].equals("test") && arguments[2].equals("run");
        boolean fuzz = arguments.length >= 5 && arguments.length <= 7
                && arguments[0].equals("fuzz");
        boolean debug = arguments.length == 3 && arguments[0].equals("debug");
        boolean profile = (arguments.length == 3 || arguments.length == 4)
                && arguments[0].equals("profile");
        boolean profiler = arguments.length >= 2 && arguments[0].equals("profiler");
        boolean coverage = (arguments.length == 2 || arguments.length == 3
                || arguments.length == 4) && arguments[0].equals("coverage");
        boolean census = arguments.length == 2 && arguments[0].equals("census");
        boolean atlas = arguments.length >= 2 && arguments[0].equals("atlas");
        boolean atlasRender = arguments.length == 4 && arguments[1].matches("-?[0-9]+");
        boolean ui = arguments.length == 2 && arguments[0].equals("ui");
        boolean test = arguments.length >= 1 && arguments[0].equals("test");
        boolean testRuntime = test && !Arrays.asList(arguments).contains("--no-runtime")
                && !Arrays.asList(arguments).contains("list")
                && !Arrays.asList(arguments).contains("inspect")
                && !Arrays.asList(arguments).contains("--help");
        boolean game = replay || modRun || scenarioRun || fuzz || debug || profile
                || census || atlasRender || ui || testRuntime;
        if (!replay && !trace && !mod && !scenario && !modRun && !scenarioRun && !fuzz
                && !debug && !profile && !profiler && !coverage && !census && !atlas && !ui && !test) {
            System.err.println("usage: java oracles/harness/replay/Replay.java replay <bundle.wlrb>");
            System.err.println("   or: java oracles/harness/replay/Replay.java trace show <trace.wltrace>");
            System.err.println("   or: java oracles/harness/replay/Replay.java trace diff <left.wltrace> <right.wltrace>");
            System.err.println("   or: java oracles/harness/replay/Replay.java trace html <left> [right] <output.html>");
            System.err.println("   or: java oracles/harness/replay/Replay.java mod inspect <mod.jar>");
            System.err.println("   or: java oracles/harness/replay/Replay.java mod test record <mod.jar> <trace> <result>");
            System.err.println("   or: java oracles/harness/replay/Replay.java mod test diff <left> <right>");
            System.err.println("   or: java oracles/harness/replay/Replay.java mod test run <mod.jar> <seed> <ticks> <result>");
            System.err.println("   or: java oracles/harness/replay/Replay.java scenario create <output> [step ...]");
            System.err.println("   or: java oracles/harness/replay/Replay.java scenario inspect <scenario>");
            System.err.println("   or: java oracles/harness/replay/Replay.java scenario validate <scenario>");
            System.err.println("   or: java oracles/harness/replay/Replay.java scenario run <scenario> <seed> <trace>");
            System.err.println("   or: java oracles/harness/replay/Replay.java fuzz <out-dir> <seed> <cases> <steps> [left.jar] [right.jar]");
            System.err.println("   or: java oracles/harness/replay/Replay.java debug <scenario> <seed>");
            System.err.println("   or: java oracles/harness/replay/Replay.java profile <scenario> <seed> [budget.properties]");
            System.err.println("   or: java oracles/harness/replay/Replay.java profiler <self-check|inspect|export|compare> ...");
            System.err.println("   or: java oracles/harness/replay/Replay.java coverage <scenario> [trace] [min-percent]");
            System.err.println("   or: java oracles/harness/replay/Replay.java census <out-dir>");
            System.err.println("   or: java oracles/harness/replay/Replay.java atlas <seed> <radius-1..4> <output.html>");
            System.err.println("   or: java oracles/harness/replay/Replay.java atlas index <query>");
            System.err.println("   or: java oracles/harness/replay/Replay.java atlas context <query> [options]");
            System.err.println("   or: java oracles/harness/replay/Replay.java atlas taxonomy|tags|status|gaps|coverage");
            System.err.println("   or: java oracles/harness/replay/Replay.java ui <output.html>");
            System.err.println("   or: java oracles/harness/replay/Replay.java test [SpecClass]");
            System.err.println("   or: java oracles/harness/replay/Replay.java test run <spec.jar|classes> [SpecClass] [options]"); return 2; }
        if (game) { int inputs = new ProcessBuilder("java", "oracles/harness/RuntimeCheck.java", "--required")
                .directory(root.toFile()).inheritIO().start().waitFor(); if (inputs != 0) return inputs; }
        Path classes = productRoot();
        Path client = root.resolve(".worldline/smokes/controlled-client-tick");
        Path workspace = root.resolve("local/workspaces/b1.7.3");
        List<Path> paths = productPaths(classes);
        if (atlasRender) paths.add(root.resolve(".worldline/build/server-adapter"));
        if (test) paths.addAll(Arrays.asList(
                root.resolve(".worldline/build/adapter-classes/b173-server"),
                root.resolve(".worldline/build/adapter-classes/b173-server-testkit")));
        if (game) paths.addAll(Arrays.asList(classes.resolve("kernel"), client.resolve("adapter-classes"),
                client.resolve("instrumented-client"), client.resolve("headless-classes"),
                workspace.resolve("minecraft/bin"), workspace.resolve("jars/minecraft.jar")));
        for (Path path : paths) if (!Files.exists(path)) throw new IllegalStateException(
                "prepared runtime is missing " + root.relativize(path)
                        + "; run java tools/harness/Gate.java" + (game ? " --smoke" : ""));
        if (game) try (Stream<Path> libraries = Files.walk(workspace.resolve("libraries"))) {
            paths.addAll(libraries.filter(path -> path.toString().endsWith(".jar"))
                    .sorted().collect(Collectors.toList()));
        }
        List<String> command = new ArrayList<>(Arrays.asList("java", "-Djava.awt.headless=true",
                "-classpath", paths.stream().map(Path::toString).collect(Collectors.joining(
                        System.getProperty("path.separator"))), "worldline.cli.WorldlineCli"));
        command.addAll(Arrays.asList(arguments));
        return new ProcessBuilder(command).directory(root.toFile()).inheritIO().start().waitFor();
    }

    private List<Path> productPaths(Path classes) throws Exception {
        Properties config = new Properties();
        try (java.io.Reader reader = Files.newBufferedReader(root.resolve("docs/architecture/layers.properties"))) {
            config.load(reader);
        }
        Set<String> modules = new LinkedHashSet<>();
        addModule(config, "cli", modules, new LinkedHashSet<>());
        return modules.stream().map(classes::resolve)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private static void addModule(Properties config, String module, Set<String> modules,
            Set<String> visiting) {
        if (!module.matches("[a-z0-9]+(?:-[a-z0-9]+)*"))
            throw new IllegalArgumentException("invalid module " + module);
        if (modules.contains(module)) return;
        if (!visiting.add(module)) throw new IllegalStateException("cyclic module " + module);
        String dependencies = config.getProperty("module." + module + ".dependencies");
        if (dependencies == null) throw new IllegalStateException("undeclared module " + module);
        for (String dependency : dependencies.split(",", -1)) {
            if (!dependency.isBlank()) addModule(config, dependency.trim(), modules, visiting);
        }
        visiting.remove(module);
        modules.add(module);
    }

    private Path productRoot() {
        String override = System.getenv("WORLDLINE_PRODUCT_ROOT");
        Path products = override == null || override.isBlank()
                ? root.resolve(".worldline/build/classes")
                : Paths.get(override).toAbsolutePath().normalize();
        if (!products.startsWith(root.resolve(".worldline").normalize())) {
            throw new IllegalStateException("launcher product root escapes .worldline");
        }
        return products;
    }
}
