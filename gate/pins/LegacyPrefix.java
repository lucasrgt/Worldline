import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;

/**
 * {@code <entry>.evidence.legacy-prefix=NEW|OLD[,NEW|OLD...]}: the entry's PIN was sealed while its
 * files lived under {@code OLD}. EvidencePin hashes each listed file under the longest matching
 * {@code NEW} as {@code OLD} plus the rest of its path, so a byte-for-byte move keeps the hash.
 * Every pair must match a listed file, a key must name a manifest entry, and a seal hashes the real
 * paths and drops the key of its entry.
 */
final class LegacyPrefix {
    static final String KEY = ".evidence.legacy-prefix";

    private LegacyPrefix() { }

    /** The entry's pairs as new prefix to old prefix; empty when the key is absent. */
    static Map<String, String> parse(Properties manifest, String keyPrefix) {
        String key = keyPrefix + KEY;
        Map<String, String> pairs = new TreeMap<>();
        for (String pair : EvidencePin.list(manifest, key)) {
            String[] parts = pair.split("\\|", -1);
            require(parts.length == 2, key + " item is not NEW|OLD: " + pair);
            for (String part : parts)
                require(part.length() > 1 && part.endsWith("/") && !part.startsWith("/") && !part.contains("..")
                        && !part.contains("\\") && !part.contains("//"),
                        key + " prefix is not a relative directory ending in /: " + part);
            require(!parts[0].equals(parts[1]), key + " maps a prefix to itself: " + pair);
            require(pairs.put(parts[0], parts[1]) == null, key + " repeats " + parts[0]);
        }
        return pairs;
    }

    /** Fails when a legacy-prefix key names no manifest entry. */
    static void requireEntries(Properties manifest, Collection<String> keyPrefixes) {
        for (String key : manifest.stringPropertyNames())
            require(!key.endsWith(KEY) || keyPrefixes.contains(key.substring(0, key.length() - KEY.length())),
                    "stale legacy-prefix: " + key + " names no manifest entry");
    }

    /** The longest of {@code prefixes} that {@code file} starts with, or null. */
    static String longest(Set<String> prefixes, String file) {
        String best = null;
        for (String prefix : prefixes)
            if (file.startsWith(prefix) && (best == null || prefix.length() > best.length())) best = prefix;
        return best;
    }

    /** A seal hashes real paths, so the entry's legacy-prefix line no longer applies. */
    static void drop(Path root, String keyPrefix) throws IOException {
        Path manifest = root.resolve(EvidencePin.MANIFEST);
        List<String> lines = Files.readAllLines(manifest, StandardCharsets.UTF_8);
        String key = keyPrefix + KEY;
        List<String> kept = new ArrayList<>();
        for (String line : lines) {
            String trimmed = line.strip();
            if (!trimmed.startsWith(key + "=")) kept.add(line);
            else require(!trimmed.endsWith("\\"), key + " must fit on one line");
        }
        if (kept.size() == lines.size()) return;
        Files.writeString(manifest, String.join("\n", kept) + "\n", StandardCharsets.UTF_8);
        System.out.println("  dropped " + key + " (the seal hashed the real paths)");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
