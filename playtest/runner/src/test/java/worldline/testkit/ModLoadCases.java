package worldline.testkit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The part of {@link PlaytestRunnerTest} for the proof that the game loaded a mod. */
final class ModLoadCases {
    private ModLoadCases() {
    }

    static void run() throws IOException {
        Path folder = Files.createTempDirectory("mod-load-");
        try {
            Path game = archive(folder.resolve("game.jar"), "World.class");
            Path mod = archive(folder.resolve("My Mod.jar"), "mod_Mine.class");
            Path patch = archive(folder.resolve("patch.jar"), "World.class");
            Path textures = archive(folder.resolve("textures.jar"), "terrain.png");
            Path log = folder.resolve("game.log");
            String vanilla = "[Loaded World from file:/run/game.jar]\n[0.2s][info][class,load] World source: "
                    + "file:/run/game.jar\nMod Loaded: mod_Mine\n";
            Files.writeString(log, vanilla);
            require(!accepted(log, mod, game), "a mod that gave no class");
            require(!accepted(log, patch, game), "a patch the game did not use");
            require(accepted(log, textures, game), "a mod without classes");
            Files.writeString(log, vanilla + "[Loaded mod_Mine from file:/run/other.jar]\n");
            require(accepted(log, mod, game), "a class of Java 8, translated into another archive");
            Files.writeString(log, vanilla + "[1.25s][info][class,load] World source: file:/run/patch.jar\n");
            require(accepted(log, patch, game), "a replaced class");
            Files.writeString(log, vanilla + "[1.25s][info][class,load] Other source: file:/run/mods/My_Mod.jar\n");
            require(accepted(log, mod, game), "a class from the archive of the run");
            server(folder, mod, patch);
        } finally {
            DomainScenarioRunner.cleanDirectory(folder);
        }
        require(ModTrialSide.skipped(frozen("client-simulation", "client-simulation/beds.sha256")) == null
                && ModTrialSide.skipped(frozen("client-simulation", "client-simulation/connect/mp-bed.sha256")) != null
                && ModTrialSide.skipped(frozen("protocol", "protocol/suite.tsv")) == null
                && ModTrialSide.skipped(frozen("saves", "saves/index.txt")) != null, "the cases that take mods");
    }

    /** The program of a server: the pinned loader and not the notes beside it, and where each mod goes. */
    private static void server(Path folder, Path mod, Path patch) throws IOException {
        Path root = folder.resolve("root"), jar = root.resolve(ModTrialSide.SERVER.jar());
        Files.createDirectories(jar.getParent());
        archive(jar, "World.class");
        Path loader = archive(folder.resolve("loader.jar"), "Loader.class");
        String sha256 = ModTrialFiles.sha256(loader);
        Path pinned = Files.createDirectories(root.resolve("local/mods/" + sha256));
        Files.writeString(pinned.resolve("LICENSE.txt"), "notes");
        Files.copy(loader, pinned.resolve("loader.jar"));
        Path pin = folder.resolve("PIN");
        Files.writeString(pin, "loader.1=loader@" + sha256 + "\nloader.jvm.1=-Dloader=yes\nmod.config.dir=-\n");
        InstalledMods mods = new InstalledMods(List.of(mod, patch), null, "lazuli-loader");
        ModServer server = ModServer.write(root, new ModTrial(root, ModTrialSide.SERVER, pin, mods, 1), mods.files(),
                Files.createDirectories(folder.resolve("it's")));
        String script = Files.readString(server.script());
        require(script.contains("/loader.jar'") && !script.contains("LICENSE") && script.contains("'-Dloader=yes'")
                && script.contains("it'\\''s/setup/."), "the program: " + script);
        require(Files.isRegularFile(server.folder().resolve("setup/mods/My_Mod.jar"))
                && Files.readString(server.folder().resolve("setup/jarmods.list")).equals("jarmods/patch.jar\n"),
                "the mods of the server");
        require(ModServer.skipped("ornithe") == null && ModServer.skipped("lazuli-loader") == null
                && ModServer.skipped("modloadermp") != null && ModServer.skipped("lazuli-loader+stationapi") != null,
                "the loaders a client without one can join");
    }

    private static boolean accepted(Path log, Path archive, Path game) throws IOException {
        try {
            ModLoadProof.require(log, List.of(archive), game, "modloadermp");
            return true;
        } catch (IllegalStateException refused) {
            require(refused.getMessage().contains("loaded no class of " + archive.getFileName()), "the reason");
            return false;
        }
    }

    private static FrozenCase frozen(String domain, String source) {
        return new FrozenCase(domain, "case", "0".repeat(64), source, "a case");
    }

    private static Path archive(Path file, String entry) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry(entry));
            zip.write(new byte[] {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE, 0, 0, 0, 52}); // Java 8
            zip.closeEntry();
        }
        return file;
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
