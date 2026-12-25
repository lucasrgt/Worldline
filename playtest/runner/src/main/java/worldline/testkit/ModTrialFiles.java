package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;
import worldline.testmodel.ScenarioHexDigest;

/** The files one run of the official game with mods reads from its own folder. */
final class ModTrialFiles {
    /** Seeds what a mod draws, because the script of a vanilla case names no seed for it. */
    private static final String MOD_SEED = "17320111300";

    private ModTrialFiles() {
    }

    /** Writes what the driver reads: the loader's binding, with the configuration added, and the archives. */
    static void write(Path root, ModTrialSide side, Path pin, InstalledMods mods, Path directory,
            List<Path> archives) throws IOException {
        List<String> lines = new ArrayList<String>(Files.readAllLines(pin, StandardCharsets.UTF_8));
        if (mods.config() != null && !archives.isEmpty()) {
            Path merged = Files.createDirectories(directory.resolve("config"));
            configure(root, pin, mods.config(), merged);
            lines.removeIf(line -> line.startsWith("mod.config.dir=") || line.startsWith("mod.config.sha256="));
            lines.add("mod.config.dir=" + merged);
            lines.add("mod.config.sha256=" + ScenarioHexDigest.sha256(configuration(merged)));
        }
        if (mods.loader().startsWith("lazuli-loader") && !archives.isEmpty()) {
            lines.add("loader.derived=.lazuli/classpath"); // where it writes the mods it translated
        }
        if (!archives.isEmpty() && lines.stream().noneMatch(line -> line.startsWith("loader.mod-seed="))) {
            lines.add("loader.mod-seed=" + MOD_SEED);
        }
        Path target = directory.resolve("variants/b1.7.3").resolve(mods.loader()).resolve(side.folder);
        Files.createDirectories(target);
        Files.write(target.resolve("PIN"), lines, StandardCharsets.UTF_8);
        List<String> rows = new ArrayList<String>(List.of("count=" + archives.size()));
        Path copies = Files.createDirectories(directory.resolve("archives"));
        for (int index = 0; index < archives.size(); index++) {
            Path archive = archives.get(index);
            Path copy = Files.copy(archive, copies.resolve(name(archive))); // fails for two mods of one name
            rows.add(index + ".id=playtest-mod-" + (index + 1));
            rows.add(index + ".sha256=" + sha256(copy));
            rows.add(index + ".path=" + copy);
            rows.add(index + ".overlay=" + InstalledMods.replacesGame(archive, root.resolve(side.jar())));
        }
        Files.write(directory.resolve("archives.properties"), rows, StandardCharsets.UTF_8);
        if (!archives.isEmpty()) {
            Files.writeString(directory.resolve("jvm.options"), ModLoadProof.OPTION + "\n", StandardCharsets.UTF_8);
        }
    }

    /** Copies the configuration of the loader into {@code target}, and over it {@code own} when there is one. */
    static void configure(Path root, Path pin, Path own, Path target) throws IOException {
        for (String line : Files.readAllLines(pin, StandardCharsets.UTF_8)) {
            if (line.startsWith("mod.config.dir=") && !line.endsWith("=-")) {
                copy(root.resolve(line.substring("mod.config.dir=".length()).trim()), target);
            }
        }
        if (own != null) {
            copy(own, target);
        }
    }

    /** The file name of an archive in the run, without what a line of the harness cannot hold. */
    static String name(Path archive) {
        return archive.getFileName().toString().replaceAll("[^A-Za-z0-9._+-]", "_");
    }

    /** The lines the harness hashes a configuration folder by. */
    private static String configuration(Path folder) throws IOException {
        TreeSet<String> names = new TreeSet<String>();
        names(folder, "", names);
        StringBuilder text = new StringBuilder();
        for (String name : names) {
            text.append(name).append('\t').append(sha256(folder.resolve(name))).append('\n');
        }
        return text.toString();
    }

    private static void copy(Path from, Path to) throws IOException {
        TreeSet<String> names = new TreeSet<String>();
        names(from, "", names);
        for (String name : names) {
            Files.createDirectories(to.resolve(name).getParent());
            Files.copy(from.resolve(name), to.resolve(name), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void names(Path folder, String prefix, TreeSet<String> names) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            for (Path entry : entries.toList()) {
                String name = prefix + entry.getFileName();
                if (Files.isDirectory(entry)) {
                    names(entry, name + "/", names);
                } else {
                    names.add(name);
                }
            }
        }
    }

    static String sha256(Path file) throws IOException {
        return ScenarioHexDigest.sha256(Files.readAllBytes(file));
    }
}
