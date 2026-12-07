import java.io.IOException;
import java.io.PrintWriter;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Exclusive wall time per phase inside the root calls of one thread (the game thread), one record per closing
 * root: a server tick or a client frame. The agent injects enter and exit calls; this class only reads the clock,
 * the thread's allocated bytes and the collectors' counters, never game state. Bootstrap-loaded, so every class
 * loader sees it. With mark rules, each record also carries how many marks (game ticks, journey steps) the
 * owner thread had passed when it closed, so records can be tied to ticks.
 *
 * <p>It lives in the default package with a name ending in {@code Hooks}: the render launcher hands exactly such
 * classes to its parent, so game code instrumented there reaches this bootstrap copy too.
 */
public final class PhaseClockHooks {
    private static String[] names = {"other"};
    private static Path out;
    private static Thread owner;
    private static final int[] STACK = new int[256];
    private static int depth, rootDepth;
    private static long last, allocStart, gcCountStart, gcTimeStart;
    private static long[] current = new long[1];
    private static final List<long[]> RECORDS = new ArrayList<>();
    private static int[] matched = new int[1];
    private static boolean marking;
    private static long marks;
    private static int markRules;

    private PhaseClockHooks() {
    }

    /** Called once by the agent before any game class loads. */
    public static void configure(String[] phases, Path output) {
        names = phases;
        out = output;
        current = new long[phases.length];
        matched = new int[phases.length];
        Runtime.getRuntime().addShutdownHook(new Thread(PhaseClockHooks::write, "worldline-phaseclock"));
    }

    public static synchronized void matched(int phase) {
        matched[phase]++;
    }

    public static void useMarks() {
        marking = true;
    }

    public static synchronized void markMatched() {
        markRules++;
    }

    public static void mark() {
        Thread thread = Thread.currentThread();
        if (owner == null || thread == owner)
            marks++;
    }

    public static void rootEnter() {
        Thread thread = Thread.currentThread();
        if (owner == null)
            owner = thread;
        if (thread != owner)
            return;
        if (rootDepth++ == 0) {
            depth = 0;
            allocStart = allocated();
            gcCountStart = gcCount();
            gcTimeStart = gcTime();
            last = System.nanoTime(); // the counters' own cost stays out of the record
        } else {
            charge(System.nanoTime());
        }
    }

    public static void rootExit(boolean close) {
        if (Thread.currentThread() != owner || rootDepth == 0)
            return;
        charge(System.nanoTime());
        if (--rootDepth == 0) {
            depth = 0;
            if (close)
                close();
        }
    }

    public static void enter(int phase) {
        if (Thread.currentThread() != owner || rootDepth == 0)
            return;
        long now = System.nanoTime();
        charge(now);
        if (depth < STACK.length)
            STACK[depth] = phase;
        depth++;
        last = now;
    }

    public static void exit(int phase) {
        if (Thread.currentThread() != owner || rootDepth == 0 || depth == 0)
            return;
        charge(System.nanoTime());
        // An exception may have skipped inner exits: unwind to this phase.
        while (depth > 0 && STACK[Math.min(depth, STACK.length) - 1] != phase)
            depth--;
        if (depth > 0)
            depth--;
    }

    private static void charge(long now) {
        int top = depth == 0 ? 0 : STACK[Math.min(depth, STACK.length) - 1];
        current[top] += now - last;
        last = now;
    }

    private static void close() {
        long[] record = new long[current.length + (marking ? 4 : 3)];
        record[0] = allocated() - allocStart;
        record[1] = gcCount() - gcCountStart;
        record[2] = gcTime() - gcTimeStart;
        System.arraycopy(current, 0, record, 3, current.length);
        if (marking)
            record[record.length - 1] = marks;
        RECORDS.add(record);
        current = new long[current.length];
    }

    private static long allocated() {
        return ((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean())
                .getCurrentThreadAllocatedBytes();
    }

    private static long gcCount() {
        long sum = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans())
            sum += Math.max(0, bean.getCollectionCount());
        return sum;
    }

    private static long gcTime() {
        long sum = 0;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans())
            sum += Math.max(0, bean.getCollectionTime());
        return sum;
    }

    private static synchronized void write() {
        if (out == null)
            return;
        try (PrintWriter writer = new PrintWriter(Files.newBufferedWriter(out))) {
            writer.println("phaseclock-out 1");
            writer.println("phases " + String.join(" ", names));
            for (int index = 0; index < names.length; index++)
                writer.println("matched " + names[index] + " " + matched[index]);
            if (marking)
                writer.println("marked " + markRules);
            for (long[] record : RECORDS) {
                StringBuilder line = new StringBuilder("r");
                for (long value : record)
                    line.append(' ').append(value);
                writer.println(line);
            }
        } catch (IOException error) {
            System.err.println("phaseclock: " + error);
        }
    }
}
