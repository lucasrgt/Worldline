import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/** Isolated positive and fail-closed checks for PublishGraphCheck. */
public final class PublishGraphCheckTest {
    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Path root = Files.createTempDirectory("worldline-publish-graph-").toAbsolutePath();
        try {
            fixture(root);
            List<String> ok = PublishGraphCheck.check(root);
            require(ok.isEmpty(), "expected clean publish graph, got: " + ok);

            Path apiBuild = root.resolve("publish/worldline-api/build.gradle.kts");
            String origApi = Files.readString(apiBuild, StandardCharsets.UTF_8);
            Files.writeString(apiBuild, origApi + "\ndependencies { api(project(\":worldline-engine\")) }\n",
                    StandardCharsets.UTF_8);
            List<String> backEdge = PublishGraphCheck.check(root);
            require(backEdge.stream().anyMatch(m -> m.contains("worldline-api/build.gradle.kts")),
                    "expected illegal back-edge failure, got: " + backEdge);
            Files.writeString(apiBuild, origApi, StandardCharsets.UTF_8);

            Path runnerBuild = root.resolve("publish/worldline-runner/build.gradle.kts");
            Files.writeString(runnerBuild, "dependencies { api(project(\":worldline-api\")) }\n",
                    StandardCharsets.UTF_8);
            List<String> dropped = PublishGraphCheck.check(root);
            require(dropped.stream().anyMatch(m -> m.contains("worldline-runner/build.gradle.kts")),
                    "expected missing dependency edge failure, got: " + dropped);
        } finally {
            SafeTreeDelete.delete(root);
        }
        System.out.println("  publish graph self-test: passed");
    }

    private static void fixture(Path root) throws IOException {
        StringBuilder layers = new StringBuilder("modules=");
        layers.append(String.join(",", PublishGraphCheck.ARTIFACT_MODULES.values().stream()
                .flatMap(List::stream).toList())).append("\n");
        layers.append("module.api.dependencies=\n");
        layers.append("module.extensions.dependencies=api\n");
        layers.append("module.invariants.dependencies=api\n");
        layers.append("module.trace.dependencies=\n");
        layers.append("module.analysis.dependencies=trace\n");
        layers.append("module.modtest.dependencies=trace,mods,analysis\n");
        layers.append("module.minimization.dependencies=trace,analysis\n");
        layers.append("module.atlas.dependencies=api,extensions,invariants,semantics,trace,minimization\n");
        layers.append("module.fuzz.dependencies=trace,analysis,minimization,semantics\n");
        layers.append("module.profiling.dependencies=trace,minimization\n");
        layers.append("module.coverage.dependencies=trace,minimization,semantics\n");
        layers.append("module.semantics.dependencies=api\n");
        layers.append("module.kernel.dependencies=api\n");
        layers.append("module.reproduction.dependencies=api\n");
        layers.append("module.testmodel.dependencies=api\n");
        layers.append("module.testapi.dependencies=api,testmodel\n");
        layers.append("module.smoketest.dependencies=api,testmodel,testapi\n");
        layers.append("module.testkit.dependencies=api,extensions,trace,mods,analysis,modtest,minimization,"
                + "testmodel,testapi\n");
        layers.append("module.cli.dependencies=projectconfig,api,invariants,symbolgraph,semantics,trace,"
                + "reproduction,mods,analysis,modtest,minimization,atlas,testmodel,testapi,testkit,"
                + "fuzz,profiling,coverage\n");
        write(root, "gate/architecture/layers.properties", layers.toString());

        StringBuilder settings = new StringBuilder("rootProject.name = \"worldline\"\n");
        for (String name : PublishGraphCheck.ARTIFACT_MODULES.keySet())
            settings.append("include(\":").append(name).append("\")\n");
        for (String name : PublishGraphCheck.EXTRA_ARTIFACTS.keySet())
            settings.append("include(\":").append(name).append("\")\n");
        write(root, "settings.gradle.kts", settings.toString());

        writeBuild(root, "worldline-api", Set.of());
        writeBuild(root, "worldline-engine", Set.of("worldline-api"));
        writeBuild(root, "worldline-spec", Set.of("worldline-api"));
        writeBuild(root, "worldline-runner", Set.of("worldline-api", "worldline-engine", "worldline-spec"));
        writeBuild(root, "worldline-cli",
                Set.of("worldline-api", "worldline-engine", "worldline-spec", "worldline-runner"));
        for (var extra : PublishGraphCheck.EXTRA_ARTIFACTS.entrySet()) {
            writeBuild(root, extra.getKey(), extra.getValue());
        }
    }

    private static void writeBuild(Path root, String artifact, Set<String> deps) throws IOException {
        StringBuilder sb = new StringBuilder("dependencies {\n");
        for (String dep : deps) sb.append("    api(project(\":").append(dep).append("\"))\n");
        sb.append("}\n");
        write(root, "publish/" + artifact + "/build.gradle.kts", sb.toString());
    }

    private static void write(Path root, String relative, String content) throws IOException {
        Path file = root.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
