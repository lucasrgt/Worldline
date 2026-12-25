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
        } finally {
            DomainScenarioRunner.cleanDirectory(folder);
        }
        require(ModTrialSide.skipped(frozen("client-simulation", "client-simulation/beds.sha256")) == null
                && ModTrialSide.skipped(frozen("client-simulation", "client-simulation/connect/mp-bed.sha256")) != null
                && ModTrialSide.skipped(frozen("saves", "saves/index.txt")) != null, "the cases that take mods");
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
