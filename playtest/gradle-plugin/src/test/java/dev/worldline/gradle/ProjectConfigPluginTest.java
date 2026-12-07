package dev.worldline.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.gradle.api.Project;
import org.gradle.testfixtures.ProjectBuilder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The plugin reads playtest.toml through the shared reader, and its extension only overrides. */
final class ProjectConfigPluginTest {
    @TempDir Path folder;

    @Test void playtestTomlSetsTheConventions() throws Exception {
        Files.writeString(folder.resolve("playtest.toml"), "game = \"b1.7.3\"\n"
                + "[runtime]\nenabled = false\nseed = 42\nprovider = \"stationapi-b1.7.3\"\n"
                + "[report]\nreporters = [\"dot\"]\nartifacts = \"out/artifacts\"\n");
        Project project = apply();
        WorldlineExtension extension = project.getExtensions().getByType(WorldlineExtension.class);
        assertEquals(42L, extension.getSeed().get());
        assertTrue(extension.getNoRuntime().get());
        assertEquals("stationapi-b1.7.3", extension.getProvider().get());
        WorldlineRunTask task = (WorldlineRunTask) project.getTasks().getByName("worldlineTest");
        assertEquals(List.of("dot"), task.getReporters().get());
        assertEquals(folder.resolve("out/artifacts").toFile().getCanonicalFile(),
                task.getArtifacts().get().getAsFile().getCanonicalFile());
        WorldlineRunTask playtestTask = (WorldlineRunTask) project.getTasks().getByName("playtest");
        assertEquals(List.of("dot"), playtestTask.getReporters().get());
        extension.getSeed().set(7L);
        assertEquals(7L, task.getSeed().get());
    }

    @Test void specsAndTextSeedConfigurePlaytestSourceSet() throws Exception {
        Files.writeString(folder.resolve("playtest.toml"),
                "specs = \"custom/specs\"\n[runtime]\nseed = \"skyblock\"\nenabled = false\n");
        Project project = apply();
        WorldlineExtension extension = project.getExtensions().getByType(WorldlineExtension.class);
        assertEquals((long) "skyblock".hashCode(), extension.getSeed().get());
        var ss = project.getExtensions().getByType(org.gradle.api.tasks.SourceSetContainer.class)
                .getByName("playtest");
        assertTrue(ss.getJava().getSrcDirs().stream().anyMatch(d -> d.getPath().endsWith("custom/specs")));
    }

    @Test void unknownKeysFailTheBuild() throws Exception {
        Files.writeString(folder.resolve("playtest.toml"), "[runtime]\nseeds = 1\n");
        Throwable error = assertThrows(RuntimeException.class, this::apply);
        String messages = "";
        for (Throwable cause = error; cause != null; cause = cause.getCause()) messages += cause.getMessage() + "\n";
        assertTrue(messages.contains("unknown key runtime.seeds; did you mean runtime.seed?"), messages);
    }

    @Test void oldWorldlineTomlStillWorks() throws Exception {
        Files.writeString(folder.resolve("worldline.toml"), "runtime = \"b1.7.3\"\nprofile = \"team\"\n"
                + "noRuntime = \"true\"\n");
        WorldlineExtension extension = apply().getExtensions().getByType(WorldlineExtension.class);
        assertTrue(extension.getNoRuntime().get());
        assertEquals("team", extension.getOracleProfile().get());
    }

    @Test void loaderComesFromTheFileAndTheBlockOverridesIt() throws Exception {
        Files.writeString(folder.resolve("playtest.toml"),
                "loader = \"stationapi\"\n[matrix]\nloader = [\"vanilla\"]\n");
        WorldlineExtension extension = apply().getExtensions().getByType(WorldlineExtension.class);
        assertEquals("stationapi", extension.getLoader().get());
        assertEquals(List.of("vanilla"), extension.getMatrix().getLoaders().get());
        extension.getLoader().set(extension.lazuliLoader());
        extension.matrix(matrix -> matrix.loader(extension.modLoader(), extension.lazuliLoader()));
        assertEquals("lazuli", extension.getLoader().get());
        assertEquals(List.of("modloader", "lazuli"), extension.getMatrix().getLoaders().get());
    }

    @Test void playtestInitWritesTheFileOnce() throws Exception {
        Project project = apply();
        PlaytestInitTask task = (PlaytestInitTask) project.getTasks().getByName("playtestInit");
        task.write();
        String text = Files.readString(folder.resolve("playtest.toml"));
        assertTrue(text.startsWith("# Playtest settings") && text.contains("loader = \"auto\""), text);
        assertThrows(RuntimeException.class, task::write);
        assertEquals(text, Files.readString(folder.resolve("playtest.toml")));
    }

    private Project apply() {
        Project project = ProjectBuilder.builder().withProjectDir(folder.toFile()).build();
        project.getPluginManager().apply("org.lazuria.playtest");
        return project;
    }
}
