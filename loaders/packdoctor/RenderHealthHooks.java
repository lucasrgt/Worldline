import java.io.IOException;
import java.io.PrintWriter;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The render health probe's runtime: reads glGetError and the matrix and attrib stack depths at the frame
 * roots, the phase brackets and (deep) the mod hook sites the agent marks, on the render thread only. It never
 * pushes, pops or sets GL state; glGetError clears the error flag it reads, so the game's own GL error check
 * sees nothing after a probe read. Bootstrap-loaded and named like the render launcher's hooks, so every class
 * loader sees it; GL is reached through the loader of the first frame root's class.
 */
public final class RenderHealthHooks {
    /** GL_MODELVIEW_STACK_DEPTH, GL_PROJECTION_STACK_DEPTH, GL_TEXTURE_STACK_DEPTH, GL_ATTRIB_STACK_DEPTH. */
    private static final int[] STACKS = {0x0BA3, 0x0BA4, 0x0BA5, 0x0BB0};
    private static final String[] STACK_NAMES = {"modelview", "projection", "texture", "attrib"};
    private static final int CAP = 256, TOP = 8;
    private static String[] phases = {"other"};
    private static Path out;
    private static int limit;
    private static final List<String> SITES = new ArrayList<>();
    private static ClassLoader glLoader;
    private static Method getError, getInteger, getIntegerv;
    private static IntBuffer scratch;
    private static boolean ready, failed;
    private static Thread owner;
    private static int rootDepth, depth, frames, frameErrors, frameUneven;
    private static final int[] LABEL = new int[CAP];
    private static final int[][] ENTRY = new int[CAP][STACKS.length];
    private static final int[] start = new int[STACKS.length], now = new int[STACKS.length];
    private static int[] lastEnd;
    private static Throwable lastEscaped;
    private static final StringBuilder FRAMES = new StringBuilder();
    private static final Map<String, long[]> COUNTS = new LinkedHashMap<>();
    private static final Map<String, List<String>> TRACES = new LinkedHashMap<>();
    private static String firstSite;

    private RenderHealthHooks() {
    }

    /** Called once by the agent before any game class loads. */
    public static void configure(String[] phaseNames, Path output, int frameLimit) {
        phases = phaseNames;
        matched = new int[phaseNames.length];
        out = output;
        limit = frameLimit;
        Runtime.getRuntime().addShutdownHook(new Thread(RenderHealthHooks::write, "worldline-renderhealth"));
    }

    public static synchronized int site(String label) {
        SITES.add(label);
        return SITES.size() - 1;
    }

    private static int[] matched = new int[1];

    /** The agent matched one more method or call site of PHASE's rules (phase 0: a frame root). */
    public static synchronized void matched(int phase) {
        matched[phase]++;
    }

    public static synchronized void useLoader(ClassLoader loader) {
        if (glLoader == null)
            glLoader = loader;
    }

    private static boolean mine() {
        return Thread.currentThread() == owner && (limit <= 0 || frames < limit) && gl();
    }

    public static void rootEnter() {
        if (owner == null)
            owner = Thread.currentThread();
        if (!mine() || rootDepth++ > 0)
            return;
        depth = 0;
        frameErrors = 0;
        frameUneven = 0;
        errors("outside", -1);
        read(start);
        if (lastEnd != null)
            uneven("p outside", lastEnd, start);
    }

    public static void rootExit() {
        if (!mine() || rootDepth == 0 || --rootDepth > 0)
            return;
        errors(phaseOnTop(), siteOnTop());
        read(now);
        StringBuilder line = new StringBuilder("f ").append(frames);
        for (int value : start)
            line.append(' ').append(value);
        for (int value : now)
            line.append(' ').append(value);
        line.append(' ').append(frameErrors).append(' ').append(frameUneven).append('\n');
        synchronized (RenderHealthHooks.class) {
            FRAMES.append(line);
        }
        lastEnd = now.clone();
        if (++frames % 100 == 0 || frames == limit)
            write();
    }

    /** An exception left a frame root: record it once, then close the root it left. */
    public static void escaped(Throwable error) {
        if (Thread.currentThread() != owner || rootDepth == 0)
            return;
        if (error != lastEscaped)
            thrown("escaped", error);
        lastEscaped = error;
        rootExit();
    }

    /** A catch block inside a frame received ERROR (deep mode). */
    public static void caught(Throwable error) {
        if (rootDepth > 0 && mine() && error != lastEscaped)
            thrown("caught", error);
    }

    public static void enter(int phase) {
        if (rootDepth > 0 && mine())
            push(phase);
    }

    public static void exit(int phase) {
        if (rootDepth > 0 && mine())
            pop(phase, "p " + phases[phase]);
    }

    public static void siteEnter(int site) {
        if (mine())
            push(-site - 1);
    }

    public static void siteExit(int site) {
        if (mine())
            pop(-site - 1, "s " + site);
    }

    private static void push(int label) {
        errors(phaseOnTop(), siteOnTop());
        if (depth < CAP) {
            LABEL[depth] = label;
            read(ENTRY[depth]);
        }
        depth++;
    }

