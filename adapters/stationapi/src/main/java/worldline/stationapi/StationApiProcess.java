package worldline.stationapi;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Captured headless child process with bounded output waits and complete tree cleanup. */
final class StationApiProcess implements AutoCloseable {
    private static final Path MESA_EGL_ICD =
            Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");
    private final Process process;
    private final Path log;

    private StationApiProcess(Process process, Path log) { this.process = process; this.log = log; }

    static StationApiProcess start(Path directory, Path log, List<String> command)
            throws IOException {
        Files.createDirectories(directory); Files.createDirectories(log.getParent());
        ProcessBuilder builder = new ProcessBuilder(command).directory(directory.toFile())
                .redirectErrorStream(true).redirectOutput(log.toFile());
        configureHeadlessEnv(builder.environment());
        return new StationApiProcess(builder.start(), log);
    }

    private static void configureHeadlessEnv(Map<String, String> env) {
        env.remove("DISPLAY");
        env.remove("WAYLAND_DISPLAY");
        env.remove("XAUTHORITY");
        env.put("JAVA_HOME", System.getProperty("java.home"));
        env.put("GRADLE_OPTS", "-Xmx1g");
        env.put("LIBGL_ALWAYS_SOFTWARE", "1");
        env.put("GALLIUM_DRIVER", "llvmpipe");
        env.put("LP_NUM_THREADS", "1");
        env.put("EGL_LOG_LEVEL", "fatal");
        if (Files.isRegularFile(MESA_EGL_ICD)) {
            env.put("__EGL_VENDOR_LIBRARY_FILENAMES", MESA_EGL_ICD.toString());
        }
    }

    void awaitText(String marker, int seconds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            String text = text();
            if (text.contains(marker)) return;
            if (text.contains("Stopping!") || text.contains("BUILD FAILED"))
                throw new IllegalStateException("process failed before " + marker + "\n" + tail(text));
            if (!process.isAlive()) throw new IllegalStateException(
                    "process exited " + process.exitValue() + " before " + marker + "\n" + tail(text));
            Thread.sleep(100L);
        }
        throw new IllegalStateException("process timed out before " + marker + "\n" + tail(text()));
    }

    void requireAlive() throws IOException {
        String output = text();
        if (!process.isAlive() || output.contains("Stopping!") || output.contains("BUILD FAILED"))
            throw new IllegalStateException(
                    "StationAPI client terminated before control connection\n" + tail(output));
    }

    void write(String line) throws IOException {
        Writer writer = new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8);
        writer.write(line); writer.write('\n'); writer.flush();
    }

    void awaitExit(int seconds, String label) throws Exception {
        if (!process.waitFor(seconds, TimeUnit.SECONDS)) {
            destroy(); throw new IllegalStateException(label + " did not stop\n" + tail(text()));
        }
        if (process.exitValue() != 0) throw new IllegalStateException(
                label + " exited " + process.exitValue() + "\n" + tail(text()));
    }

    String text() throws IOException {
        return Files.isRegularFile(log)
                ? new String(Files.readAllBytes(log), StandardCharsets.UTF_8) : "";
    }

    void destroy() {
        process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
                .forEach(handle -> { handle.destroyForcibly(); try { handle.onExit().get(10,
                        TimeUnit.SECONDS); } catch (Exception ignored) { /* best effort after force */ } });
        if (process.isAlive()) process.destroyForcibly();
        try { process.onExit().get(10, TimeUnit.SECONDS); }
        catch (Exception ignored) { /* caller still owns the authoritative failure */ }
    }

    private static String tail(String text) {
        String[] lines = text.split("\\R", -1); int start = Math.max(0, lines.length - 40);
        return String.join("\n", java.util.Arrays.copyOfRange(lines, start, lines.length));
    }

    @Override public void close() { destroy(); }
}
