package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.List;
import worldline.testkit.TestResult;
import worldline.testkit.TestRunResult;
import worldline.testkit.TestStatus;

/** Emits GitHub Actions annotations and appends Markdown job summaries to {@code GITHUB_STEP_SUMMARY}. */
final class GitHubActionsSupport {
    private GitHubActionsSupport() {}

    static boolean active() { return "true".equalsIgnoreCase(System.getenv("GITHUB_ACTIONS")); }

    static void emitTestSummary(TestRunResult result, String game, String loader, PrintStream output) {
        if (active()) {
            for (TestResult test : result.tests()) {
                if (test.status() != TestStatus.FAILED && test.status() != TestStatus.INTERRUPTED
                        && test.status() != TestStatus.FLAKY && test.status() != TestStatus.OPTIONAL_FAILED) continue;
                String kind = test.status() == TestStatus.OPTIONAL_FAILED ? "warning" : "error";
                String file = test.location() == null ? test.spec() : test.location().file();
                int line = test.failureLine() > 0 ? test.failureLine()
                        : (test.location() != null ? test.location().line() : 1);
                String msg = test.errorMessage() == null ? test.status().name() : test.errorMessage();
                output.println("::" + kind + " file=" + escapeProp(file) + ",line=" + line
                        + ",title=" + escapeProp(test.path()) + "::" + escapeData(test.path() + ": " + msg));
            }
        }
        String summaryPath = System.getenv("GITHUB_STEP_SUMMARY");
        if (summaryPath == null || summaryPath.isBlank()) return;
        StringBuilder md = new StringBuilder("## Playtest Results (")
                .append(game).append(" · ").append(loader).append(")\n\n")
                .append("| Status | Count |\n| --- | --- |\n")
                .append("| Passed | ").append(result.count(TestStatus.PASSED)).append(" |\n")
                .append("| Failed | ").append(result.count(TestStatus.FAILED)).append(" |\n")
                .append("| Flaky | ").append(result.count(TestStatus.FLAKY)).append(" |\n")
                .append("| Optional failed | ").append(result.count(TestStatus.OPTIONAL_FAILED)).append(" |\n")
                .append("| Skipped | ").append(result.count(TestStatus.SKIPPED)).append(" |\n\n");
        if (result.count(TestStatus.FAILED) > 0 || result.count(TestStatus.INTERRUPTED) > 0) {
            md.append("| Failed test | Location | Message |\n| --- | --- | --- |\n");
            for (TestResult t : result.tests()) {
                if (t.status() != TestStatus.FAILED && t.status() != TestStatus.INTERRUPTED) continue;
                String loc = (t.location() == null ? t.spec() : t.location().file())
                        + ":" + (t.failureLine() > 0 ? t.failureLine() : 1);
                md.append("| `").append(safeMd(t.path())).append("` | `").append(safeMd(loc))
                        .append("` | ").append(safeMd(String.valueOf(t.errorMessage()))).append(" |\n");
            }
            md.append('\n');
        }
        appendSummary(Paths.get(summaryPath), md.toString());
    }

    static void emitDoctorSummary(String header, List<String> broken, List<String> warnings, PrintStream output) {
        if (active()) {
            for (String item : broken) output.println("::error::" + escapeData(firstLine(item)));
            for (String item : warnings) output.println("::warning::" + escapeData(firstLine(item)));
        }
        String summaryPath = System.getenv("GITHUB_STEP_SUMMARY");
        if (summaryPath == null || summaryPath.isBlank()) return;
        StringBuilder md = new StringBuilder("## ").append(header.trim()).append("\n\n")
                .append("- Broken: ").append(broken.size()).append('\n')
                .append("- Warnings: ").append(warnings.size()).append("\n\n");
        for (String item : broken) md.append("- ❌ ").append(safeMd(firstLine(item))).append('\n');
        for (String item : warnings) md.append("- ⚠️ ").append(safeMd(firstLine(item))).append('\n');
        md.append('\n');
        appendSummary(Paths.get(summaryPath), md.toString());
    }

    private static void appendSummary(Path file, String text) {
        try {
            if (file.getParent() != null) Files.createDirectories(file.getParent());
            Files.writeString(file, text, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) { }
    }

    private static String firstLine(String text) {
        int nl = text.indexOf('\n'); return nl < 0 ? text : text.substring(0, nl).trim();
    }
    private static String escapeProp(String v) {
        return v.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A").replace(":", "%3A").replace(",", "%2C");
    }
    private static String escapeData(String v) {
        return v.replace("%", "%25").replace("\r", "%0D").replace("\n", "%0A");
    }
    private static String safeMd(String v) { return v.replace("|", "\\|").replace("\r", " ").replace("\n", " "); }
}
