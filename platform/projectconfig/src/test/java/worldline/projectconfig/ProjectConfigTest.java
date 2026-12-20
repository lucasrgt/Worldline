package worldline.projectconfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Defaults, unknown keys, precedence, user-config paths, old files, migrate and init of playtest.toml. */
public final class ProjectConfigTest {
    private ProjectConfigTest() {}

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("projectconfig-");
        try {
            emptyFileTakesDefaults(root);
            unknownKeysNameTheNearestKey(root);
            layersApplyInOrder(root);
            userConfigFollowsThePlatform();
            readsOldFilesWithOneWarning(root);
            newFileWinsOverOldFiles(root);
            migrateRoundTripsEveryOldKey(root);
            migrateFailsClosed(root);
            initialFileReadsBack(root);
            gameFilesFollowPrecedence(root);
            seedAndModpackKeysParseAndValidate(root);
        } finally { delete(root); }
        System.out.println("ProjectConfigTest passed");
    }

    private static void emptyFileTakesDefaults(Path root) throws Exception {
        Path project = write(root.resolve("empty"), "playtest.toml", "");
        ProjectConfig config = ConfigLoader.load(project, locations(root, "linux"));
        for (ConfigSchema.Key key : ConfigSchema.KEYS)
            require(config.values().get(key.name).equals(key.fallback), "default of " + key.name);
        require(config.warnings().isEmpty(), "an empty file needs no warning");
        require(config.path("snapshots").equals(project.toAbsolutePath().resolve("snapshots")), "relative path");
    }

    private static void unknownKeysNameTheNearestKey(Path root) throws Exception {
        refuses(root, "mod = [\"a.jar\"]\n", "playtest.toml:1: unknown key mod; did you mean mods?");
        refuses(root, "[runtime]\nsed = 1\n", "playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?");
        refuses(root, "[reports]\n", "unknown table [reports]; did you mean [report]?");
        refuses(root, "[runtime]\nseed = true\n", "runtime.seed in");
        refuses(root, "[runtime]\nseed = \"  \"\n", "runtime.seed in");
        refuses(root, "loader = \"custom_unknown\"\n", "loader in");
        refuses(root, "[matrix]\nloader = [\"auto\"]\n", "unknown loader auto");
        refuses(root, "[report]\nreporters = [\"html\"]\n", "unknown reporter html");
        refuses(root, "specs = \"\"\n", "specs in");
        Path user = write(root.resolve("home-bad/.config/playtest"), "config.toml", "game = \"b1.7.3\"\n");
        failure(() -> ConfigLoader.load(write(root.resolve("p-bad"), "playtest.toml", ""),
                locationsAt(root.resolve("home-bad"), "linux")), "game belongs in playtest.toml");
        Files.write(user.resolve("config.toml"), "game_file = \"/x\"\n".getBytes(StandardCharsets.UTF_8));
        failure(() -> ConfigLoader.load(root.resolve("p-bad"), locationsAt(root.resolve("home-bad"), "linux")),
                "did you mean game_files?");
        Files.write(user.resolve("config.toml"), "cache = \"relative\"\n".getBytes(StandardCharsets.UTF_8));
        failure(() -> ConfigLoader.load(root.resolve("p-bad"), locationsAt(root.resolve("home-bad"), "linux")),
                "must be an absolute path");
    }

    private static void layersApplyInOrder(Path root) throws Exception {
        Path home = root.resolve("home-layers");
        String userJdk = root.resolve("jdk/user").toString().replace('\\', '/');
        Path projectJdk = root.resolve("jdk/project");
        write(home.resolve(".config/playtest"), "config.toml",
                "cache = \"~/cache\"\ngame_jdk = \"" + userJdk + "\"\n");
        Path project = write(root.resolve("layers"), "playtest.toml",
                "game_jdk = \"" + projectJdk.toString().replace('\\', '/') + "\"\n[runtime]\nseed = 42\n");
        ProjectConfig config = ConfigLoader.load(project, locationsAt(home, "linux"));
        require(config.string("cache").equals(home.resolve("cache").toString()), "user config over default");
        require(config.string("game_jdk").equals(projectJdk.toString()), "project over user");
        require(config.integer("runtime.seed") == 42, "project over default");
        Map<String, Object> flags = new HashMap<String, Object>();
        flags.put("runtime.seed", Long.valueOf(7));
        ProjectConfig flagged = config.with(flags, "--seed");
        require(flagged.integer("runtime.seed") == 7 && flagged.origin("runtime.seed").equals("--seed"),
                "front-end over project");
        require(flagged.origin("runtime.provider").equals("default"), "origin of a default");
    }

    private static void userConfigFollowsThePlatform() {
        Path home = Paths.get("/home/u");
        Map<String, String> env = new HashMap<String, String>();
        require(new ConfigLocations(env, "Linux", home).userConfig()
                .equals(Paths.get("/home/u/.config/playtest/config.toml")), "XDG default");
        Path xdg = home.toAbsolutePath().resolve("xdg");
        env.put("XDG_CONFIG_HOME", xdg.toString());
        require(new ConfigLocations(env, "Linux", home).userConfig()
                .equals(xdg.resolve("playtest/config.toml")), "XDG_CONFIG_HOME");
        env.put("XDG_CONFIG_HOME", "relative");
        require(new ConfigLocations(env, "Mac OS X", home).userConfig()
                .equals(Paths.get("/home/u/.config/playtest/config.toml")), "relative XDG is ignored");
        env.put("APPDATA", "/appdata");
        require(new ConfigLocations(env, "Windows 11", home).userConfig()
                .equals(Paths.get("/appdata/playtest/config.toml")), "APPDATA on Windows");
    }

    private static void readsOldFilesWithOneWarning(Path root) throws Exception {
        Path project = write(root.resolve("old"), "worldline-test.properties", "format=1\nsource=build/specs\n");
        write(project, "worldline.toml", "runtime = \"b1.7.3\"\nnoRuntime = \"true\"\nloader = \"stationapi\"\n");
        ProjectConfig config = ConfigLoader.load(project, locations(root, "linux"));
        require(config.string("specs").equals("build/specs") && !config.flag("runtime.enabled")
                && config.string("loader").equals("auto"), "old values are read; the old loader was descriptive");
        require(config.string("snapshots").equals("__snapshots__"), "old CLI default kept");
        require(config.warnings().size() == 1
                && config.warnings().get(0).contains("worldline playtest migrate --root="),
                "one warning pointing at migrate: " + config.warnings());
    }

    private static void newFileWinsOverOldFiles(Path root) throws Exception {
        Path project = write(root.resolve("both"), "worldline.toml", "noRuntime = \"true\"\n");
        write(project, "playtest.toml", "loader = \"stationapi\"\n");
        ProjectConfig config = ConfigLoader.load(project, locations(root, "linux"));
        require(config.flag("runtime.enabled"), "old file was applied next to playtest.toml");
        require(config.warnings().size() == 1 && config.warnings().get(0).startsWith("playtest.toml wins"),
                "both-files warning: " + config.warnings());
    }

    private static void migrateRoundTripsEveryOldKey(Path root) throws Exception {
        String separator = java.io.File.pathSeparator;
        Path project = write(root.resolve("migrate"), "worldline-test.properties",
                "format=1\nsource=build/spec-classes\nspec=example.ChestSpec\nclasspath=libs/a.jar" + separator
                + "libs/b \\\"x\\\".jar\nmod=libs/my-mod.jar\n"
                + "world=worlds/flat\nprovider=stationapi-b1.7.3\nreporter=default,junit\nartifacts=out/artifacts\n"
                + "snapshots=snaps\nruntime.lock=.local/run.lock\noverlay=true\n");
        write(project, "worldline.toml", "runtime = \"b1.7.3\"\nprofile = \"b173-local\"\nnoRuntime = \"true\"\n"
                + "loader = \"stationapi\"\n");
        Map<String, Object> before = ConfigLoader.load(project, locations(root, "linux")).values();
        Path written = ConfigMigration.migrate(project);
        ProjectConfig after = ConfigLoader.load(project, locations(root, "linux"));
        require(after.values().equals(before), "migrate changed a setting:\n" + before + "\n" + after.values());
        require(after.strings("classpath").equals(Arrays.asList("libs/a.jar", "libs/b \"x\".jar")), "classpath");
        require(Files.isRegularFile(project.resolve("worldline-test.properties"))
                && Files.isRegularFile(project.resolve("worldline.toml")), "old files are kept");
        String text = new String(Files.readAllBytes(written), StandardCharsets.UTF_8);
        require(text.contains("[runtime]\nenabled = false\n") && !text.contains("game ="), "only changed keys");
        failure(() -> ConfigMigration.migrate(project), "already exists");
    }

    private static void migrateFailsClosed(Path root) throws Exception {
        failure(() -> ConfigMigration.migrate(Files.createDirectories(root.resolve("nothing"))), "no worldline-test");
        Path profile = write(root.resolve("profile"), "worldline.toml", "profile = \"other\"\n");
        failure(() -> ConfigMigration.migrate(profile), "names profile other");
        require(!Files.exists(profile.resolve("playtest.toml")), "nothing written on failure");
    }

    private static void initialFileReadsBack(Path root) throws Exception {
        Path project = write(root.resolve("init"), "playtest.toml", ConfigMigration.initial("stationapi", true));
        ProjectConfig config = ConfigLoader.load(project, locations(root, "linux"));
        require(config.string("loader").equals("stationapi") && !config.flag("runtime.enabled"), "init file");
    }

    private static void gameFilesFollowPrecedence(Path root) throws Exception {
        Path home = root.resolve("home-game"), project = write(root.resolve("game"), "playtest.toml", "");
        Path old = root.resolve("old/client.jar"), games = root.resolve("games/b173");
        Path envJar = root.resolve("env/client.jar"), flagJar = root.resolve("flag/client.jar");
        write(home.resolve(".worldline"), "config.toml",
                "[profiles.b173-local]\nclientJar = \"" + old.toString().replace('\\', '/') + "\"\n");
        ProjectConfig config = ConfigLoader.load(project, locationsAt(home, "linux"));
        GameFiles files = GameFiles.resolve(config, locationsAt(home, "linux"), null, null, null);
        require(files.client.equals(old), "old profile when no user config");
        require(files.server.equals(project.toAbsolutePath().resolve(".local/oracles/b1.7.3/minecraft_server.jar")),
                "local fallback");
        require(config.warnings().size() == 1, "old user config warning: " + config.warnings());
        write(home.resolve(".config/playtest"), "config.toml",
                "game_files = \"" + games.toString().replace('\\', '/') + "\"\n");
        config = ConfigLoader.load(project, locationsAt(home, "linux"));
        files = GameFiles.resolve(config, locationsAt(home, "linux"), null, null, null);
        require(files.client.equals(games.resolve("minecraft.jar")), "user config game_files");
        Map<String, String> env = Collections.singletonMap("WORLDLINE_CLIENT_JAR", envJar.toString());
        ConfigLocations withEnv = new ConfigLocations(env, "linux", home);
        files = GameFiles.resolve(config, withEnv, null, null, null);
        require(files.client.equals(envJar), "environment over game_files");
        files = GameFiles.resolve(config, withEnv, flagJar.toString(), null, null);
        require(files.client.equals(flagJar), "explicit over environment");
    }

    private static void seedAndModpackKeysParseAndValidate(Path root) throws Exception {
        Path p1 = write(root.resolve("seed-num"), "playtest.toml", "[runtime]\nseed = \"42\"\n");
        Path p2 = write(root.resolve("seed-txt"), "playtest.toml", "[runtime]\nseed = \"skyblock\"\n");
        require(ConfigLoader.load(p1, locations(root, "linux")).integer("runtime.seed") == 42L, "numeric seed string");
        require(ConfigLoader.load(p2, locations(root, "linux")).integer("runtime.seed")
                == (long) "skyblock".hashCode(), "text seed hashes with String.hashCode");
        Path pack = write(root.resolve("pack"), "playtest.toml",
                "extensions = [\"org.example:ext:1.0\"]\n"
                + "[modpack]\nname = \"Sky\"\nloader = \"modloader\"\nmods = [\"pack/*.jar\"]\n"
                + "exclude = [\"pack/old-*.jar\"]\nworld = \"pack/world\"\n"
                + "[modpack.side]\n\"minimap\" = \"client\"\n"
                + "[modpack.order]\n\"better-arrows\" = { after = [\"arrow-fix\"] }\n"
                + "[modpack.config]\n\"ex.cfg\" = \"pack/ex.cfg\"\n"
                + "[modpack.download]\n\"better-arrows\" = \"https://example.com/a.jar\"\n"
                + "[doctor.allow]\n\"class-overlap:EntityArrow\" = \"intentional\"\n"
                + "[doctor.budget]\ntick = \"5ms\"\nmemory = \"150MB\"\n");
        ProjectConfig cfg = ConfigLoader.load(pack, locations(root, "linux"));
        require(cfg.strings("extensions").equals(Arrays.asList("org.example:ext:1.0")), "extensions");
        require(cfg.string("modpack.name").equals("Sky"), "modpack.name");
        require(cfg.stringMap("modpack.side").get("minimap").equals("client"), "modpack.side");
        require(cfg.orderMap("modpack.order").get("better-arrows").get("after")
                .equals(Arrays.asList("arrow-fix")), "modpack.order");
        require(cfg.stringMap("modpack.config").get("ex.cfg").equals("pack/ex.cfg"), "modpack.config");
        require(cfg.stringMap("doctor.allow").get("class-overlap:EntityArrow").equals("intentional"), "doctor.allow");
        require(cfg.string("doctor.budget.tick").equals("5ms"), "doctor.budget.tick");
        String rendered = ConfigMigration.render(cfg.values(), Collections.<Path>emptyList());
        ProjectConfig reread = ProjectConfig.defaults(pack).with(
                ConfigLoader.layer(TomlDocument.parse("r.toml", rendered), false, pack, locations(root, "linux")), "r");
        require(reread.values().equals(cfg.values()), "modpack render round-trips");
        refuses(root, "[modpack.side]\n\"x\" = \"both\"\n", "client");
        refuses(root, "[doctor.budget]\ntick = \"bad\"\n", "5ms");
    }

    private static ConfigLocations locations(Path root, String os) {
        return locationsAt(root.resolve("no-home"), os);
    }
    private static ConfigLocations locationsAt(Path home, String os) {
        return new ConfigLocations(Collections.<String, String>emptyMap(), os, home);
    }
    private static Path write(Path folder, String name, String text) throws Exception {
        Files.createDirectories(folder);
        Files.write(folder.resolve(name), text.getBytes(StandardCharsets.UTF_8));
        return folder;
    }
    private static void refuses(Path root, String text, String message) throws Exception {
        Path project = write(root.resolve("refuse"), "playtest.toml", text);
        failure(() -> ConfigLoader.load(project, locations(root, "linux")), message);
    }
    private interface Action { void run() throws Exception; }
    private static void failure(Action action, String message) throws Exception {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            require(expected.getMessage().contains(message), "expected '" + message + "' in: " + expected.getMessage());
            return;
        }
        throw new AssertionError("accepted, expected: " + message);
    }
    private static void delete(Path root) throws Exception {
        try (Stream<Path> paths = Files.walk(root)) {
            List<Path> all = paths.sorted(Comparator.reverseOrder()).collect(Collectors.toList());
            for (Path path : all) Files.delete(path);
        }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
