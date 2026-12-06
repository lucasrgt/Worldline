package dev.worldline.gradle;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.tasks.TaskAction;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ConfigMigration;
import worldline.projectconfig.TomlDocument;

/**
 * Writes {@code game_files} to the user config from {@code -PplaytestGameFiles}; never guesses paths.
 * The pre-2.0 {@code -PworldlineGameFiles} works for one more release and warns.
 */
public abstract class WorldlineConfigureTask extends DefaultTask {
    @TaskAction public void configureProfile() {
        Object folder = getProject().findProperty("playtestGameFiles");
        if (folder == null && getProject().findProperty("worldlineGameFiles") != null) {
            folder = getProject().findProperty("worldlineGameFiles");
            getLogger().warn("-PworldlineGameFiles is now -PplaytestGameFiles; the old name goes away"
                    + " in the next release");
        }
        if (folder == null) throw new GradleException("use -PplaytestGameFiles=DIR, the folder that holds "
                + "minecraft.jar and minecraft_server.jar"
                + (getProject().findProperty("worldlineClientJar") == null ? ""
                : "; -PworldlineClientJar was replaced by -PplaytestGameFiles"));
        Path target = ConfigLocations.current().userConfig();
        String line = "game_files = " + ConfigMigration.format(
                Paths.get(folder.toString()).toAbsolutePath().normalize().toString()) + "\n";
        try {
            String existing = Files.isRegularFile(target) ? new String(Files.readAllBytes(target),
                    StandardCharsets.UTF_8) : "";
            if (TomlDocument.parse(target.toString(), existing).values().containsKey("game_files"))
                throw new GradleException("refusing to overwrite game_files in " + target);
            if (!existing.isEmpty() && !existing.endsWith("\n")) existing += "\n";
            Files.createDirectories(target.getParent());
            Files.write(target, (existing + line).getBytes(StandardCharsets.UTF_8));
        } catch (java.io.IOException error) { throw new GradleException("cannot write " + target, error); }
        getLogger().lifecycle("Playtest user config written: {}", target);
    }
}
