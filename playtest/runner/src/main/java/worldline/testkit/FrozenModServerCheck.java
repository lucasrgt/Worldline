package worldline.testkit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import worldline.testkit.FrozenCaseCheck.Result;
import worldline.testkit.FrozenCaseCheck.Status;
import worldline.testmodel.ScenarioHexDigest;

/**
 * Runs a case of the protocol suite against the official server with mods installed. The client has no loader
 * and no mod, and what it saw must have the frozen signature. When it has not, the loader alone tells whether
 * the difference comes from the mods.
 */
final class FrozenModServerCheck {
    private final ModTrial trial;
    private final ScenarioRunnerOptions options;

    FrozenModServerCheck(ModTrial trial, ScenarioRunnerOptions options) {
        this.trial = trial;
        this.options = options;
    }

    Result run(FrozenCase item, Path runDir) throws Exception {
        String skipped = ModServer.skipped(trial.mods().loader());
        if (skipped != null) {
            return new Result(item, Status.SKIPPED, skipped, null, null);
        }
        String difference = with(item, trial.mods().files(), runDir.resolve("mods-1"));
        if (difference == null) {
            return new Result(item, Status.SAME, "the mods change nothing here", null, null);
        }
        loaderAlone(item, runDir);
        return new Result(item, Status.DIFFERENT, with(item, trial.mods().files(), runDir.resolve("mods-2")) == null
                ? difference + "; a second run with the mods was the same, so the mods are not repeatable here"
                : difference, null, null);
    }

    /** What a client saw differently on the server with these archives, or null. */
    private String with(FrozenCase item, List<Path> archives, Path folder) throws Exception {
        ModServer server = ModServer.write(trial.root(), trial, archives, Files.createDirectories(folder));
        String difference = FrozenServerCheck.difference(item, options, server.script(),
                folder.resolve("recorder.log"), true);
        if (!archives.isEmpty()) {
            server.proveLoaded(trial, archives);
        }
        return difference;
    }

    /** Fails when the loader alone does not repeat the case; its success is kept for the next mod. */
    private void loaderAlone(FrozenCase item, Path runDir) throws Exception {
        Path kept = trial.root().resolve(".worldline/playtest-vanilla/" + ScenarioHexDigest.sha256(
                Files.readString(trial.pin()) + item.sha256() + trial.java().environment().get("WORLDLINE_TWIN_JAVA"))
                + ".same");
        if (Files.isRegularFile(kept)) {
            return;
        }
        String difference = with(item, List.of(), runDir.resolve("loader"));
        if (difference != null) {
            throw new IllegalStateException(trial.mods().loader() + " with no mod differs here too, so this case"
                    + " says nothing about the mods: " + difference);
        }
        Files.createDirectories(kept.getParent());
        Files.writeString(kept, item.key() + "\n");
    }
}
