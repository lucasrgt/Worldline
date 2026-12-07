package dev.worldline.gradle;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputDirectory;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;
import worldline.projectconfig.LoaderHosts;
import worldline.projectconfig.ProjectConfig;

/** Isolated runner task backing {@code playtest}, {@code playtestMinimize} and {@code worldlineTest*}. */
public abstract class WorldlineRunTask extends JavaExec {
    @Input public abstract Property<String> getWorldlineCommand();
    @Input public abstract Property<String> getGameVersion();
    @Input public abstract Property<String> getProviderName();
    @Input public abstract Property<Boolean> getProviderExplicit();
    @Input public abstract Property<Long> getSeed();
    @Input public abstract Property<Boolean> getNoRuntime();
    @Input public abstract Property<Boolean> getUpdateSnapshots();
    @Input public abstract Property<Boolean> getAcquireRuntime();
    @InputDirectory @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract DirectoryProperty getSpecClasses();
    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getProductClasspath();
    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getModFiles();
    @Internal public abstract RegularFileProperty getRuntimeLock();
    @Internal public abstract DirectoryProperty getArtifacts();
    @Internal public abstract DirectoryProperty getSnapshots();
    @Internal public abstract RegularFileProperty getJunitReport();
    @Internal public abstract RegularFileProperty getJsonReport();
    @Internal public abstract RegularFileProperty getHtmlReport();
    @Input public abstract ListProperty<String> getReporters();
    @Input public abstract Property<String> getSpecClass();
    @Input public abstract Property<String> getWorld();
    @Input public abstract Property<Boolean> getOverlay();
    @Input public abstract Property<String> getLoader();
    @Input public abstract ListProperty<String> getMatrixLoaders();
    @InputFiles @Optional @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getConfigMods();
    @Input @Optional public abstract Property<String> getNameFilter();
    @Input @Optional public abstract Property<String> getFileFilter();
    @Input @Optional public abstract Property<String> getTagFilter();
    @Input @Optional public abstract Property<String> getReporterOverride();
    @Input @Optional public abstract Property<String> getSeedOverride();
    @Input @Optional public abstract Property<String> getOnlyMods();
    @Input @Optional public abstract Property<String> getWithoutMods();
    @Input @Optional public abstract Property<Boolean> getCiFlag();
    @Input @Optional public abstract Property<Boolean> getAllowOnlyFlag();
    @Input @Optional public abstract Property<Boolean> getNoUnicodeFlag();
    @Input @Optional public abstract Property<Boolean> getShuffleFlag();
    @Input @Optional public abstract Property<Boolean> getPassWithNoTestsFlag();
    @Input @Optional public abstract Property<String> getTimeoutOption();
    @Input @Optional public abstract Property<String> getRetryOption();
    @Input @Optional public abstract Property<String> getBailOption();
    @Input @Optional public abstract Property<String> getVerifyOption();
    @Input @Optional public abstract Property<String> getRepeatOption();
    @Input @Optional public abstract Property<String> getRunsOption();

