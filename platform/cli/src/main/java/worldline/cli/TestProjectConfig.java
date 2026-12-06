package worldline.cli;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import worldline.projectconfig.ConfigLoader;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.LoaderHosts;
import worldline.projectconfig.ProjectConfig;

/**
 * Expands plain {@code worldline test [Spec] [options]} from playtest.toml in the current directory, or from
 * the defaults when there is none, after checking the loader against the mods.
 */
final class TestProjectConfig {
    private TestProjectConfig() {}

    static String[] expand(String[] arguments, PrintStream error) throws IOException {
        Path folder = Paths.get("").toAbsolutePath().normalize();
        ProjectConfig config = ConfigLoader.load(folder, ConfigLocations.current());
        for (String warning : config.warnings()) error.println("warning: " + warning);
        List<Path> mods = new ArrayList<>();
        for (String mod : config.strings("mods")) mods.add(config.project().resolve(mod));
        LoaderHosts.resolve(config.string("loader"), config.strings("matrix.loader"), mods);
        int first = 1; String spec = config.string("spec_class");
        if (arguments.length > 1 && !arguments[1].startsWith("-")) { spec = arguments[1]; first = 2; }
        List<String> flags = Arrays.asList(arguments).subList(first, arguments.length);
        return arguments(config, spec, flags);
    }

    /** The explicit {@code test run} arguments of {@code config}; {@code flags} replace options they name. */
    static String[] arguments(ProjectConfig config, String spec, List<String> flags) {
        List<String> options = new ArrayList<>();
        if (!config.strings("classpath").isEmpty())
            options.add("--classpath=" + String.join(File.pathSeparator, config.strings("classpath")));
        for (String mod : config.strings("mods")) options.add("--mod=" + mod);
        options.add("--world=" + config.string("world"));
        options.add(config.flag("runtime.enabled") ? "--provider=" + config.string("runtime.provider")
                : "--no-runtime");
        options.add("--seed=" + config.integer("runtime.seed"));
        options.add("--reporter=" + String.join(",", config.strings("report.reporters")));
        options.add("--json=" + config.string("report.json"));
        options.add("--junit=" + config.string("report.junit"));
        options.add("--artifacts=" + config.string("report.artifacts"));
        if (!"build/playtest/report.html".equals(config.string("report.html")))
            options.add("--html=" + config.string("report.html"));
        options.add("--snapshots=" + config.string("snapshots"));
        options.add("--runtime-lock=" + config.string("runtime.lock"));
        if (config.flag("runtime.overlay")) options.add("--overlay");
        List<String> expanded = new ArrayList<>(Arrays.asList("test", "run", config.string("specs"), spec));
        for (String option : options) if (!overridden(option, flags)) expanded.add(option);
        expanded.addAll(flags);
        return expanded.toArray(new String[0]);
    }

    private static boolean overridden(String option, List<String> flags) {
        String name = name(option);
        for (String flag : flags) {
            String other = name(flag);
            if (other.equals(name) || runtimeChoice(name) && runtimeChoice(other)) return true;
        }
        return false;
    }
    private static boolean runtimeChoice(String name) {
        return name.equals("--provider") || name.equals("--no-runtime");
    }
    private static String name(String option) {
        int split = option.indexOf('='); return split < 0 ? option : option.substring(0, split);
    }
}
