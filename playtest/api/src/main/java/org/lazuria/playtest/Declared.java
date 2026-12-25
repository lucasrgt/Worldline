package org.lazuria.playtest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.List;
import java.util.function.BiFunction;

/** The environments or fixtures of one spec by name, and those of the project's files. */
final class Declared<T> {
    private final String kind, extension;
    private final BiFunction<String, List<String>, T> reader;
    private final Map<String, T> named = new HashMap<>();

    Declared(String kind, String extension, BiFunction<String, List<String>, T> reader) {
        this.kind = kind; this.extension = extension; this.reader = reader;
    }

    static Declared<Environment> environments() {
        return new Declared<>("environment", ".toml", EnvironmentFile::parse);
    }

    static Declared<Fixture> fixtures() { return new Declared<>("fixture", ".fixture", FixtureFile::parse); }

    void add(String name, T value) {
        if (value == null) throw new NullPointerException(kind);
        if (named.putIfAbsent(checked(name), value) != null) throw twice(name);
    }

    /** A name to look up, which may be one of an extension: {@code examplemod:reactor_room}. */
    String wanted(String name) {
        if (name != null) checked(name.replaceFirst("^[A-Za-z0-9._-]+:", ""));
        else checked(null);
        return name;
    }

    String checked(String name) {
        if (name == null || !name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))
            throw new IllegalArgumentException("invalid " + kind + " name: " + name);
        return name;
    }

    /** Looked up when the test runs: files may have changed since the spec was collected. */
    T find(String name) {
        int colon = name.indexOf(':');
        if (colon > 0) {
            String inside = kind + "s/" + name.substring(colon + 1) + extension;
            List<String> lines = Registry.active().lines(name.substring(0, colon), inside);
            if (lines == null) throw new IllegalStateException(kind + " " + name + " not found: the extension has no "
                    + "playtest/" + inside);
            return reader.apply(name.substring(0, colon) + ":" + inside, lines);
        }
        T value = named.get(name);
        Path folder = ProjectSources.folder().resolve(kind + "s"), file = folder.resolve(name + extension);
        boolean written = Files.isRegularFile(file);
        if (value != null && written) throw twice(name);
        if (value != null) return value;
        if (!written) throw new IllegalStateException(kind + " " + name + " not found in "
                + ProjectSources.shown(folder));
        return reader.apply(kind.equals("fixture") ? file.getFileName().toString() : ProjectSources.shown(file),
                ProjectSources.lines(file));
    }

    private IllegalStateException twice(String name) {
        return new IllegalStateException(kind + " " + name + " is declared twice");
    }
}