    @Option(option = "name", description = "Run only tests matching this regex.")
    public void setNameOption(String regex) { getNameFilter().set(regex); }
    @Option(option = "file", description = "Run only spec classes matching this regex.")
    public void setFileOption(String regex) { getFileFilter().set(regex); }
    @Option(option = "tag", description = "Run only tests carrying this tag.")
    public void setTagOption(String tag) { getTagFilter().set(tag); }
    @Option(option = "reporter", description = "Comma-separated reporters: default,verbose,dot,agent,json,junit.")
    public void setReporterOption(String list) { getReporterOverride().set(list); }
    @Option(option = "seed", description = "Seed value (integer or string).")
    public void setSeedOption(String seed) { getSeedOverride().set(seed); }
    @Option(option = "only", description = "Comma-separated mod IDs to include.")
    public void setOnlyOption(String ids) { getOnlyMods().set(ids); }
    @Option(option = "without", description = "Comma-separated mod IDs to exclude.")
    public void setWithoutOption(String ids) { getWithoutMods().set(ids); }
    @Option(option = "update-snapshots", description = "Update stored snapshots instead of asserting.")
    public void setUpdateOption(boolean value) { getUpdateSnapshots().set(value); }
    @Option(option = "no-runtime", description = "Run without starting the game runtime.")
    public void setNoRuntimeOption(boolean value) { getNoRuntime().set(value); }
    @Option(option = "ci", description = "Fail when a test uses .only().")
    public void setCiOption(boolean value) { getCiFlag().set(value); }
    @Option(option = "allow-only", description = "Permit .only() in CI mode.")
    public void setAllowOnlyOption(boolean value) { getAllowOnlyFlag().set(value); }
    @Option(option = "no-unicode", description = "Disable Unicode status symbols.")
    public void setNoUnicodeOption(boolean value) { getNoUnicodeFlag().set(value); }
    @Option(option = "shuffle", description = "Shuffle test execution order using seed.")
    public void setShuffleOption(boolean value) { getShuffleFlag().set(value); }
    @Option(option = "pass-with-no-tests", description = "Pass when no tests match filters.")
    public void setPassEmptyOption(boolean value) { getPassWithNoTestsFlag().set(value); }
    @Option(option = "timeout", description = "Default per-test timeout in ms.")
    public void setTimeoutFlag(String ms) { getTimeoutOption().set(ms); }
    @Option(option = "retry", description = "Extra retry attempts per failed test.")
    public void setRetryFlag(String count) { getRetryOption().set(count); }
    @Option(option = "bail", description = "Stop after N failures.")
    public void setBailFlag(String count) { getBailOption().set(count); }
    @Option(option = "verify", description = "Run across N seeds/rotations.")
    public void setVerifyFlag(String count) { getVerifyOption().set(count); }
    @Option(option = "repeat", description = "Repeat each test N times.")
    public void setRepeatFlag(String count) { getRepeatOption().set(count); }
    @Option(option = "runs", description = "Generated sequences per state-machine test.")
    public void setRunsFlag(String count) { getRunsOption().set(count); }

