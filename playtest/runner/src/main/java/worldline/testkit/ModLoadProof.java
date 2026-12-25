package worldline.testkit;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipFile;

/**
 * Proof that the game loaded each mod, from the class list its Java prints with {@link #OPTION}. A loader skips
 * an archive it does not know, and then the game without the mod would pass for a mod that changes nothing.
 */
final class ModLoadProof {
    static final String OPTION = "-verbose:class";
    /** The lines of Java 8, and those of the later ones. */
    private static final Pattern LOADED = Pattern.compile(
            "\\[Loaded (\\S+) from ([^\\]]*)]|\\[[^\\]]*]\\[[^\\]]*]\\[class,load\\s*] (\\S+) source: (.*)");

    private ModLoadProof() {
    }

    /** A log without the class list, which can start in the middle of a line of the game. */
    static String strip(String log) {
        return LOADED.matcher(log).replaceAll("");
    }

    /** Fails when an archive with classes gave none to the game. */
    static void require(Path log, List<Path> archives, Path official, String loader) throws IOException {
        Set<String> names = new HashSet<String>(), sources = new HashSet<String>();
        try (Stream<String> lines = Files.lines(log, StandardCharsets.ISO_8859_1)) {
            lines.forEach(line -> {
                Matcher loaded = LOADED.matcher(line);
                while (loaded.find()) {
                    boolean old = loaded.group(1) != null;
                    names.add(loaded.group(old ? 1 : 3));
                    String source = loaded.group(old ? 2 : 4);
                    sources.add(source.substring(source.lastIndexOf('/') + 1));
                }
            });
        }
        Set<String> game = classes(official);
        for (Path archive : archives) {
            Set<String> own = classes(archive);
            if (!own.isEmpty() && !sources.contains(ModTrialFiles.name(archive))
                    && own.stream().noneMatch(name -> names.contains(name) && !game.contains(name))) {
                throw new IllegalStateException(loader + " loaded no class of " + archive.getFileName()
                        + ", so the mod did not run; name its loader with --loader");
            }
        }
    }

    static Set<String> classes(Path archive) throws IOException {
        Set<String> names = new HashSet<String>();
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            zip.stream().map(entry -> entry.getName()).filter(name -> name.endsWith(".class")).forEach(name ->
                    names.add(name.substring(0, name.length() - ".class".length()).replace('/', '.')));
        }
        return names;
    }
}
