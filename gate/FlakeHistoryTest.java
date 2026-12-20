import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Self-test for {@link FlakeHistory}. */
public final class FlakeHistoryTest {
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    private FlakeHistoryTest() { }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        Map<String, String> event = FlakeHistory.parse(event("2026-12-20T10:00:00Z", "finish", "m1",
                "\"result\":\"FAIL\",\"millis\":12,\"detail\":\"a \\\"b\\\" \\\\ c\\nd\\u0041\""));
        require(event.get("case").equals("m1") && event.get("millis").equals("12")
                && event.get("detail").equals("a \"b\" \\ c\ndA"), "wrong event: " + event);
        require(FlakeHistory.parse("not an event").isEmpty() && FlakeHistory.parse("{\"ts\" 1}").isEmpty(),
                "a foreign line was read as an event");
        List<String> lines = List.of(
                event("2026-12-19T10:00:00Z", "finish", "m1", fail("timed out")),
                event("2026-12-19T10:00:05Z", "attempt", "m1", "\"attempt\":2,\"result\":\"PASS\",\"detail\":\"\""),
                event("2026-12-19T10:00:06Z", "classified", "m1", classified("FLAKY", "FAIL,PASS")),
                event("2026-12-20T09:00:00Z", "classified", "m1", classified("PASS", "PASS")),
                event("2026-12-20T09:10:00Z", "attempt", "m2", "\"attempt\":3," + fail("differs")),
                event("2026-12-20T09:10:01Z", "classified", "m2", classified("FAIL", "FAIL,FAIL,FAIL")),
                event("2026-12-20T09:20:00Z", "classified", "m3", classified("PASS", "PASS")),
                event("2026-10-01T09:00:00Z", "classified", "m3", classified("FAIL", "FAIL")),
                "garbage");
        List<String> report = FlakeHistory.report(lines, 30, NOW);
        require(report.size() == 3 && report.get(0).endsWith("(last 30 days, 4 case runs)"),
                "wrong report: " + report);
        require(report.get(1).equals("  protocol m1: 2 runs, 1 flaky, 0 failed, last 2026-12-19T10:00:06Z: "
                + "timed out"), "wrong flaky line: " + report);
        require(report.get(2).equals("  protocol m2: 1 runs, 0 flaky, 1 failed, last 2026-12-20T09:10:01Z: "
                + "differs"), "wrong failed line: " + report);
        require(FlakeHistory.report(lines, 1, NOW).size() == 2, "the day window keeps older runs");
        require(FlakeHistory.report(List.of(), 30, NOW).get(1).equals("  none"), "wrong empty report");
        System.out.println("  flake history self-test: passed");
    }

    private static String event(String time, String event, String id, String rest) {
        return "{\"ts\":\"" + time + "\",\"run\":\"1-2\",\"suite\":\"protocol\",\"event\":\"" + event
                + "\",\"case\":\"" + id + "\"," + rest + "}";
    }

    private static String fail(String detail) {
        return "\"result\":\"FAIL\",\"millis\":9,\"detail\":\"" + detail + "\"";
    }

    private static String classified(String result, String attempts) {
        return "\"result\":\"" + result + "\",\"attempts\":\"" + attempts + "\"";
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
