package worldline.testkit;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Options for executing TestKit 2.0 scenarios in twin or external-candidate mode. */
public final class ScenarioRunnerOptions {
    private Path repositoryRoot = Paths.get("").toAbsolutePath().normalize();
    private Path workDirectory;
    private Path baselineTrace;
    private Path scenarioFile;
    private List<String> externalCommand = Collections.<String>emptyList();
    private Path server;
    private InstalledMods mods;
    private int timeoutSeconds = 900;
    private boolean keepScratch;

    public ScenarioRunnerOptions repositoryRoot(Path repositoryRoot) {
        if (repositoryRoot == null) {
            throw new NullPointerException("repositoryRoot");
        }
        this.repositoryRoot = repositoryRoot.toAbsolutePath().normalize();
        return this;
    }

    public ScenarioRunnerOptions workDirectory(Path workDirectory) {
        this.workDirectory = workDirectory == null
                ? null : workDirectory.toAbsolutePath().normalize();
        return this;
    }

    public ScenarioRunnerOptions baselineTrace(Path baselineTrace) {
        this.baselineTrace = baselineTrace == null
                ? null : baselineTrace.toAbsolutePath().normalize();
        return this;
    }

    public ScenarioRunnerOptions scenarioFile(Path scenarioFile) {
        this.scenarioFile = scenarioFile == null
                ? null : scenarioFile.toAbsolutePath().normalize();
        return this;
    }

    public ScenarioRunnerOptions externalCommand(List<String> command) {
        if (command == null || command.isEmpty()) {
            this.externalCommand = Collections.<String>emptyList();
            return this;
        }
        List<String> copy = new ArrayList<String>(command.size());
        for (String token : command) {
            if (token == null || token.trim().isEmpty()) {
                throw new IllegalArgumentException("blank external candidate token");
            }
            copy.add(token);
        }
        this.externalCommand = Collections.unmodifiableList(copy);
        return this;
    }

    /** The server program a protocol case joins in place of the official one. */
    public ScenarioRunnerOptions server(Path server) {
        this.server = server == null ? null : server.toAbsolutePath().normalize();
        return this;
    }

    /** The mods a frozen case runs with on the official server. */
    public ScenarioRunnerOptions mods(InstalledMods mods) {
        this.mods = mods;
        return this;
    }

    public ScenarioRunnerOptions timeoutSeconds(int timeoutSeconds) {
        if (timeoutSeconds <= 0) {
            throw new IllegalArgumentException("timeoutSeconds must be > 0");
        }
        this.timeoutSeconds = timeoutSeconds;
        return this;
    }

    public ScenarioRunnerOptions keepScratch(boolean keepScratch) {
        this.keepScratch = keepScratch;
        return this;
    }

    public Path repositoryRoot() {
        return repositoryRoot;
    }

    public Path workDirectory() {
        return workDirectory != null
                ? workDirectory : repositoryRoot.resolve(".worldline/playtest");
    }

    public Path baselineTrace() {
        return baselineTrace;
    }

    public Path scenarioFile() {
        return scenarioFile;
    }

    public List<String> externalCommand() {
        return externalCommand;
    }

    public boolean hasExternalCandidate() {
        return !externalCommand.isEmpty();
    }

    public Path server() {
        return server;
    }

    public InstalledMods mods() {
        return mods;
    }

    public int timeoutSeconds() {
        return timeoutSeconds;
    }

    public boolean keepScratch() {
        return keepScratch;
    }
}
