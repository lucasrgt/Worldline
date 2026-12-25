package worldline.cli;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import worldline.testkit.InstalledMods;
import worldline.testkit.ScenarioRunnerOptions;

/** The {@code --mod}, {@code --mod-config} and {@code --loader} options of {@code playtest run} and {@code check}. */
final class PlaytestModOptions {
    private final List<Path> mods = new ArrayList<Path>();
    private Path config;
    private String loader;

    /** Whether {@code argument} is one of these options. */
    boolean take(String argument) {
        if (argument.startsWith("--mod=")) {
            mods.add(Path.of(PlaytestCommand.optionValue(argument)));
        } else if (argument.startsWith("--mod-config=")) {
            config = Path.of(PlaytestCommand.optionValue(argument));
        } else if (argument.startsWith("--loader=")) {
            loader = PlaytestCommand.optionValue(argument);
        } else {
            return false;
        }
        return true;
    }

    /** Sets the mods on {@code options}; returns what is wrong with the options, or null. */
    String apply(ScenarioRunnerOptions options) throws IOException {
        if (mods.isEmpty()) {
            return config != null || loader != null ? "--mod-config and --loader need --mod" : null;
        }
        if (options.hasExternalCandidate() || options.server() != null || options.baselineTrace() != null) {
            return "--mod runs the official game; it does not go with --candidate, --baseline or --server";
        }
        options.mods(InstalledMods.of(mods, config, loader));
        return null;
    }
}
