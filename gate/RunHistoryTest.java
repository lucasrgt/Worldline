import java.util.List;

/** Self-test for {@link RunHistory}. */
public final class RunHistoryTest {
    private static final String FIRST = "{ \"schema\": 2, \"profile\": \"verify\", \"status\": \"passed\","
            + " \"started\": \"2026-12-20T10:00:00Z\", \"elapsed_ms\": 60000, \"latency_class\": \"measured\","
            + " \"run\": \"1-1\", \"commit\": \"aaaaaaaaaaaa\", \"branch\": \"main\", \"dirty\": false,"
            + " \"os\": \"Linux\", \"java\": \"21\", \"work\": {\"modules_compiled\": 0}, \"stages\": ["
            + " {\"name\": \"docs\", \"status\": \"passed\", \"elapsed_ms\": 500},"
            + " {\"name\": \"tests\", \"status\": \"passed\", \"elapsed_ms\": 40000} ], \"error\": null}";
    private static final String SECOND = FIRST.replace("10:00:00", "11:00:00").replace("aaaaaaaaaaaa", "bbbbbbbbbbbb")
            .replace("\"dirty\": false", "\"dirty\": true").replace("\"elapsed_ms\": 40000", "\"elapsed_ms\": 52500")
            .replace("{\"name\": \"docs\", \"status\": \"passed\", \"elapsed_ms\": 500},",
                    "{\"name\": \"line-endings\", \"status\": \"passed\", \"elapsed_ms\": 700},");

    private RunHistoryTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        RunHistory.Run run = RunHistory.parse(FIRST);
        require(run != null && run.commit().equals("aaaaaaaaaaaa") && !run.dirty() && run.millis() == 60000
                && run.stages().equals(java.util.Map.of("docs", 500L, "tests", 40000L)), "wrong run: " + run);
        require(RunHistory.parse("not a ledger line") == null, "a foreign line was read as a run");
        List<String> report = RunHistory.report(List.of(FIRST, "garbage", SECOND), 10);
        require(report.size() == 6, "wrong report: " + report);
        require(report.get(0).contains("last 2 of 2") && report.get(2).contains("bbbbbbbbb*  verify   passed"),
                "wrong run lines: " + report);
        require(report.get(3).endsWith("against the run of 2026-12-20T10:00:00Z:"), "wrong header: " + report);
        require(report.get(4).endsWith("52.5 s    +12.5 s  tests") && report.get(5).endsWith("0.7 s        new  "
                + "line-endings"), "wrong stage lines: " + report);
        require(RunHistory.report(List.of(FIRST), 10).get(2).contains("no earlier run"), "wrong single-run report");
        System.out.println("  run history self-test: passed");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
