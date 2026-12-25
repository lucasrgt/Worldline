package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

/** The official dedicated server under a Knot loader with some mods, as a program that starts in an empty folder. */
record ModServer(Path script, Path folder) {
    private static final String CLASSES = "classes-";

    /** Whether a client without the loader can join and see what it sees on the official server. */
    static String skipped(String loader) {
        return loader.contains("stationapi") || loader.contains("modloader") ? "a server with " + loader
                + " sends a packet of its own at each login, and the client of these cases has no loader to read it"
                : null;
    }

    /** Writes the program and the files each start copies into its folder. */
    static ModServer write(Path root, ModTrial trial, List<Path> archives, Path folder) throws IOException {
        InstalledMods mods = trial.mods();
        Properties pin = pin(trial.pin());
        Path setup = Files.createDirectories(folder.resolve("setup")), jar = root.resolve(trial.side().jar());
        Path installed = Files.createDirectories(setup.resolve("mods"));
        List<String> classpath = new ArrayList<String>(), jarMods = new ArrayList<String>();
        for (String kind : List.of("loader", "library", "mod")) {
            for (int index = 1; pin.containsKey(kind + "." + index); index++) {
                Path archive = archive(root, pin.getProperty(kind + "." + index).trim());
                if (kind.equals("mod")) {
                    Files.copy(archive, installed.resolve(archive.getFileName()));
                } else {
                    classpath.add(archive.toString());
                }
            }
        }
        for (Path archive : archives) {
            String name = ModTrialFiles.name(archive);
            Path target = InstalledMods.replacesGame(archive, jar) && mods.loader().startsWith("lazuli")
                    ? Files.createDirectories(setup.resolve("jarmods")) : installed;
            Files.copy(archive, target.resolve(name)); // fails for two mods of one name
            if (!target.equals(installed)) {
                jarMods.add("jarmods/" + name);
            }
        }
        if (!jarMods.isEmpty()) {
            Files.write(setup.resolve("jarmods.list"), jarMods, StandardCharsets.UTF_8);
        }
        ModTrialFiles.configure(root, trial.pin(), archives.isEmpty() ? null : mods.config(),
                Files.createDirectories(setup.resolve("config")));
        Map<String, String> environment = trial.java().environment();
        Path home = Path.of(environment.getOrDefault("WORLDLINE_TWIN_JAVA", System.getProperty("java.home")));
        List<String> command = new ArrayList<String>(List.of(home.resolve("bin/java").toString(),
                "-Djava.awt.headless=true", "-Xms64m", "-Xmx1g", "-Dfabric.side=server",
                "-Dfabric.gameJarPath=" + jar));
        boolean modular = Files.isRegularFile(home.resolve("lib/modules"));
        for (int index = 1; pin.containsKey("loader.jvm." + index); index++) {
            command.add(pin.getProperty("loader.jvm." + index).trim());
        }
        if (modular) {
            command.addAll(List.of("--add-opens", "java.base/java.util=ALL-UNNAMED", "--add-opens",
                    "java.base/java.lang=ALL-UNNAMED"));
        }
        StringBuilder text = new StringBuilder("#!/bin/sh\n[ -e mods ] || cp -R " + quote(setup + "/.")
                + " . || exit 1\nexec");
        command.forEach(word -> text.append(' ').append(quote(word)));
        text.append(classList(folder, modular)).append(" -cp ").append(quote(String.join(java.io.File.pathSeparator,
                classpath))).append(" net.fabricmc.loader.impl.launch.knot.KnotServer nogui\n");
        Path script = folder.resolve("server.sh");
        Files.writeString(script, text, StandardCharsets.UTF_8);
        if (!script.toFile().setExecutable(true)) {
            throw new IllegalStateException("could not mark executable: " + script);
        }
        return new ModServer(script, folder);
    }

    /** Fails when a start of the server loaded no class of an archive. */
    void proveLoaded(ModTrial trial, List<Path> archives) throws IOException {
        Path largest = null; // a start that a case stops early lists fewer classes
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(item -> item.getFileName().toString().startsWith(CLASSES)).toList()) {
                largest = largest == null || Files.size(file) > Files.size(largest) ? file : largest;
            }
        }
        if (largest == null) {
            throw new IllegalStateException("the server with the mods never started");
        }
        ModLoadProof.require(largest, archives, trial.root().resolve(trial.side().jar()), trial.mods().loader());
    }

    /** The class list goes to a file, because a case reads what the server prints. */
    private static String classList(Path folder, boolean modular) {
        String file = quote(folder.resolve(CLASSES).toString()) + "$$.log";
        return modular ? " -Xlog:class+load:file=" + file : " -XX:+UnlockDiagnosticVMOptions -XX:+TraceClassLoading"
                + " -XX:+LogVMOutput -XX:-DisplayVMOutput -XX:LogFile=" + file;
    }

    /** The file of a pinned archive, {@code id@sha256}. */
    private static Path archive(Path root, String pinned) throws IOException {
        String sha256 = pinned.substring(pinned.indexOf('@') + 1);
        Path folder = root.resolve("local/mods").resolve(sha256);
        if (Files.isDirectory(folder)) {
            try (Stream<Path> files = Files.list(folder)) {
                for (Path file : files.filter(Files::isRegularFile).toList()) { // some have the notes of the author too
                    if (ModTrialFiles.sha256(file).equals(sha256)) {
                        return file;
                    }
                }
            }
        }
        throw new IllegalStateException("missing " + pinned + " in " + folder);
    }

    private static Properties pin(Path file) throws IOException {
        Properties values = new Properties();
        try (java.io.InputStream in = Files.newInputStream(file)) {
            values.load(in);
        }
        return values;
    }

    private static String quote(String word) {
        return "'" + word.replace("'", "'\\''") + "'";
    }
}
