package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ProjectConfig;

/** playtest.toml through the CLI: shorthand expansion, old-file equivalence, init, migrate and Doctor defaults. */
public final class TestProjectConfigTest {
    private static final ConfigLocations NO_USER = new ConfigLocations(Map.of(), "Linux", Path.of("/nonexistent"));
    private TestProjectConfigTest() {}

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("worldline-playtest-toml-");
        try {
            runsOnDefaultsWithoutAFile(root); expandsTheProjectFile(root); flagsReplaceFileOptions(root); oldFilesRunTheSameAfterMigrate(root);
            initWritesTheProjectFile(root); migrateCommandWritesTheProjectFile(root); doctorReadsItsTable(root);
            ModpackCliTest.runAll();
            CliDocPasteTest.runAll();
        } finally { delete(root); }
        System.out.println("TestProjectConfigTest passed");
    }

    private static void runsOnDefaultsWithoutAFile(Path root) throws Exception {
        Path project = Files.createDirectories(root.resolve("zero"));
        List<String> args = expand(project, "*", List.of());
        require(args.subList(0, 4).equals(List.of("test", "run", "src/playtest/java", "*"))
                && args.contains("--seed=173") && args.contains("--reporter=default,agent,junit"), "defaults: " + args);
        require(ConfigLoader.load(project, NO_USER).warnings().isEmpty(), "no file, no warning");
    }

    private static void expandsTheProjectFile(Path root) throws Exception {
        Path project = write(root.resolve("plain"), "playtest.toml", "mods = [\"libs/mod.jar\"]\n"
                + "classpath = [\"a.jar\", \"b.jar\"]\n[runtime]\nseed = 42\noverlay = true\n"
                + "[report]\nreporters = [\"dot\"]\n");
        List<String> args = expand(project, "*", List.of());
        require(args.subList(0, 4).equals(List.of("test", "run", "src/playtest/java", "*")), "head");
        require(args.containsAll(List.of("--classpath=a.jar" + File.pathSeparator + "b.jar", "--mod=libs/mod.jar",
                "--seed=42", "--overlay", "--reporter=dot", "--provider=worldline.b173.B173TestRuntimeProvider",
                "--runtime-lock=.local/official-runtime.lock", "--snapshots=snapshots")), "options: " + args);
    }

    private static void flagsReplaceFileOptions(Path root) throws Exception {
        Path project = write(root.resolve("flags"), "playtest.toml", "[runtime]\nseed = 42\n");
        List<String> args = expand(project, "example.Spec", List.of("--seed=9", "--no-runtime", "--ci"));
        require(!args.contains("--seed=42") && args.contains("--seed=9"), "flag replaces the file seed");
        require(args.stream().noneMatch(item -> item.startsWith("--provider=")), "--no-runtime replaces provider");
        require(args.get(3).equals("example.Spec") && args.get(args.size() - 1).equals("--ci"), "spec and flags");
    }

    private static void oldFilesRunTheSameAfterMigrate(Path root) throws Exception {
        String classpath = "libs/a.jar" + File.pathSeparator + "libs/b.jar";
        Path project = write(root.resolve("old"), "worldline-test.properties", "format=1\nsource=build/spec-classes\n"
                + "classpath=" + classpath + "\nmod=libs/my-mod.jar\nprovider=stationapi-b1.7.3\n"
                + "reporter=default,junit\nartifacts=out\nruntime.lock=.local/run.lock\noverlay=true\n");
        List<String> before = expand(project, "*", List.of());
        List<String> oldExpansion = List.of("test", "run", "build/spec-classes", "*", "--classpath=" + classpath,
                "--mod=libs/my-mod.jar", "--provider=stationapi-b1.7.3", "--reporter=default,junit",
                "--artifacts=out", "--runtime-lock=.local/run.lock", "--overlay");
        List<String> added = new ArrayList<>(before); added.removeAll(oldExpansion);
        require(before.containsAll(oldExpansion), "old options kept: " + before);
        require(added.equals(List.of("--world=worldline-test-world", "--seed=173",
                "--json=.worldline/reports/worldline-test.json", "--junit=.worldline/reports/worldline-test.xml",
                "--snapshots=__snapshots__")), "only the old CLI defaults are spelled out: " + added);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        require(WorldlineCli.run(new String[] {"migrate", "--root=" + project}, new PrintStream(output), System.err)
                == 0 && output.toString(StandardCharsets.UTF_8).contains("WORLDLINE_MIGRATE=PASS"), "migrate");
        require(expand(project, "*", List.of()).equals(before), "migrated playtest.toml runs differently");
    }

    private static void initWritesTheProjectFile(Path root) throws Exception {
        Path target = root.resolve("mod/tests/worldline");
        require(WorldlineCli.run(new String[] {"init", "--target=" + target, "--host-only", "--loader=stationapi",
                "--no-wrapper"}, System.out, System.err) == 0, "init");
        require(!Files.exists(target.resolve("worldline.toml")), "init wrote the old file");
        String build = Files.readString(target.resolve("build.gradle.kts"));
        require(!build.contains("\nplaytest {"), "build file overrides playtest.toml: " + build);
        String text = Files.readString(target.resolve("playtest.toml"));
        require(text.startsWith("# Playtest settings") && text.contains("loader = \"stationapi\""), text);
        ProjectConfig config = ConfigLoader.load(target, NO_USER);
        require(!config.flag("runtime.enabled") && config.warnings().isEmpty(), "init file reads back");
    }

    private static void migrateCommandWritesTheProjectFile(Path root) throws Exception {
        Path project = write(root.resolve("toml-only"), "worldline.toml",
                "runtime = \"b1.7.3\"\nnoRuntime = \"true\"\n");
        require(WorldlineCli.run(new String[] {"migrate", "--root=" + project}, System.out, System.err) == 0,
                "migrate worldline.toml");
        require(Files.readString(project.resolve("playtest.toml")).contains("[runtime]\nenabled = false\n"),
                "noRuntime became runtime.enabled");
        require(Files.isRegularFile(project.resolve("worldline.toml")), "old file kept");
        ByteArrayOutputStream error = new ByteArrayOutputStream();
        require(WorldlineCli.run(new String[] {"migrate", "--root=" + project}, System.out, new PrintStream(error))
                == 1 && error.toString(StandardCharsets.UTF_8).contains("already exists"), "second migrate refused");
    }

    private static void doctorReadsItsTable(Path root) throws Exception {
        Path project = write(root.resolve("doctor"), "playtest.toml",
                "[doctor]\nbase = \"stationapi\"\nsuppressions = [\"known.json\"]\n");
        require(DoctorCommand.projectDefaults(project, new String[] {"doctor", "check", "pack"}).equals(List.of(
                "--base=stationapi", "--suppressions=" + project.resolve("known.json"))), "check gets both");
        require(DoctorCommand.projectDefaults(project, new String[] {"doctor", "check", "pack", "--base=forge"})
                .equals(List.of("--suppressions=" + project.resolve("known.json"))), "--base on the command wins");
        require(DoctorCommand.projectDefaults(project, new String[] {"doctor", "report", "r.json"}).isEmpty(),
                "report takes neither");
        require(DoctorCommand.projectDefaults(root, new String[] {"doctor", "check", "pack"}).isEmpty(),
                "no playtest.toml, no defaults");
    }

    private static List<String> expand(Path project, String spec, List<String> flags) throws Exception {
        return Arrays.asList(TestProjectConfig.arguments(ConfigLoader.load(project, NO_USER), spec, flags));
    }
    private static Path write(Path folder, String name, String text) throws Exception {
        Files.createDirectories(folder); Files.writeString(folder.resolve(name), text); return folder;
    }
    private static void delete(Path root) throws Exception {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList())) Files.delete(path);
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
