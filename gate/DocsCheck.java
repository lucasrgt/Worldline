import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.stream.Stream;

/** Keeps docs/ indexed, every maintained page front-mattered, and progress vocabulary off public pages. */
final class DocsCheck {
    private static final List<String> FIELDS = List.of("title: ", "description: ", "status: ", "since: ");
    private static final List<String> FRONTMATTER = List.of("reference", "concepts", "guides");
    private static final List<String> PUBLIC = List.of("README.md", "AGENTS.md", "docs/README.md",
            "docs/STATUS.md", "docs/reference", "docs/concepts", "docs/guides", "evidence");

    private DocsCheck() { }

    static void execute(Path root) throws Exception {
        Path docs = root.resolve("docs");
        String index = Files.readString(docs.resolve("README.md"), StandardCharsets.UTF_8);
        List<String> problems = new ArrayList<>();
        int pages = 0;
        for (Path page : files(docs)) {
            String relative = docs.relativize(page).toString().replace('\\', '/');
            if (!relative.endsWith(".md") || relative.startsWith("history/")) continue;
            pages++;
            if (!relative.equals("README.md") && !index.contains("](" + relative + ")"))
                problems.add("unlisted in docs/README.md: " + relative);
            boolean fronted = relative.equals("README.md") || relative.equals("STATUS.md")
                    || FRONTMATTER.contains(relative.split("/")[0]);
            if (fronted && !frontmatter(Files.readString(page, StandardCharsets.UTF_8)))
                problems.add("missing frontmatter: " + relative);
        }
        Set<String> frozen = frozenEvidence(root);
        for (String surface : PUBLIC) {
            Path path = root.resolve(surface);
            for (Path file : Files.isDirectory(path) ? files(path) : List.of(path)) {
                if (!Files.isRegularFile(file)) continue;
                String relative = root.relativize(file).toString().replace('\\', '/');
                // Frozen bytes keep their wording: PIN-hashed files and the smoke tree (ids are frozen).
                if (frozen.contains(relative) || relative.startsWith(SMOKES)) continue;
                String text = Files.readString(file, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                if (text.contains("milestone"))
                    problems.add("progress vocabulary on a public page: " + root.relativize(file));
            }
        }
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        System.out.println("  docs: " + pages + " pages indexed with frontmatter");
    }

    private static final String SMOKES = "evidence/b1.7.3/vanilla/protocol/smokes/";

    /** Every file a PIN hashes; its bytes, and so its wording, can change only in a reseal. */
    private static Set<String> frozenEvidence(Path root) throws Exception {
        Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
        Set<String> files = new HashSet<>();
        for (String key : manifest.stringPropertyNames())
            if (key.endsWith(".evidence")) files.addAll(EvidencePin.list(manifest, key));
        return files;
    }

    private static boolean frontmatter(String text) {
        if (!text.startsWith("---\n")) return false;
        int end = text.indexOf("\n---\n", 4);
        if (end < 0) return false;
        String header = text.substring(4, end + 1);
        for (String field : FIELDS) if (!header.contains("\n" + field) && !header.startsWith(field)) return false;
        return header.matches("(?s).*\\nstatus: (stable|draft)\\n.*|^status: (stable|draft)\\n.*");
    }

    private static List<Path> files(Path directory) throws Exception {
        try (Stream<Path> stream = Files.walk(directory)) { return stream.filter(Files::isRegularFile).toList(); }
    }
}
