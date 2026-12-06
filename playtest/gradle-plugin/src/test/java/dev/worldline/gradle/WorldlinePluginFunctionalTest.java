package dev.worldline.gradle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import org.gradle.testkit.runner.BuildResult;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class WorldlinePluginFunctionalTest {
    @TempDir Path project;

    @Test void configuresAnIsolatedConsumerBuild() throws Exception {
        Files.writeString(project.resolve("settings.gradle.kts"), "rootProject.name = \"consumer\"\n");
        Files.writeString(project.resolve("build.gradle.kts"),
                "plugins { id(\"io.github.lucasrgt.worldline-playtest\") }\n"
                + "worldline {\n    noRuntime.set(true)\n    loader = stationApi()\n"
                + "    matrix { loader(modLoader(), lazuliLoader()) }\n}\n");
        Files.createDirectories(project.resolve("src/test/java"));
        BuildResult result = GradleRunner.create().withProjectDir(project.toFile())
                .withPluginClasspath().withArguments("tasks", "--all", "--stacktrace").build();
        assertTrue(result.getOutput().contains("worldlineTest"));
        assertTrue(result.getOutput().contains("worldlineScenario"));
        assertTrue(result.getOutput().contains("worldlineDoctor"));
    }

    @Test void validatesAndRunsScenarioAgainstPackagedTestKit() throws Exception {
        Path dist = Paths.get("../../.worldline/dist/testkit").toAbsolutePath().normalize();
        if (!Files.isRegularFile(dist.resolve("worldline-test-runner-"
                + WorldlineDistribution.VERSION + ".jar"))) {
            return;
        }
        Files.writeString(project.resolve("settings.gradle.kts"), "rootProject.name = \"consumer\"\n");
        Files.writeString(project.resolve("scenario.wlscenario"),
                "worldline-scenario 2\n"
                + "name gradle-check\n"
                + "game b1.7.3\n"
                + "variant vanilla\n"
                + "domain worldgen\n"
                + "seed 17320110707\n"
                + "dimension 0\n"
                + "observe twins-match\n");
        Files.writeString(project.resolve("playtest.toml"), "game_jdk = "
                + "\"" + System.getProperty("java.home").replace("\\", "/") + "\"\n");
        Files.writeString(project.resolve("build.gradle.kts"),
                "plugins { id(\"io.github.lucasrgt.worldline-playtest\") }\n"
                + "worldline {\n"
                + "    noRuntime.set(true)\n"
                + "    scenarioFile.set(layout.projectDirectory.file(\"scenario.wlscenario\"))\n"
                + "}\n");
        Files.createDirectories(project.resolve("src/test/java"));
        BuildResult result = GradleRunner.create().withProjectDir(project.toFile())
                .withPluginClasspath()
                .withArguments("worldlineScenarioValidate",
                        "-Pworldline.distributionDir=" + dist, "--stacktrace")
                .build();
        assertTrue(result.getOutput().contains("WORLDLINE_TESTKIT_VALIDATE=PASS"));
        assertTrue(result.getOutput().contains("compiled.format=worldgen-spec 1"));
    }
}
