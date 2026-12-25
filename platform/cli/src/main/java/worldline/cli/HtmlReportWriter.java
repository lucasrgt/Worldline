package worldline.cli;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import worldline.testkit.TestResult;
import worldline.testkit.TestRunResult;
import worldline.testkit.TestStatus;

/** Writes a self-contained offline HTML report at {@code build/playtest/report.html}. */
final class HtmlReportWriter {
    private HtmlReportWriter() {}

    static void write(Path target, String version, String game, String loader, TestRunResult result)
            throws IOException {
        if (target == null) return;
        Path dir = target.toAbsolutePath().normalize().getParent();
        if (dir != null) Files.createDirectories(dir);
        StringBuilder html = new StringBuilder();
        html.append("<!doctype html>\n<html lang=\"en\"><head><meta charset=\"utf-8\">")
                .append("<title>Playtest Report</title><style>")
                .append("body{font-family:system-ui,sans-serif;max-width:980px;margin:2rem auto;padding:0 1rem;")
                .append("color:#1c1917;background:#fafaf9}")
                .append("h1{font-size:1.25rem;margin:0 0 .5rem} .meta{color:#57534e;margin-bottom:1.2rem}")
                .append(".stats{display:flex;gap:1rem;margin-bottom:1.5rem;flex-wrap:wrap}")
                .append(".card{padding:.6rem .9rem;border-radius:6px;")
                .append("background:#fff;border:1px solid #e7e5e4}")
                .append("table{width:100%;border-collapse:collapse;background:#fff;border:1px solid #e7e5e4}")
                .append("th,td{padding:.55rem .7rem;border-bottom:1px solid #e7e5e4;")
                .append("text-align:left;font-size:.9rem}")
                .append(".badge{padding:.15rem .45rem;border-radius:4px;font-weight:600;font-size:.78rem}")
                .append(".PASSED{background:#dcfce7;color:#166534}")
                .append(".FAILED,.INTERRUPTED{background:#fee2e2;color:#991b1b}")
                .append(".FLAKY,.SKIPPED,.TODO{background:#fef9c3;color:#854d0e}")
                .append("pre{background:#f5f5f4;padding:.5rem;border-radius:4px;overflow:auto;margin:.4rem 0 0}")
                .append("</style></head><body>\n");
        html.append("<h1>PLAYTEST ").append(esc(version)).append(" · ").append(esc(game))
                .append(" · ").append(esc(loader)).append("</h1>\n");
        html.append("<div class=\"meta\">Duration: ").append(result.durationMillis()).append("ms");
        if (result.fatalError() != null)
            html.append(" · Fatal: <strong>").append(esc(result.fatalError())).append("</strong>");
        html.append("</div>\n<div class=\"stats\">")
                .append(card("Passed", result.count(TestStatus.PASSED)))
                .append(card("Failed", result.count(TestStatus.FAILED)))
                .append(card("Flaky", result.count(TestStatus.FLAKY)))
                .append(card("Optional failed", result.count(TestStatus.OPTIONAL_FAILED)))
                .append(card("Skipped", result.count(TestStatus.SKIPPED)))
                .append(card("Todo", result.count(TestStatus.TODO)))
                .append("</div>\n<table><thead><tr><th>Test</th><th>Status</th><th>Duration</th><th>Seed</th>")
                .append("<th>Details</th></tr></thead><tbody>\n");
        for (TestResult test : result.tests()) {
            html.append("<tr><td><strong>").append(esc(test.path())).append("</strong>");
            if (test.location() != null)
                html.append("<div><small>").append(esc(test.location().toString())).append("</small></div>");
            html.append("</td><td><span class=\"badge ").append(test.status().name()).append("\">")
                    .append(test.status().name()).append("</span></td><td>")
                    .append(test.durationMillis()).append("ms</td><td>").append(test.seed()).append("</td><td>");
            if (test.errorMessage() != null || test.expected() != null) {
                html.append("<pre>");
                if (test.errorType() != null) html.append(esc(test.errorType())).append(": ");
                html.append(esc(String.valueOf(test.errorMessage())));
                if (test.expected() != null) html.append("\nExpected: ").append(esc(test.expected()));
                if (test.received() != null) html.append("\nReceived: ").append(esc(test.received()));
                if (test.divergenceTick() >= 0) html.append("\nDivergence tick ").append(test.divergenceTick())
                        .append(" at ").append(esc(String.valueOf(test.divergenceField())));
                html.append("</pre>");
            }
            if (!test.artifacts().isEmpty()) {
                html.append("<div>");
                for (Path art : test.artifacts()) {
                    String href = dir == null ? art.toString()
                            : dir.relativize(art.toAbsolutePath().normalize()).toString().replace('\\', '/');
                    html.append("<a href=\"").append(esc(href)).append("\">")
                            .append(esc(art.getFileName().toString())).append("</a> ");
                }
                html.append("</div>");
            }
            html.append("</td></tr>\n");
        }
        html.append("</tbody></table></body></html>\n");
        Files.writeString(target, html.toString(), StandardCharsets.UTF_8);
    }

    private static String card(String label, long value) {
        return "<div class=\"card\"><strong>" + value + "</strong> " + esc(label) + "</div>";
    }

    private static String esc(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