    @TaskAction @Override public void exec() {
        List<String> arguments = new ArrayList<>();
        arguments.add("test"); arguments.add(getWorldlineCommand().get());
        File classesDir = getSpecClasses().get().getAsFile();
        classesDir.mkdirs();
        arguments.add(classesDir.getAbsolutePath());
        if (!getSpecClass().get().equals("*")) arguments.add(getSpecClass().get());
        List<File> products = getProductClasspath().getFiles().stream()
                .sorted(Comparator.comparing(File::getAbsolutePath)).collect(Collectors.toList());
        if (!products.isEmpty()) arguments.add("--classpath=" + products.stream()
                .map(File::getAbsolutePath).collect(Collectors.joining(File.pathSeparator)));
        List<File> mods = getModFiles().plus(getConfigMods()).getFiles().stream().map(File::getAbsoluteFile)
                .distinct().sorted(Comparator.comparing(File::getAbsolutePath)).collect(Collectors.toList());
        List<String> matrix = getMatrixLoaders().get();
        String resolvedHost;
        try {
            if (!matrix.isEmpty()) {
                List<String> hosts = LoaderHosts.resolveMatrix(getLoader().get(), matrix,
                        mods.stream().map(File::toPath).collect(Collectors.toList()));
                resolvedHost = hosts.get(0);
                arguments.add("--matrix=" + String.join(",", hosts));
            } else if (mods.size() > 1) {
                resolvedHost = LoaderHosts.resolveModpack(getLoader().get(),
                        mods.stream().map(File::toPath).collect(Collectors.toList()));
            } else {
                resolvedHost = LoaderHosts.resolve(getLoader().get(), matrix,
                        mods.stream().map(File::toPath).collect(Collectors.toList()));
            }
        } catch (java.io.IOException | IllegalArgumentException error) {
            throw new GradleException("Playtest: " + error.getMessage(), error);
        }
        if (!mods.isEmpty()) arguments.add("--mod=" + mods.get(0).getAbsolutePath());
        boolean noRt = Boolean.TRUE.equals(getNoRuntime().get());
        arguments.add("--game=" + getGameVersion().get());
        arguments.add("--loader=" + resolvedHost);
        if (noRt) arguments.add("--no-runtime");
        else {
            String provider = Boolean.TRUE.equals(getProviderExplicit().get())
                    ? getProviderName().get() : LoaderHosts.providerId(resolvedHost);
            arguments.add("--provider=" + provider);
            if (!Boolean.TRUE.equals(getProviderExplicit().get())) arguments.add("--auto-runtime");
            if (Boolean.TRUE.equals(getAcquireRuntime().get())) arguments.add("--acquire-runtime");
        }
        String seedText = getSeedOverride().getOrNull();
        long seed = (seedText != null && !seedText.isEmpty())
                ? ProjectConfig.parseSeed(seedText, "--seed") : getSeed().get();
        arguments.add("--seed=" + seed);
        arguments.add("--world=" + getWorld().get());
        if (Boolean.TRUE.equals(getOverlay().get())) arguments.add("--overlay");
        arguments.add("--runtime-lock=" + getRuntimeLock().get().getAsFile().getAbsolutePath());
        arguments.add("--artifacts=" + getArtifacts().get().getAsFile().getAbsolutePath());
        arguments.add("--snapshots=" + getSnapshots().get().getAsFile().getAbsolutePath());
        arguments.add("--html=" + getHtmlReport().get().getAsFile().getAbsolutePath());
        if ("run".equals(getWorldlineCommand().get()) || "minimize".equals(getWorldlineCommand().get())) {
            String rep = getReporterOverride().getOrNull();
            arguments.add("--reporter=" + (rep != null && !rep.isEmpty() ? rep : String.join(",", getReporters().get())));
            arguments.add("--junit=" + getJunitReport().get().getAsFile().getAbsolutePath());
            arguments.add("--json=" + getJsonReport().get().getAsFile().getAbsolutePath());
        }
        if (Boolean.TRUE.equals(getUpdateSnapshots().get())) arguments.add("--update-snapshots");
        optionalValue(arguments, "--name=", getNameFilter().getOrNull());
        optionalValue(arguments, "--file=", getFileFilter().getOrNull());
        optionalValue(arguments, "--tag=", getTagFilter().getOrNull());
        optionalValue(arguments, "--only=", getOnlyMods().getOrNull());
        optionalValue(arguments, "--without=", getWithoutMods().getOrNull());
        optionalValue(arguments, "--timeout=", getTimeoutOption().getOrNull());
        optionalValue(arguments, "--retry=", getRetryOption().getOrNull());
        optionalValue(arguments, "--bail=", getBailOption().getOrNull());
        optionalValue(arguments, "--verify=", getVerifyOption().getOrNull());
        optionalValue(arguments, "--repeat=", getRepeatOption().getOrNull());
        optionalValue(arguments, "--runs=", getRunsOption().getOrNull());
        optionalFlag(arguments, "--ci", getCiFlag().getOrNull());
        optionalFlag(arguments, "--allow-only", getAllowOnlyFlag().getOrNull());
        optionalFlag(arguments, "--no-unicode", getNoUnicodeFlag().getOrNull());
        optionalFlag(arguments, "--shuffle", getShuffleFlag().getOrNull());
        optionalFlag(arguments, "--pass-with-no-tests", getPassWithNoTestsFlag().getOrNull());
        arguments.add("--use-project-mods");
        setArgs(arguments); super.exec();
    }

    private static void optionalValue(List<String> out, String prefix, String val) {
        if (val != null && !val.isEmpty()) out.add(prefix + val);
    }
    private static void optionalFlag(List<String> out, String flag, Boolean on) {
        if (Boolean.TRUE.equals(on)) out.add(flag);
    }
}