    private static void pop(int label, String key) {
        if (depth == 0)
            return;
        errors(phaseOnTop(), siteOnTop());
        while (depth > 0 && LABEL[Math.min(depth, CAP) - 1] != label)
            depth--; // an exception skipped inner exits
        if (depth == 0)
            return;
        depth--;
        if (depth >= CAP)
            return;
        read(now);
        if (uneven(key, ENTRY[depth], now) && label < 0 && firstSite == null)
            firstSite = frames + " " + (-label - 1) + " " + delta(ENTRY[depth], now);
    }

    private static boolean uneven(String key, int[] before, int[] after) {
        boolean found = false;
        for (int i = 0; i < STACKS.length; i++) {
            if (before[i] != after[i]) {
                bump(key + " " + STACK_NAMES[i] + " " + (after[i] - before[i]));
                found = true;
            }
        }
        if (found)
            frameUneven++;
        return found;
    }

    private static String delta(int[] before, int[] after) {
        for (int i = 0; i < STACKS.length; i++)
            if (before[i] != after[i])
                return STACK_NAMES[i] + " " + (after[i] - before[i]);
        return "none 0";
    }

    private static String phaseOnTop() {
        for (int i = Math.min(depth, CAP) - 1; i >= 0; i--)
            if (LABEL[i] >= 0)
                return phases[LABEL[i]];
        return phases[0];
    }

    private static int siteOnTop() {
        int top = Math.min(depth, CAP) - 1;
        return top >= 0 && LABEL[top] < 0 ? -LABEL[top] - 1 : -1;
    }

    private static void errors(String phase, int site) {
        for (int i = 0; i < 8; i++) { // one read clears one flag; drivers may hold several
            int code = call(getError);
            if (code == 0)
                return;
            bump("e " + phase + " " + (site < 0 ? "-" : String.valueOf(site)) + " " + code);
            frameErrors++;
        }
    }

    private static synchronized void bump(String key) {
        long[] row = COUNTS.get(key);
        if (row == null)
            COUNTS.put(key, new long[] {1, frames});
        else
            row[0]++;
    }

    private static synchronized void thrown(String where, Throwable error) {
        StackTraceElement[] stack = error.getStackTrace();
        String top = stack.length == 0 ? "-" : stack[0].toString();
        String key = "x " + where + " " + error.getClass().getName() + " " + top;
        bump(key);
        if (!TRACES.containsKey(key)) {
            List<String> lines = new ArrayList<>();
            lines.add("m " + String.valueOf(error.getMessage()).replace('\n', ' '));
            for (int i = 0; i < Math.min(TOP, stack.length); i++)
                lines.add("at " + stack[i]);
            TRACES.put(key, lines);
        }
    }

    private static void read(int[] into) {
        for (int i = 0; i < STACKS.length; i++)
            into[i] = integer(STACKS[i]);
    }

    private static int integer(int name) {
        if (getInteger != null)
            return call(getInteger, name);
        scratch.clear();
        try {
            getIntegerv.invoke(null, name, scratch);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
        return scratch.get(0);
    }

    private static int call(Method method, Object... args) {
        try {
            return (Integer) method.invoke(null, args);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static boolean gl() {
        if (ready || failed)
            return ready;
        try {
            Class<?> gl11 = Class.forName("org.lwjgl.opengl.GL11", true, glLoader);
            getError = gl11.getMethod("glGetError");
            try {
                getInteger = gl11.getMethod("glGetInteger", int.class);
            } catch (NoSuchMethodException old) {
                getIntegerv = gl11.getMethod("glGetInteger", int.class, IntBuffer.class);
                scratch = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asIntBuffer();
            }
            ready = true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            failed = true;
            System.err.println("renderhealth: no GL11 through " + glLoader + ": " + error);
        }
        return ready;
    }

    private static synchronized void write() {
        if (out == null)
            return;
        try (PrintWriter writer = new PrintWriter(Files.newBufferedWriter(out))) {
            writer.println("renderhealth-out 1");
            writer.println("phases " + String.join(" ", phases));
            writer.println("stacks " + String.join(" ", STACK_NAMES));
            writer.println("gl " + (ready ? "ok" : failed ? "missing" : "unused"));
            for (int i = 0; i < phases.length; i++)
                writer.println("matched " + phases[i] + " " + matched[i]);
            for (int i = 0; i < SITES.size(); i++)
                writer.println("site " + i + " " + SITES.get(i));
            writer.print(FRAMES);
            for (Map.Entry<String, long[]> row : COUNTS.entrySet()) {
                writer.println("c " + row.getValue()[0] + " " + row.getValue()[1] + " " + row.getKey());
                for (String line : TRACES.getOrDefault(row.getKey(), new ArrayList<String>()))
                    writer.println("  " + line);
            }
            if (firstSite != null)
                writer.println("first-site " + firstSite);
            writer.println("frames " + frames);
        } catch (IOException error) {
            System.err.println("renderhealth: " + error);
        }
    }
}
