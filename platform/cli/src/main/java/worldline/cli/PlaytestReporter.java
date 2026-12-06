package worldline.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.List;
import org.lazuria.playtest.TestPlan;
import worldline.testkit.DefaultReporter;
import worldline.testkit.TestResult;
import worldline.testkit.TestStatus;

/** Console reporter showing the {@code PLAYTEST} header with version, game and loader. */
final class PlaytestReporter extends DefaultReporter {
    private static final String VERSION = "0.3.1";
    private final String game, loader;
    private final boolean verbose;

    PlaytestReporter(PrintStream output, boolean unicode, String game, String loader, boolean verbose) {
        super(output, unicode);
        this.game = game == null || game.isEmpty() ? "b1.7.3" : game;
        this.loader = loader == null || loader.isEmpty() ? "auto" : loader;
        this.verbose = verbose;
    }

    @Override public void runStarted(TestPlan plan, int selected) {
        output.println(" PLAYTEST  v" + VERSION + " · " + game + " · " + loader
                + "  (" + selected + " selected)");
        output.println();
    }

    @Override public void runStarted(List<TestPlan> plans, int selected) {
        output.println(" PLAYTEST  v" + VERSION + " · " + game + " · " + loader
                + "  (" + plans.size() + " files | " + selected + " selected)");
        output.println();
    }

    @Override public void testFinished(TestResult result) {
        super.testFinished(result);
        if (!verbose) return;
        output.println("   at " + result.location() + " | attempts " + result.attempts()
                + " | seed " + result.seed());
        for (Path artifact : result.artifacts()) output.println("   artifact " + displayArtifact(artifact));
        if (result.status() == TestStatus.FAILED) output.println();
    }

    private static Path displayArtifact(Path artifact) {
        String name = artifact.getFileName().toString();
        if (name.equals("failure.wltrace")) return artifact.resolveSibling("failure.trace");
        if (name.equals("timeout.wltrace")) return artifact.resolveSibling("timeout.trace");
        if (name.equals("minimized.wlscenario")) return artifact.resolveSibling("minimized.scenario");
        return artifact;
    }
}
