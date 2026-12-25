package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Properties;
import java.util.function.Function;
import worldline.analysis.AtlasRequest;
import worldline.analysis.AtlasRunner;
import worldline.atlas.AtlasDelta;
import worldline.atlas.AtlasGaps;
import worldline.atlas.AtlasGraph;
import worldline.atlas.AtlasContext;
import worldline.atlas.AtlasContextQuery;
import worldline.atlas.AtlasHit;
import worldline.atlas.AtlasIndex;
import worldline.atlas.AtlasProofs;
import worldline.atlas.AtlasQuery;
import worldline.atlas.AtlasStore;

/** Generated Atlas inspection. Validation does not launch Minecraft. */
final class AtlasCommand {
    private AtlasCommand() {}

    static int run(String[] arguments, PrintStream output, PrintStream error) throws IOException {
        if (arguments.length == 4 && arguments[1].matches("-?[0-9]+"))
            return renderSeed(arguments, output);
        if (arguments.length == 2 && "status".equals(arguments[1]))
            return print("", output, error, AtlasQuery::status);
        if (arguments.length == 3 && "extensions".equals(arguments[1]))
            return AtlasExtensionCommand.run(arguments[2], output, error);
        if (arguments.length == 3 && "show".equals(arguments[1]))
            return print("_SHOW", output, error, store -> store.get(arguments[2]).canonical());
        if (arguments.length == 3 && "search".equals(arguments[1]))
            return print("_SEARCH", output, error,
                    store -> AtlasQuery.search(store.search(arguments[2])));
        if (arguments.length == 3 && "index".equals(arguments[1]))
            return print("_INDEX", output, error, store -> AtlasContextQuery.index(store,
                    AtlasIndex.search(store, arguments[2], 50)));
        if (arguments.length >= 3 && "context".equals(arguments[1]))
            return context(arguments, output, error);
        if (arguments.length == 2 && "taxonomy".equals(arguments[1]))
            return print("_TAXONOMY", output, error, AtlasQuery::taxonomy);
        if (arguments.length == 2 && "tags".equals(arguments[1]))
            return print("_TAGS", output, error, AtlasQuery::tags);
        if (arguments.length == 2 && "gaps".equals(arguments[1]))
            return print("_GAPS", output, error, store -> AtlasQuery.gaps(AtlasGaps.list(store)));
        if (arguments.length == 4 && "sensitivity".equals(arguments[1]) && "--gaps".equals(arguments[3]))
            return AtlasSensitivityCommand.gaps(Paths.get(arguments[2]), output);
        if (arguments.length == 3 && "sensitivity".equals(arguments[1]))
            return AtlasSensitivityCommand.show(Paths.get(arguments[2]), output);
        if (arguments.length == 2 && "coverage".equals(arguments[1]))
            return print("_COVERAGE", output, error, AtlasQuery::coverage);
        if (arguments.length == 2 && "proofs".equals(arguments[1]))
            return print("_PROOFS", output, error, AtlasProofs::render);
        if (arguments.length == 3 && "evidence".equals(arguments[1]))
            return print("_EVIDENCE", output, error, store -> AtlasQuery.evidence(store.get(arguments[2])));
        if (arguments.length == 3 && "graph".equals(arguments[1]))
            return print("_GRAPH", output, error, store -> AtlasGraph.render(store, arguments[2]));
        if (arguments.length == 2 && "export".equals(arguments[1]))
            return print("_EXPORT", output, error,
                    store -> "sha256=" + store.sha256() + "\n" + store.canonical());
        if (arguments.length == 4 && "changed".equals(arguments[1]) && "--since".equals(arguments[2]))
            return print("_CHANGED", output, error, store -> AtlasDelta.since(store, arguments[3]));
        error.println("usage: worldline atlas status");
        error.println("   or: worldline atlas extensions <project-root>");
        error.println("   or: worldline atlas show <id>");
        error.println("   or: worldline atlas search <term>");
        error.println("   or: worldline atlas index <query>");
        error.println("   or: worldline atlas context <query> [--format=json] [--budget=N] [--depth=N]");
        error.println("   or: worldline atlas taxonomy");
        error.println("   or: worldline atlas tags");
        error.println("   or: worldline atlas gaps");
        error.println("   or: worldline atlas coverage");
        error.println("   or: worldline atlas proofs");
        error.println("   or: worldline atlas sensitivity <run-directory> [--gaps]");
        error.println("   or: worldline atlas evidence <id>");
        error.println("   or: worldline atlas graph <id>");
        error.println("   or: worldline atlas export");
        error.println("   or: worldline atlas changed --since <Mn>");
        error.println("   or: worldline atlas <seed> <radius-1..4> <output.html>");
        return 2;
    }

