package dev.worldline.gradle;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import org.gradle.api.GradleException;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.artifacts.Configuration;
import org.gradle.api.file.RegularFile;
import org.gradle.api.plugins.JavaPlugin;
import org.gradle.api.provider.Provider;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;
import org.gradle.api.tasks.compile.JavaCompile;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.ConfigSchema;
import worldline.projectconfig.LegacyConfigFiles;
import worldline.projectconfig.ProjectConfig;

/** Published binary plugin ({@code org.lazuria.playtest}): configures the {@code playtest} source set and tasks. */
public final class WorldlinePlugin implements Plugin<Project> {
    public static final String VERSION = "0.3.1";

    @Override public void apply(Project project) {
        project.getPluginManager().apply(JavaPlugin.class);
        WorldlineExtension extension = project.getExtensions().create("playtest", WorldlineExtension.class);
        ProjectConfig config = applyProjectConfig(project, extension);
        SourceSetContainer sources = project.getExtensions().getByType(SourceSetContainer.class);
        SourceSet main = sources.findByName(SourceSet.MAIN_SOURCE_SET_NAME);
        String specDir = config.string("specs");
        SourceSet tests = sources.create("playtest", source -> {
            source.getJava().setSrcDirs(java.util.Collections.singletonList(specDir));
            source.getResources().setSrcDirs(java.util.Collections.singletonList("src/playtest/resources"));
        });
        if (main != null) {
            tests.setCompileClasspath(tests.getCompileClasspath().plus(main.getOutput()).plus(main.getCompileClasspath()));
            tests.setRuntimeClasspath(tests.getRuntimeClasspath().plus(main.getOutput()).plus(main.getRuntimeClasspath()));
        }
        tests.setCompileClasspath(tests.getCompileClasspath().plus(extension.getProductClasspath()));
        tests.setRuntimeClasspath(tests.getRuntimeClasspath().plus(extension.getProductClasspath()));
        Configuration implementation = project.getConfigurations().getByName(tests.getImplementationConfigurationName());
        implementation.defaultDependencies(dependencies -> {
            dependencies.add(project.getDependencies().create(
                    project.files(WorldlineDistribution.artifact(project, config.string("cache"), "api", ""))));
            for (String coordinate : config.strings("extensions"))
                dependencies.add(project.getDependencies().create(coordinate));
        });
        Configuration runner = project.getConfigurations().create("playtestRunner", value -> {
            value.setCanBeConsumed(false); value.setCanBeResolved(true);
            value.defaultDependencies(dependencies -> dependencies.add(project.getDependencies().create(
                    project.files(WorldlineDistribution.artifact(project, config.string("cache"), "runner", "")))));
        });
        project.getTasks().named(tests.getCompileJavaTaskName(), JavaCompile.class).configure(task -> {
            task.getOptions().getRelease().set(extension.getJavaRelease());
            task.getOptions().getCompilerArgs().addAll(java.util.Arrays.asList("-Xlint:all,-options", "-Werror"));
            task.doLast(ignored -> task.getDestinationDirectory().get().getAsFile().mkdirs());
        });
        boolean updateDefault = project.hasProperty("u") || "true".equals(project.findProperty("updateSnapshots"));
        registerRun(project, config, extension, tests, runner, "playtest", "run", updateDefault);
        registerRun(project, config, extension, tests, runner, "playtestMinimize", "minimize", updateDefault);
        registerRun(project, config, extension, tests, runner, "worldlineTest", "run", updateDefault);
        registerRun(project, config, extension, tests, runner, "worldlineTestList", "list", false);
        registerRun(project, config, extension, tests, runner, "worldlineTestInspect", "inspect", false);
        registerRun(project, config, extension, tests, runner, "worldlineTestWatch", "watch", false);
        registerRun(project, config, extension, tests, runner, "worldlineTestMinimize", "minimize", false);
        registerRun(project, config, extension, tests, runner, "worldlineTestUpdateSnapshots", "run", true);
        registerScenario(project, config, extension, runner, "worldlineScenarioValidate", "validate");
        registerScenario(project, config, extension, runner, "worldlineScenario", "run");
        registerTool(project, config, tests, runner, "playtestDoctor", "verification", "doctor");
        registerTool(project, config, tests, runner, "playtestLock", "playtest", "lock");
        registerTool(project, config, tests, runner, "playtestHeal", "playtest", "heal");
        project.getTasks().register("worldlineDoctor", WorldlineDoctorTask.class, task -> task.setGroup("verification"));
        project.getTasks().register("worldlineVerifyOracle", WorldlineVerifyOracleTask.class,
                task -> task.setGroup("verification"));
        project.getTasks().register("worldlineAcquireRuntime", WorldlineAcquireTask.class,
                task -> task.setGroup("worldline"));
        project.getTasks().register("worldlineConfigure", WorldlineConfigureTask.class,
                task -> task.setGroup("worldline"));
        project.getTasks().register("playtestInit", PlaytestInitTask.class, task -> task.setGroup("playtest"));
        project.getTasks().register("worldlineMappings", JavaExec.class, task -> {
            task.setGroup("worldline"); task.setClasspath(runner);
            task.getMainClass().set("worldline.cli.WorldlineCli"); task.args("semantics", "show");
        });
        project.getTasks().named("check").configure(task -> task.dependsOn("playtest"));
        project.afterEvaluate(ignored -> {
            WorldlineDiscovery.apply(project, extension);
            OraclePaths paths = OraclePaths.resolve(project, extension);
            project.getTasks().named("worldlineDoctor", WorldlineDoctorTask.class).configure(task -> task.configure(
                    project.getProjectDir().toPath().resolve(specDir),
                    project.getRootDir().toPath().toAbsolutePath().normalize(), paths,
                    !extension.getNoRuntime().get()));
        });
    }

