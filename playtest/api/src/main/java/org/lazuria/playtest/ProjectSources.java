package org.lazuria.playtest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/** The folder of a project's fixture and environment files, {@code src/playtest} unless the runner names one. */
public final class ProjectSources {
    private static final Path DEFAULT = Paths.get("src", "playtest");
    private static final ThreadLocal<Path> FOLDER = new ThreadLocal<>();

    private ProjectSources() {}

    /** For the tests that this thread runs until {@link #clear}. */
    public static void install(Path folder) {
        if (folder == null) throw new NullPointerException("folder");
        FOLDER.set(folder);
    }

    public static void clear() { FOLDER.remove(); }

    static Path folder() { return FOLDER.get() == null ? DEFAULT : FOLDER.get(); }

    /** A path as a message names it: from {@code src/playtest} on, wherever the project is. */
    static String shown(Path path) {
        Path relative = folder().relativize(path);
        return (folder().endsWith(DEFAULT) ? DEFAULT.resolve(relative) : path).toString().replace('\\', '/');
    }

    static List<String> lines(Path file) {
        try { return Files.readAllLines(file, StandardCharsets.UTF_8); }
        catch (IOException error) { throw new UncheckedIOException("cannot read " + shown(file), error); }
    }

    static List<String> lines(URL file) {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(file.openStream(), StandardCharsets.UTF_8))) {
            List<String> lines = new ArrayList<>();
            for (String line = in.readLine(); line != null; line = in.readLine()) lines.add(line);
            return lines;
        } catch (IOException error) { throw new UncheckedIOException("cannot read " + file, error); }
    }
}
