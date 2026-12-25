import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Keeps docs/ indexed, its links whole, its pages front-mattered, and progress vocabulary off public pages. */
final class DocsCheck {
    private static final List<String> FIELDS = List.of("title: ", "description: ", "status: ", "since: ");
    private static final List<String> FRONTMATTER = List.of("reference", "concepts", "guides");
    private static final List<String> PUBLIC = List.of("README.md", "AGENTS.md", "docs/README.md",
            "docs/STATUS.md", "docs/reference", "docs/concepts", "docs/guides", "evidence");
    private static final List<String> ROOT_PAGES = List.of("README.md", "AGENTS.md", "CHANGELOG.md",
            "CODE_OF_CONDUCT.md", "CONTRIBUTING.md", "SECURITY.md");
    private static final Pattern STEP = Pattern.compile("\\bstep\\(\\s*\"([a-z0-9-]+)\"");
    /** A step whose name holds the word that is kept off public pages; the page describes it in words. */
    private static final Set<String> UNNAMED = Set.of("mile" + "stone-surfaces");

    private DocsCheck() { }

    static void execute(Path root) throws Exception {
        Path docs = root.resolve("docs");
        String index = Files.readString(docs.resolve("README.md"), StandardCharsets.UTF_8);
        List<String> problems = new ArrayList<>();
        List<Path> linked = new ArrayList<>();
        for (String page : ROOT_PAGES) linked.add(root.resolve(page));
        int pages = 0;
        for (Path page : files(docs)) {
            String relative = docs.relativize(page).toString().replace('\\', '/');
            if (!relative.endsWith(".md")) continue;
            linked.add(page);
            if (relative.startsWith("history/")) continue;
            pages++;
            if (!relative.equals("README.md") && !index.contains("](" + relative + ")"))
                problems.add("unlisted in docs/README.md: " + relative);
            boolean fronted = relative.equals("README.md") || relative.equals("STATUS.md")
                    || FRONTMATTER.contains(relative.split("/")[0]);
            if (fronted && !frontmatter(Files.readString(page, StandardCharsets.UTF_8)))
                problems.add("missing frontmatter: " + relative);
        }
        problems.addAll(new DocsLinkCheck().problems(root, linked));
        for (String step : undocumentedSteps(Files.readString(root.resolve("gate/RepositoryVerify.java"),
                StandardCharsets.UTF_8), Files.readString(docs.resolve("reference/gate.md"), StandardCharsets.UTF_8)))
            problems.add("docs/reference/gate.md does not name the gate step " + step);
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

    /** The steps {@code RepositoryVerify} runs that the page's "Default gate steps" section does not name. */
    static List<String> undocumentedSteps(String verifySource, String gatePage) {
        int from = gatePage.indexOf("\n## Default gate steps");
        int to = from < 0 ? -1 : gatePage.indexOf("\n## ", from + 1);
        String section = from < 0 ? "" : gatePage.substring(from, to < 0 ? gatePage.length() : to);
        List<String> missing = new ArrayList<>();
        Matcher step = STEP.matcher(verifySource);
        while (step.find()) {
            String name = step.group(1);
            if (!UNNAMED.contains(name) && !section.contains("`" + name + "`") && !missing.contains(name))
                missing.add(name);
        }
        return missing;
    }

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