    private static void registerRun(Project project, ProjectConfig config, WorldlineExtension extension,
            SourceSet tests, Configuration runner, String name, String command, boolean update) {
        boolean acquire = !"true".equals(String.valueOf(project.findProperty("playtest.offline")));
        project.getTasks().register(name, WorldlineRunTask.class, task -> {
            task.setGroup("verification"); task.dependsOn(tests.getClassesTaskName());
            task.getWorldlineCommand().set(command);
            task.getGameVersion().set(extension.getRuntime());
            task.getProviderName().set(extension.getProvider());
            task.getProviderExplicit().set(extension.getProviderExplicit());
            task.getSeed().set(extension.getSeed());
            task.getNoRuntime().set(extension.getNoRuntime());
            task.getUpdateSnapshots().set(update);
            task.getAcquireRuntime().set(acquire);
            task.getSpecClasses().set(project.getLayout().getBuildDirectory().dir("classes/java/" + tests.getName()));
            task.getProductClasspath().from(extension.getProductClasspath());
            task.getModFiles().from(extension.getModFiles());
            task.getRuntimeLock().convention(file(project, config, "runtime.lock"));
            task.getArtifacts().convention(project.getLayout().dir(
                    project.provider(() -> config.path("report.artifacts").toFile())));
            task.getSnapshots().convention(project.getLayout().dir(
                    project.provider(() -> config.path("snapshots").toFile())));
            task.getJunitReport().convention(file(project, config, "report.junit"));
            task.getJsonReport().convention(file(project, config, "report.json"));
            task.getHtmlReport().convention(file(project, config, "report.html"));
            task.getReporters().convention(config.strings("report.reporters"));
            task.getSpecClass().convention(config.string("spec_class"));
            task.getWorld().convention(config.path("world").toString());
            task.getOverlay().convention(config.flag("runtime.overlay"));
            task.getLoader().set(extension.getLoader());
            task.getMatrixLoaders().set(extension.getMatrix().getLoaders());
            for (String mod : config.strings("mods")) task.getConfigMods().from(config.project().resolve(mod));
            if (extension.getGameDir().isPresent()) {
                Path dir = extension.getGameDir().get().getAsFile().toPath();
                task.environment("WORLDLINE_CLIENT_JAR", dir.resolve("minecraft.jar").toString());
                task.environment("WORLDLINE_SERVER_JAR", dir.resolve("minecraft_server.jar").toString());
            }
            gameJdk(task, config);
            task.setClasspath(runner.plus(tests.getRuntimeClasspath()).plus(extension.getProductClasspath()));
            task.getMainClass().set("worldline.cli.SpecRun");
        });
    }

