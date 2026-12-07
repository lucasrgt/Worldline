import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.GL11;

/**
 * The Mesa journey driver's per-frame render health probe: glGetError after each frame and the matrix and attrib
 * stack depths before and after it, plus the exceptions a frame threw, written as `renderhealth-out 1` (phase
 * `frame`). It reads GL state only, outside the timed part of the frame.
 */
final class RenderHealthFrame {
    private static final int[] STACKS = {0x0BA3, 0x0BA4, 0x0BA5, 0x0BB0};
    private final int[] before = new int[STACKS.length];
    private final StringBuilder frames = new StringBuilder();
    private final Map<String, long[]> counts = new LinkedHashMap<>();
    private final Map<String, List<String>> traces = new LinkedHashMap<>();
    private int written;

    void before() {
        read(before);
    }

    void after(int tick) {
        int errors = 0;
        for (int code = GL11.glGetError(); code != GL11.GL_NO_ERROR && errors < 8; code = GL11.glGetError()) {
            bump("e frame - " + code, tick);
            errors++;
        }
        int[] after = new int[STACKS.length];
        read(after);
        frames.append("f ").append(tick);
        for (int value : before)
            frames.append(' ').append(value);
        for (int value : after)
            frames.append(' ').append(value);
        frames.append(' ').append(errors).append(" 0\n");
        written++;
    }

    void thrown(int tick, Throwable error) {
        StackTraceElement[] stack = error.getStackTrace();
        String key = "x frame " + error.getClass().getName() + " " + (stack.length == 0 ? "-" : stack[0]);
        bump(key, tick);
        if (!traces.containsKey(key)) {
            List<String> lines = new ArrayList<>();
            lines.add("m " + String.valueOf(error.getMessage()).replace('\n', ' '));
            for (int i = 0; i < Math.min(8, stack.length); i++)
                lines.add("at " + stack[i]);
            traces.put(key, lines);
        }
    }

    /** True when no frame raised a GL error or threw. */
    boolean clean() {
        return counts.isEmpty();
    }

    String summary() {
        return counts.keySet().toString();
    }

    void write(Path file) throws IOException {
        StringBuilder out = new StringBuilder("renderhealth-out 1\nphases other frame\n");
        out.append("stacks modelview projection texture attrib\ngl ok\n").append(frames);
        for (Map.Entry<String, long[]> row : counts.entrySet()) {
            out.append("c ").append(row.getValue()[0]).append(' ').append(row.getValue()[1]).append(' ')
                .append(row.getKey()).append('\n');
            for (String line : traces.getOrDefault(row.getKey(), new ArrayList<String>()))
                out.append("  ").append(line).append('\n');
        }
        out.append("frames ").append(written).append('\n');
        Files.write(file, out.toString().getBytes(StandardCharsets.UTF_8));
    }

    private void bump(String key, int tick) {
        long[] row = counts.get(key);
        if (row == null)
            counts.put(key, new long[] {1, tick});
        else
            row[0]++;
    }

    private static void read(int[] into) {
        for (int i = 0; i < STACKS.length; i++)
            into[i] = GL11.glGetInteger(STACKS[i]);
    }
}
