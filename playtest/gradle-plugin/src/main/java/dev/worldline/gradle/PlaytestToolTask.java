package dev.worldline.gradle;

import java.util.ArrayList;
import java.util.List;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.JavaExec;
import org.gradle.api.tasks.Optional;
import org.gradle.api.tasks.TaskAction;
import org.gradle.api.tasks.options.Option;

/** Runs {@code playtestDoctor}, {@code playtestLock}, or {@code playtestHeal} via {@code SpecRun}. */
public abstract class PlaytestToolTask extends JavaExec {
    @Input public abstract Property<String> getSubcommand();
    @Input @Optional public abstract Property<Boolean> getRunRuntime();
    @Input @Optional public abstract Property<String> getAgainstRef();
    @Input @Optional public abstract Property<String> getOnlyMods();
    @Input @Optional public abstract Property<String> getWithoutMods();
    @Input @Optional public abstract Property<String> getTargetWorld();

    @Option(option = "run", description = "Start the game during playtestDoctor to check mods at runtime.")
    public void setRunFlag(boolean value) { getRunRuntime().set(value); }

    @Option(option = "against", description = "Compare the modpack against a Git ref such as main.")
    public void setAgainstOption(String ref) { getAgainstRef().set(ref); }

    @Option(option = "only", description = "Comma-separated mod IDs to include with dependencies.")
    public void setOnlyOption(String ids) { getOnlyMods().set(ids); }

    @Option(option = "without", description = "Comma-separated mod IDs to exclude.")
    public void setWithoutOption(String ids) { getWithoutMods().set(ids); }

    @Option(option = "world", description = "World save folder for playtestHeal.")
    public void setWorldOption(String path) { getTargetWorld().set(path); }

    @TaskAction @Override public void exec() {
        List<String> args = new ArrayList<>();
        String sub = getSubcommand().get();
        args.add(sub);
        args.add("--root=" + getProject().getProjectDir().toPath().toAbsolutePath().normalize());
        if ("doctor".equals(sub) && Boolean.TRUE.equals(getRunRuntime().getOrNull())) args.add("--run");
        String against = getAgainstRef().getOrNull();
        if (against != null && !against.isEmpty()) args.add("--against=" + against);
        String only = getOnlyMods().getOrNull();
        if (only != null && !only.isEmpty()) args.add("--only=" + only);
        String without = getWithoutMods().getOrNull();
        if (without != null && !without.isEmpty()) args.add("--without=" + without);
        String world = getTargetWorld().getOrNull();
        if (world != null && !world.isEmpty()) args.add("--world=" + world);
        setArgs(args);
        super.exec();
    }
}