    private static int renderSeed(String[] arguments, PrintStream output) throws IOException {
        long seed = Checks.seed(arguments[1]);
        Checks.require(arguments[2].matches("[1-4]"), "radius must be 1..4");
        int radius = Integer.parseInt(arguments[2]);
        Path workspace = Files.createTempDirectory("worldline-seed-atlas-");
        AtlasRunner runner = Checks.provider("worldline.atlas.provider",
                "worldline.b173server.B173AtlasRunner", AtlasRunner.class);
        String html = runner.render(new AtlasRequest(seed, radius, serverJar(), workspace));
        Files.write(Paths.get(arguments[3]), html.getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        output.println("WORLDLINE_SEED_ATLAS=PASS");
        output.println("seed=" + seed);
        output.println("radius=" + radius);
        output.println("page.sha256=" + Checks.sha256(html.getBytes(StandardCharsets.UTF_8)));
        return 0;
    }

    private static Path serverJar() throws IOException {
        Properties artifact = new Properties();
        Path properties = Paths.get("games", "b1.7.3", "artifacts", "minecraft-b1.7.3-server.properties");
        try (java.io.Reader reader = Files.newBufferedReader(properties)) {
            artifact.load(reader);
        }
        String relative = artifact.getProperty("local.path");
        Checks.require(relative != null && !relative.trim().isEmpty(),
                "server artifact local.path missing");
        return Paths.get(relative.trim());
    }

    /** Prints {@code NAME=PASS} and the text built from the loaded Atlas, or the reason it failed. */
    private static int print(String name, PrintStream output, PrintStream error,
            Function<AtlasStore, String> body) {
        try {
            String text = body.apply(load());
            output.print(String.format("WORLDLINE_ATLAS%s=PASS\n", name));
            output.print(text);
            return 0;
        } catch (RuntimeException failure) {
            return fail(error, failure);
        }
    }

    private static int context(String[] arguments, PrintStream output, PrintStream error) {
        try {
            int budget = 64, depth = 1; boolean json = false;
            for (int index = 3; index < arguments.length; index++) {
                String option = arguments[index];
                if ("--json".equals(option) || "--format=json".equals(option)) json = true;
                else if (option.startsWith("--budget=")) budget = number(option, "--budget=");
                else if (option.startsWith("--depth=")) depth = number(option, "--depth=");
                else throw new IllegalArgumentException("unknown atlas context option " + option);
            }
            AtlasStore store = load();
            List<AtlasHit> hits = AtlasContext.build(store, arguments[2], budget, depth);
            output.print("WORLDLINE_ATLAS_CONTEXT=PASS\n");
            output.print(json ? AtlasContextQuery.json(store, arguments[2], hits)
                    : AtlasContextQuery.text(store, arguments[2], hits));
            return 0;
        } catch (RuntimeException failure) {
            return fail(error, failure);
        }
    }

    private static int number(String option, String prefix) {
        try { return Integer.parseInt(option.substring(prefix.length())); }
        catch (NumberFormatException failure) {
            throw new IllegalArgumentException("invalid " + prefix.substring(2, prefix.length() - 1));
        }
    }

    private static AtlasStore load() {
        return AtlasStore.standard(Paths.get("."));
    }

    private static int fail(PrintStream error, RuntimeException failure) {
        error.println("worldline command failed: " + failure.getMessage());
        return 1;
    }
}
