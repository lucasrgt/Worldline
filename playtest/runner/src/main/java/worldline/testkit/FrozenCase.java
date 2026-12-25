package worldline.testkit;

/**
 * One situation of the official game with a frozen result, as the Atlas lists it: its domain, its name inside
 * the domain, the SHA-256 of the frozen trace and the file under {@code evidence/} that holds the hash.
 */
public record FrozenCase(String domain, String name, String sha256, String source, String description) {
    public FrozenCase {
        if (domain.isBlank() || name.isBlank() || !sha256.matches("[0-9a-f]{64}") || source.isBlank()) {
            throw new IllegalArgumentException("incomplete frozen case: " + domain + "/" + name);
        }
    }

    /** The name a command line uses, such as {@code saves/fresh-world}. */
    public String key() {
        return domain + "/" + name;
    }
}
