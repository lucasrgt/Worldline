package dev.worldline.gradle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.tasks.TaskAction;
import worldline.projectconfig.ConfigMigration;

/** Writes playtest.toml at the project root and creates {@code src/playtest/java}; never overwrites. */
public abstract class PlaytestInitTask extends DefaultTask {
    @TaskAction public void write() {
        try {
            Path root = getProject().getProjectDir().toPath();
            Path written = ConfigMigration.init(root, "auto", false);
            Files.createDirectories(root.resolve("src/playtest/java"));
            getLogger().lifecycle("Playtest config written: {}", written);
        } catch (IOException | RuntimeException error) {
            throw new GradleException("Playtest: " + error.getMessage(), error);
        }
    }
}
