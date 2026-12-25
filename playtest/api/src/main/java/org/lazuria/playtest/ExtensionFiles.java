package org.lazuria.playtest;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.CodeSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The files under {@code playtest/} beside the classes of an extension; another JAR may hold the same names. */
final class ExtensionFiles {
    private static final String FOLDER = "playtest/";
    private final CodeSource source;

    ExtensionFiles(PlaytestExtension extension) {
        source = extension.getClass().getProtectionDomain().getCodeSource();
    }

    /** The JAR or the folder of the extension, or null when it has none. */
    URL source() { return source == null ? null : source.getLocation(); }

    /** The names of one folder's files, such as {@code machines/pump.toml}, in order. */
    List<String> list(String folder, String extension) {
        List<String> names = new ArrayList<>();
        Path root = root();
        try {
            if (root == null) return names;
            if (Files.isDirectory(root)) {
                Path inside = root.resolve(FOLDER + folder);
                if (Files.isDirectory(inside)) try (Stream<Path> files = Files.list(inside)) {
                    for (Path file : files.collect(Collectors.toList())) names.add(folder + "/" + file.getFileName());
                }
            } else try (JarFile jar = new JarFile(root.toFile())) {
                for (JarEntry entry : Collections.list(jar.entries()))
                    if (entry.getName().matches(FOLDER + folder + "/[^/]+"))
                        names.add(entry.getName().substring(FOLDER.length()));
            }
        } catch (IOException error) { throw new UncheckedIOException("cannot read " + root, error); }
        names.removeIf(name -> !name.endsWith(extension));
        Collections.sort(names);
        return names;
    }

    /** Null when the extension has no such file. */
    List<String> lines(String name) {
        Path root = root();
        if (root == null) return null;
        try {
            if (Files.isDirectory(root)) {
                Path file = root.resolve(FOLDER + name);
                return Files.isRegularFile(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : null;
            }
            try (JarFile jar = new JarFile(root.toFile())) {
                JarEntry entry = jar.getJarEntry(FOLDER + name);
                if (entry == null) return null;
                try (InputStream in = jar.getInputStream(entry)) {
                    return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8)).lines()
                            .collect(Collectors.toList());
                }
            }
        } catch (IOException error) { throw new UncheckedIOException("cannot read " + name + " of " + root, error); }
    }

    private Path root() {
        try { return source() == null || !"file".equals(source().getProtocol()) ? null : Paths.get(source().toURI()); }
        catch (URISyntaxException invalid) { throw new IllegalStateException("cannot read " + source(), invalid); }
    }
}
