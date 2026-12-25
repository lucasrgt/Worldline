package worldline.testkit;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs compiled Java specs inside the official b1.7.3 client, with the loader and the mods of a player. The
 * test runner itself runs in the game process, so a spec reads and plays the real client with no copy of it.
 */
public final class OfficialClientSpecs {
    /** The runtime that gives the client of its own process to a test. */
    public static final String PROVIDER = "worldline.b173.B173HostedRuntimeProvider";
    private static final String DRIVER = "SpecClientRun";
    private static final String VANILLA = "vanilla";
    private static final int COMPILE_SECONDS = 900;
    private final Path root;
    private final InstalledMods mods;

    private OfficialClientSpecs(Path root, InstalledMods mods) {
        this.root = root;
        this.mods = mods;
    }

    /**
     * Specs for the checkout {@code root}. The loader is that of the archives when {@code loader} is null or
     * {@code auto}, and none when there is no archive either.
     */
    public static OfficialClientSpecs of(Path root, List<Path> archives, Path config, String loader)
            throws IOException {
        Path checkout = root.toAbsolutePath().normalize();
        if (!Files.isRegularFile(checkout.resolve("playtest/official-client/runner/" + DRIVER + ".java"))) {
            throw new IllegalArgumentException("specs in the official client need a Worldline checkout; name it with"
                    + " --root");
        }
        String name = loader == null || loader.equals("auto") ? null
                : loader.equals("modloader") ? "modloadermp" : loader;
        InstalledMods mods = InstalledMods.of(archives, config, name == null && archives.isEmpty() ? VANILLA : name);
        if (!mods.loader().equals(VANILLA)) {
            mods.pin(checkout, ModTrialSide.CLIENT);
        } else if (!archives.isEmpty()) {
            throw new IllegalArgumentException("mods need a loader: modloadermp, ornithe or stationapi");
        }
        return new OfficialClientSpecs(checkout, mods);
    }

    /** The loader the client runs with, or {@code vanilla}. */
    public String loader() {
        return mods.loader();
    }

    /**
     * Runs the test runner in the client with these command-line {@code arguments} and prints what it says.
     * {@code specs} are the folders and archives it loads classes from; {@code logs} receives what the game and
     * the loader print. Returns the exit code of the test runner.
     */
    public int run(List<String> arguments, List<Path> specs, Path logs, PrintStream output) throws Exception {
        Path home = Files.createDirectories(root.resolve("local/pack-doctor"));
        Path directory = Files.createTempDirectory(home.toRealPath(), "playtest-specs-");
        try {
            boolean modded = !mods.loader().equals(VANILLA);
            ModTrial trial = new ModTrial(root, ModTrialSide.CLIENT, modded ? mods.pin(root, ModTrialSide.CLIENT)
                    : null, mods, COMPILE_SECONDS);
            if (modded) {
                ModTrialFiles.write(root, ModTrialSide.CLIENT, trial.pin(), mods, directory, mods.files());
            }
            Path classes = directory.resolve("classes.log");
            write(directory, "jvm.options", List.of("-Xlog:class+load=info:file=" + classes + ":uptime,level,tags"));
            write(directory, "playtest.arguments", arguments);
            write(directory, "playtest.classpath", runner());
            write(directory, "playtest.specs", specs.stream().map(Path::toString).toList());
            int status = launch(trial, directory, output);
            Files.createDirectories(logs);
            for (String log : List.of("game.log", "loader.log")) {
                if (Files.isRegularFile(directory.resolve(log))) {
                    Files.copy(directory.resolve(log), logs.resolve(log), StandardCopyOption.REPLACE_EXISTING);
                }
            }
            if (Files.isRegularFile(directory.resolve("game.log"))) {
                ModLoadProof.require(classes, mods.files(), root.resolve(ModTrialSide.CLIENT.jar()), mods.loader());
            }
            return status;
        } finally {
            DomainScenarioRunner.cleanDirectory(directory);
        }
    }

    private int launch(ModTrial trial, Path directory, PrintStream output) throws Exception {
        Path driver = trial.driver(DRIVER, "playtest/official-client/runner/" + DRIVER + ".java");
        ProcessBuilder builder = new ProcessBuilder(Path.of(System.getProperty("java.home"), "bin/java").toString(),
                "-Xmx512m", "-cp", driver + File.pathSeparator + root.resolve(ModTrialSide.CLIENT.classes), DRIVER,
                mods.loader(), directory.toString()).directory(root.toFile()).redirectErrorStream(true);
        builder.environment().putAll(ModTrialSide.CLIENT.environment(directory.resolve("variants").toString()));
        builder.environment().keySet().removeAll(GameJava.VARIABLES);
        Process process = builder.start();
        Thread stop = new Thread(() -> ExternalCandidateExecutor.destroyTree(process));
        Runtime.getRuntime().addShutdownHook(stop);
        process.getOutputStream().close();
        try (BufferedReader reader = process.inputReader(StandardCharsets.UTF_8)) {
            for (String line = reader.readLine(); line != null; line = reader.readLine()) {
                output.println(line);
            }
        }
        int status = process.waitFor();
        Runtime.getRuntime().removeShutdownHook(stop);
        return status;
    }

    /** This test runner's own classes; those of the game and its adapter that come first are the client's. */
    private static List<String> runner() throws IOException {
        List<String> entries = new ArrayList<String>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            Path path = Path.of(entry).toAbsolutePath().normalize();
            if (holds(path, "worldline", "org/lazuria") && !holds(path, "net/minecraft")) {
                entries.add(path.toRealPath().toString());
            }
        }
        return entries;
    }

    private static boolean holds(Path entry, String... folders) throws IOException {
        for (String folder : folders) {
            if (Files.isDirectory(entry) && Files.isDirectory(entry.resolve(folder))) {
                return true;
            }
            if (Files.isRegularFile(entry)) {
                try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(entry.toFile())) {
                    if (zip.stream().anyMatch(item -> item.getName().startsWith(folder + "/"))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void write(Path directory, String name, List<String> lines) throws IOException {
        Files.write(directory.resolve(name), lines, StandardCharsets.UTF_8);
    }
}
