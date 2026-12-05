import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedStackTrace;
import jdk.jfr.consumer.RecordingFile;

/**
 * Folds one JFR recording into the `jfr-digest 1` text the optimization lab reads:
 *
 * <pre>
 * duration-ms N
 * s COUNT THREAD STACK          execution samples, STACK root first, frames joined by '|'
 * a BYTES THREAD CLASS STACK    allocation samples (weight in bytes) by allocated class and stack
 * g NAME PAUSE_MS               one garbage collection
 * </pre>
 *
 * A frame is CLASS.METHOD:DESCRIPTOR. Usage: java -Xmx1g JfrDigest.java RECORDING.jfr OUT.txt
 */
public final class JfrDigest {
    private JfrDigest() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2)
            throw new IllegalArgumentException("usage: JfrDigest RECORDING.jfr OUT.txt");
        Map<String, Long> samples = new TreeMap<>(), allocations = new TreeMap<>();
        StringBuilder collections = new StringBuilder();
        Instant first = null, last = null;
        for (RecordedEvent event : RecordingFile.readAllEvents(Path.of(args[0]))) {
            Instant at = event.getStartTime();
            first = first == null || at.isBefore(first) ? at : first;
            last = last == null || at.isAfter(last) ? at : last;
            String type = event.getEventType().getName();
            switch (type) {
                case "jdk.ExecutionSample" -> samples.merge(thread(event, "sampledThread") + " "
                        + stack(event.getStackTrace()), 1L, Long::sum);
                case "jdk.ObjectAllocationSample" -> allocations.merge(thread(event, "eventThread") + " "
                        + token(event.getClass("objectClass").getName()) + " " + stack(event.getStackTrace()),
                        event.getLong("weight"), Long::sum);
                case "jdk.GarbageCollection" -> collections.append("g ").append(token(event.getString("name")))
                        .append(' ').append(event.getDuration("sumOfPauses").toNanos() / 1e6).append('\n');
                default -> {
                }
            }
        }
        long millis = first == null ? 0 : Duration.between(first, last).toMillis();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(args[1])))) {
            out.println("jfr-digest 1");
            out.println("duration-ms " + millis);
            samples.forEach((key, count) -> out.println("s " + count + " " + key));
            allocations.forEach((key, bytes) -> out.println("a " + bytes + " " + key));
            out.print(collections);
        }
    }

    private static String thread(RecordedEvent event, String field) {
        var thread = event.getThread(field);
        return token(thread == null ? "-" : thread.getJavaName());
    }

    private static String token(String text) {
        return text == null || text.isEmpty() ? "-" : text.replaceAll("[\\s|]+", "_");
    }

    private static String stack(RecordedStackTrace trace) {
        if (trace == null)
            return "-";
        List<RecordedFrame> frames = trace.getFrames();
        StringBuilder out = new StringBuilder();
        for (int index = frames.size() - 1; index >= 0; index--) {
            var method = frames.get(index).getMethod();
            if (out.length() > 0)
                out.append('|');
            out.append(token(method.getType().getName())).append('.').append(token(method.getName()))
                    .append(':').append(token(method.getDescriptor()));
        }
        return out.length() == 0 ? "-" : out.toString();
    }
}
