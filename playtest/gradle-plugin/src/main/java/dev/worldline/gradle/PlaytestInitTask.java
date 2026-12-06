package dev.worldline.gradle;

import java.io.IOException;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.tasks.TaskAction;
import worldline.projectconfig.ConfigMigration;

/** Writes the same short playtest.toml as {@code worldline init} at the project root; never overwrites. */
public abstract class PlaytestInitTask extends DefaultTask {
    @TaskAction public void write() {
        try {
            getLogger().lifecycle("Playtest config written: {}",
                    ConfigMigration.init(getProject().getProjectDir().toPath(), "auto", false));
        } catch (IOException | RuntimeException error) {
            throw new GradleException("Playtest: " + error.getMessage(), error);
        }
    }
}