    private static void registerTool(Project project, ProjectConfig config, SourceSet tests, Configuration runner,
            String name, String group, String subcommand) {
        project.getTasks().register(name, PlaytestToolTask.class, task -> {
            task.setGroup(group);
            task.getSubcommand().set(subcommand);
            task.setClasspath(runner.plus(tests.getRuntimeClasspath()));
            task.getMainClass().set("worldline.cli.SpecRun");
            gameJdk(task, config);
        });
    }

    private static void registerScenario(Project project, ProjectConfig config, WorldlineExtension extension,
            Configuration runner, String name, String command) {
        project.getTasks().register(name, WorldlineScenarioTask.class, task -> {
            task.setGroup("verification");
            task.getScenarioCommand().set(command);
            task.getScenarioFile().set(extension.getScenarioFile());
            task.getBaselineTrace().set(extension.getBaselineTrace());
            task.getCandidateCommand().set(extension.getCandidateCommand());
            task.getWorkDirectory().set(project.getLayout().getBuildDirectory().dir("playtest/scenarios"));
            task.getTraceOutput().set(project.getLayout().getBuildDirectory().file("playtest/scenarios/last.trace"));
            task.getDiffOutput().set(project.getLayout().getBuildDirectory().file("playtest/scenarios/last.diff"));
            task.setClasspath(runner);
            task.getMainClass().set("worldline.cli.WorldlineCli");
            gameJdk(task, config);
        });
    }

    private static ProjectConfig applyProjectConfig(Project project, WorldlineExtension extension) {
        Path folder = project.getProjectDir().toPath();
        try {
            ProjectConfig config = ConfigLoader.load(folder, ConfigLocations.current());
            for (String warning : config.warnings()) project.getLogger().warn("Playtest: {}", warning);
            extension.getRuntime().convention(config.string("game"));
            extension.getProvider().convention(config.string("runtime.provider"));
            extension.getProviderExplicit().convention(!config.origin("runtime.provider").equals("default"));
            extension.getSeed().convention(config.integer("runtime.seed"));
            extension.getNoRuntime().convention(!config.flag("runtime.enabled"));
            boolean legacy = !Files.isRegularFile(folder.resolve(ConfigSchema.PROJECT_FILE))
                    && Files.isRegularFile(folder.resolve(LegacyConfigFiles.TOML));
            extension.getOracleProfile().convention(legacy ? LegacyConfigFiles.read(folder).profile
                    : LegacyConfigFiles.DEFAULT_PROFILE);
            for (String entry : config.strings("classpath"))
                extension.getProductClasspath().from(folder.resolve(entry));
            extension.getLoader().convention(config.string("loader"));
            extension.getMatrix().getLoaders().convention(config.strings("matrix.loader"));
            return config;
        } catch (IOException error) { throw new GradleException("cannot read Playtest configuration", error); }
    }

    private static Provider<RegularFile> file(Project project, ProjectConfig config, String key) {
        return project.getLayout().file(project.provider(() -> config.path(key).toFile()));
    }

    private static void gameJdk(JavaExec task, ProjectConfig config) {
        String jdk = config.string("game_jdk");
        if (jdk.isEmpty()) return;
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
        task.setExecutable(Paths.get(jdk, "bin", windows ? "java.exe" : "java").toString());
    }
}
