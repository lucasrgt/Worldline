package worldline.testkit;

import java.io.DataInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The mods a check installs on the official game: their archives, the folder of their configuration
 * files or null, and the loader that runs them.
 */
public record InstalledMods(List<Path> files, Path config, String loader) {
    private static final String LOADERS = "evidence/b1.7.3";

    /** Reads the loader from the archives when {@code loader} is null. */
    public static InstalledMods of(List<Path> files, Path config, String loader) throws IOException {
        List<Path> archives = new ArrayList<Path>();
        String found = loader;
        for (Path file : files) {
            Path archive = file.toAbsolutePath().normalize();
            if (!Files.isRegularFile(archive)) {
                throw new IllegalArgumentException("no such mod: " + file);
            }
            archives.add(archive);
            String own = loader == null ? loaderOf(archive) : loader;
            if (found != null && !found.equals(own)) {
                throw new IllegalArgumentException(file + " is for " + own + " and an earlier mod is for " + found
                        + "; name one with --loader");
            }
            found = own;
        }
        if (config != null && !Files.isDirectory(config)) {
            throw new IllegalArgumentException("no such configuration folder: " + config);
        }
        return new InstalledMods(List.copyOf(archives), config == null ? null
                : config.toAbsolutePath().normalize(), found);
    }

    /** The binding of the loader with no mod, which the frozen evidence holds. */
    Path pin(Path root, ModTrialSide side) throws IOException {
        Path pin = root.resolve(LOADERS).resolve(loader).resolve(side.folder + "/PIN").normalize();
        List<String> known = loaders(root, side);
        if (!known.contains(loader)) {
            throw new IllegalArgumentException("no loader " + loader + " for the " + side.folder + " cases; use one of "
                    + String.join(", ", known));
        }
        return pin;
    }

    private static List<String> loaders(Path root, ModTrialSide side) throws IOException {
        List<String> names = new ArrayList<String>();
        try (Stream<Path> variants = Files.list(root.resolve(LOADERS))) {
            for (Path variant : variants.sorted().toList()) {
                Path pin = variant.resolve(side.folder + "/PIN");
                if (Files.isRegularFile(pin) && Files.readAllLines(pin).contains("claim=loader-neutral")) {
                    names.add(variant.getFileName().toString());
                }
            }
        }
        return names;
    }

    private static String loaderOf(Path archive) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric == null) {
                return "modloadermp";
            }
            String text = new String(zip.getInputStream(fabric).readAllBytes(), StandardCharsets.UTF_8);
            return text.contains("\"stationapi\"") || text.contains("\"station-") ? "stationapi" : "ornithe";
        }
    }

    /** Whether the archive replaces a class of the official game, so it goes ahead of it in the class path. */
    static boolean replacesGame(Path archive, Path official) throws IOException {
        Set<String> game = ModLoadProof.classes(official);
        return ModLoadProof.classes(archive).stream().anyMatch(game::contains);
    }

    /** Whether a class of these mods needs a Java later than 8. */
    boolean needsLaterJava() throws IOException {
        for (Path archive : files) {
            try (ZipFile zip = new ZipFile(archive.toFile())) {
                for (ZipEntry entry : zip.stream().filter(item -> item.getName().endsWith(".class")
                        && !item.getName().startsWith("META-INF/")).toList()) {
                    try (DataInputStream in = new DataInputStream(zip.getInputStream(entry))) {
                        if (in.readInt() == 0xCAFEBABE && (in.readInt() & 0xFFFF) > 52) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
