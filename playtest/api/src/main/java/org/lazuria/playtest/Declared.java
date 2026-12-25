package org.lazuria.playtest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** The environments or fixtures of one spec by name, and those of the project's files. */
final class Declared<T> {
    private final String kind, extension;
    private final Function<Path, T> reader;
    private final Map<String, T> named = new HashMap<>();

    Declared(String kind, String extension, Function<Path, T> reader) {
        this.kind = kind; this.extension = extension; this.reader = reader;
    }

    static Declared<Environment> environments() {
        return new Declared<>("environment", ".toml", EnvironmentFile::read);
    }

    static Declared<Fixture> fixtures() { return new Declared<>("fixture", ".fixture", FixtureFile::read); }

    void add(String name, T value) {
        if (value == null) throw new NullPointerException(kind);
        if (named.putIfAbsent(checked(name), value) != null) throw twice(name);
    }

    String checked(String name) {
        if (name == null || !name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))
            throw new IllegalArgumentException("invalid " + kind + " name: " + name);
        return name;
    }

    /** Looked up when the test runs: files may have changed since the spec was collected. */
    T find(String name) {
        T value = named.get(name);
        Path folder = ProjectSources.folder().resolve(kind + "s"), file = folder.resolve(name + extension);
        boolean written = Files.isRegularFile(file);
        if (value != null && written) throw twice(name);
        if (value != null) return value;
        if (!written) throw new IllegalStateException(kind + " " + name + " not found in "
                + ProjectSources.shown(folder));
        return reader.apply(file);
    }

    private IllegalStateException twice(String name) {
        return new IllegalStateException(kind + " " + name + " is declared twice");
    }
}
