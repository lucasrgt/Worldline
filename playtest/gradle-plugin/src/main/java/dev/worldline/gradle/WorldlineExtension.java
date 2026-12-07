package dev.worldline.gradle;

import javax.inject.Inject;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.Property;

import worldline.projectconfig.ProjectConfig;

/** Lazy public configuration for the Playtest Gradle integration. */
public class WorldlineExtension {
    private final Property<String> runtime;
    private final Property<String> oracleProfile;
    private final Property<String> provider;
    private final Property<Boolean> providerExplicit;
    private final Property<Long> seed;
    private final Property<Integer> javaRelease;
    private final Property<Boolean> noRuntime;
    private final ConfigurableFileCollection productClasspath;
    private final ConfigurableFileCollection modFiles;
    private final org.gradle.api.file.RegularFileProperty scenarioFile;
    private final org.gradle.api.file.RegularFileProperty baselineTrace;
    private final Property<String> candidateCommand;
    private final Property<String> loader;
    private final org.gradle.api.file.DirectoryProperty gameDir;
    private final Matrix matrix;

    @Inject public WorldlineExtension(ObjectFactory objects) {
        runtime = objects.property(String.class).convention("b1.7.3");
        oracleProfile = objects.property(String.class).convention("b173-local");
        provider = objects.property(String.class).convention("worldline.b173.B173TestRuntimeProvider");
        providerExplicit = objects.property(Boolean.class).convention(false);
        seed = objects.property(Long.class).convention(173L);
        javaRelease = objects.property(Integer.class).convention(8);
        noRuntime = objects.property(Boolean.class).convention(false);
        productClasspath = objects.fileCollection(); modFiles = objects.fileCollection();
        scenarioFile = objects.fileProperty();
        baselineTrace = objects.fileProperty();
        candidateCommand = objects.property(String.class);
        loader = objects.property(String.class).convention("auto");
        gameDir = objects.directoryProperty();
        matrix = new Matrix(objects.listProperty(String.class).convention(java.util.Collections.<String>emptyList()));
    }
    /** The host that runs the game: {@code vanilla()}, {@code modLoader()}, {@code stationApi()} or
     * {@code lazuliLoader()}; {@code auto} detects it from the mods. Overrides {@code loader} in playtest.toml. */
    public Property<String> getLoader() { return loader; }
    public Matrix getMatrix() { return matrix; }
    /** {@code matrix { loader(modLoader(), lazuliLoader()) }}: run the same tests once per host. */
    public void matrix(org.gradle.api.Action<? super Matrix> action) { action.execute(matrix); }
    public String vanilla() { return "vanilla"; }
    public String modLoader() { return "modloader"; }
    public String stationApi() { return "stationapi"; }
    public String lazuliLoader() { return "lazuli"; }

    /** Sets the default seed from an integer or string hash. */
    public void seed(String text) { seed.set(ProjectConfig.parseSeed(text, "playtest.seed")); }

    /** The {@code [matrix]} table of playtest.toml, overridable from the build. */
    public static final class Matrix {
        private final org.gradle.api.provider.ListProperty<String> loaders;
        Matrix(org.gradle.api.provider.ListProperty<String> loaders) { this.loaders = loaders; }
        public void loader(String... hosts) { loaders.set(java.util.Arrays.asList(hosts)); }
        public org.gradle.api.provider.ListProperty<String> getLoaders() { return loaders; }
    }
    public Property<String> getRuntime() { return runtime; }
    public Property<String> getOracleProfile() { return oracleProfile; }
    public Property<String> getProvider() { return provider; }
    public Property<Boolean> getProviderExplicit() { return providerExplicit; }
    public Property<Long> getSeed() { return seed; }
    public Property<Integer> getJavaRelease() { return javaRelease; }
    public Property<Boolean> getNoRuntime() { return noRuntime; }
    /** Folder holding {@code minecraft.jar} and {@code minecraft_server.jar}, overriding {@code game_files}. */
    public org.gradle.api.file.DirectoryProperty getGameDir() { return gameDir; }
    public ConfigurableFileCollection getProductClasspath() { return productClasspath; }
    public ConfigurableFileCollection getModFiles() { return modFiles; }
    public org.gradle.api.file.RegularFileProperty getScenarioFile() { return scenarioFile; }
    public org.gradle.api.file.RegularFileProperty getBaselineTrace() { return baselineTrace; }
    public Property<String> getCandidateCommand() { return candidateCommand; }
}
