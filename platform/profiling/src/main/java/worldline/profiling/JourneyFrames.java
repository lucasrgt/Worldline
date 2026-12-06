package worldline.profiling;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * Frame times of one or more runs of a {@link CameraJourney}, split by journey phase. Each phase reports the
 * frame count, mean, p50, p99 and worst frame, the same per render phase, and its hitches: frames slower than
 * twice the phase's p50 (and at least {@link #FLOOR_MS}). Each transition reports the worst of the first frames
 * after the phase change against the steady p50 that follows, and the render phase that spiked most in that
 * frame. Input is `journey-frames 1` text:
 *
 * <pre>
 * render NAME...                 render phase names (optional)
 * f TICK TOTAL_NS [PHASE_NS...]  one frame at journey tick TICK; frames of several runs may share a tick
 * </pre>
 */
public final class JourneyFrames {
    public static final double FLOOR_MS = 1D;
    private final List<String> render;
    private final List<long[]> frames;

    private JourneyFrames(List<String> render, List<long[]> frames) {
        this.render = render;
        this.frames = frames;
    }

    public static JourneyFrames parse(String text) {
        String[] lines = text.split("\n");
        if (lines.length == 0 || !lines[0].trim().equals("journey-frames 1"))
            throw new IllegalArgumentException("not a journey-frames 1 file");
        List<String> render = new ArrayList<String>();
        List<long[]> frames = new ArrayList<long[]>();
        for (int index = 1; index < lines.length; index++) {
            String[] cells = lines[index].trim().split(" +");
            if (cells[0].isEmpty())
                continue;
            if (cells[0].equals("render")) {
                render = Arrays.asList(cells).subList(1, cells.length);
            } else if (cells[0].equals("f")) {
                if (cells.length != 3 + render.size())
                    throw new IllegalArgumentException("line " + (index + 1) + ": frame width does not match");
                long[] row = new long[cells.length - 1];
                for (int cell = 1; cell < cells.length; cell++)
                    row[cell - 1] = Long.parseLong(cells[cell]);
                frames.add(row);
            } else {
                throw new IllegalArgumentException("line " + (index + 1) + ": unknown line " + cells[0]);
            }
        }
        return new JourneyFrames(render, frames);
    }

    /** The analysis as JSON: `phases`, `transitions` and `series` (median frame ms per tick). */
    public String json(CameraJourney journey) {
        int phaseTicks = journey.phaseTicks();
        int window = Math.max(1, phaseTicks / 8);
        StringBuilder out = new StringBuilder("{\"phaseTicks\":").append(phaseTicks).append(",\"window\":")
                .append(window).append(",\"phases\":[");
        StringBuilder transitions = new StringBuilder();
        for (int phase = 0; phase < CameraJourney.PHASES.size(); phase++) {
            List<long[]> all = between(phase * phaseTicks, (phase + 1) * phaseTicks);
            List<long[]> head = between(phase * phaseTicks, phase * phaseTicks + window);
            List<long[]> steady = between(phase * phaseTicks + window, (phase + 1) * phaseTicks);
            double p50 = percentile(totals(all), 50);
            double limit = Math.max(FLOOR_MS, 2D * p50);
            out.append(phase == 0 ? "" : ",").append("{\"name\":\"").append(CameraJourney.PHASES.get(phase))
                    .append("\",").append(stats(totals(all))).append(",\"hitches\":").append(over(all, limit))
                    .append(",\"render\":{");
            for (int r = 0; r < render.size(); r++)
                out.append(r == 0 ? "" : ",").append('"').append(render.get(r)).append("\":{")
                        .append(stats(column(all, r))).append('}');
            out.append("}}");
            if (phase > 0 && !head.isEmpty())
                transition(transitions, phase, head, steady.isEmpty() ? all : steady);
        }
        out.append("],\"transitions\":[").append(transitions).append("],\"series\":[");
        TreeMap<Long, List<Double>> byTick = new TreeMap<Long, List<Double>>();
        for (long[] frame : frames)
            if (frame[0] >= 0 && frame[0] < journey.ticks())
                byTick.computeIfAbsent(frame[0], k -> new ArrayList<Double>()).add(frame[1] / 1e6);
        boolean first = true;
        for (java.util.Map.Entry<Long, List<Double>> entry : byTick.entrySet()) {
            out.append(first ? "" : ",").append('[').append(entry.getKey()).append(',')
                    .append(num(percentile(entry.getValue(), 50))).append(']');
            first = false;
        }
        return out.append("]}").toString();
    }

    private void transition(StringBuilder out, int phase, List<long[]> head, List<long[]> steady) {
        long[] worst = head.get(0);
        for (long[] frame : head)
            if (frame[1] > worst[1])
                worst = frame;
        double base = percentile(totals(steady), 50);
        double limit = Math.max(FLOOR_MS, 2D * base);
        String cause = "-";
        double rise = 0D;
        for (int r = 0; r < render.size(); r++) {
            double delta = worst[2 + r] / 1e6 - percentile(column(steady, r), 50);
            if (delta > rise) {
                rise = delta;
                cause = render.get(r);
            }
        }
        out.append(out.length() == 0 ? "" : ",").append("{\"from\":\"").append(CameraJourney.PHASES.get(phase - 1))
                .append("\",\"to\":\"").append(CameraJourney.PHASES.get(phase)).append("\",\"tick\":")
                .append(worst[0]).append(",\"worstMs\":").append(num(worst[1] / 1e6)).append(",\"steadyP50Ms\":")
                .append(num(base)).append(",\"ratio\":").append(num(base > 0 ? worst[1] / 1e6 / base : 0D))
                .append(",\"hitches\":").append(over(head, limit)).append(",\"cause\":\"").append(cause)
                .append("\",\"causeMs\":").append(num(rise)).append('}');
    }

    private List<long[]> between(long from, long to) {
        List<long[]> out = new ArrayList<long[]>();
        for (long[] frame : frames)
            if (frame[0] >= from && frame[0] < to)
                out.add(frame);
        return out;
    }

    private static List<Double> totals(List<long[]> rows) {
        return column(rows, -1);
    }

    private static List<Double> column(List<long[]> rows, int renderIndex) {
        List<Double> out = new ArrayList<Double>();
        for (long[] row : rows)
            out.add(row[2 + renderIndex] / 1e6);
        return out;
    }

    private static int over(List<long[]> rows, double limitMs) {
        int count = 0;
        for (long[] row : rows)
            if (row[1] / 1e6 > limitMs)
                count++;
        return count;
    }

    private static String stats(List<Double> values) {
        double sum = 0D, max = 0D;
        for (double value : values) {
            sum += value;
            max = Math.max(max, value);
        }
        return "\"frames\":" + values.size() + ",\"meanMs\":" + num(values.isEmpty() ? 0D : sum / values.size())
                + ",\"p50Ms\":" + num(percentile(values, 50)) + ",\"p99Ms\":" + num(percentile(values, 99))
                + ",\"maxMs\":" + num(max);
    }

    /** Nearest-rank percentile; 0 for no values. */
    static double percentile(List<Double> values, int pct) {
        if (values.isEmpty())
            return 0D;
        List<Double> sorted = new ArrayList<Double>(values);
        Collections.sort(sorted);
        int rank = (int) Math.ceil(pct / 100D * sorted.size());
        return sorted.get(Math.max(0, Math.min(sorted.size() - 1, rank - 1)));
    }

    private static String num(double value) {
        return String.format(Locale.ROOT, "%.4f", value);
    }
}
