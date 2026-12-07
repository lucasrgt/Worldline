import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Verifies third-party notices cover pinned descriptor URLs and packaged archive files. */
public final class NoticesCheck {
    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s\"'<>|`)]+");

    private NoticesCheck() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length > 1) throw new IllegalArgumentException("usage: NoticesCheck [distDir]");
        Path root = Path.of(".").toAbsolutePath().normalize();
        List<String> problems = arguments.length == 1
                ? check(root, root.resolve(arguments[0]))
                : check(root, root.resolve(".worldline/dist"));
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
        System.out.println("  third-party notices verified against pinned descriptors and artifact zips");
    }

    static void execute(Path root) throws IOException {
        List<String> problems = check(root, root.resolve(".worldline/dist"));
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("\n", problems));
        System.out.println("  third-party notices verified");
    }

    static List<String> check(Path root, Path distRoot) throws IOException {
        List<String> problems = new ArrayList<>();
        Path notices = root.resolve("THIRD_PARTY_NOTICES.md");
        if (!Files.isRegularFile(notices)) {
            problems.add("missing THIRD_PARTY_NOTICES.md");
            return problems;
        }
        Set<String> documented = documentedTableUrls(notices);
        for (Path descriptor : descriptorFiles(root)) {
            String rel = root.relativize(descriptor).toString().replace('\\', '/');
            for (String url : extractUrls(descriptor)) {
                if (!documented.contains(url))
                    problems.add(rel + ": external URL lacks a row in THIRD_PARTY_NOTICES.md: " + url);
            }
        }
        verifyArchives(root, distRoot, problems);
        return problems;
    }

    private static Set<String> documentedTableUrls(Path notices) throws IOException {
        Set<String> urls = new HashSet<>();
        for (String line : Files.readAllLines(notices, StandardCharsets.UTF_8)) {
            if (!line.stripLeading().startsWith("|")) continue;
            Matcher matcher = URL_PATTERN.matcher(line);
            while (matcher.find()) urls.add(trimTrailingPunctuation(matcher.group()));
        }
        return urls;
    }

    private static List<Path> descriptorFiles(Path root) throws IOException {
        List<Path> found = new ArrayList<>();
        Path games = root.resolve("games");
        if (Files.isDirectory(games)) {
            for (Path game : sortedChildren(games)) {
                if (!Files.isDirectory(game)) continue;
                collectDescriptors(game.resolve("artifacts"), false, found);
                collectDescriptors(game.resolve("mappings"), false, found);
            }
        }
        collectDescriptors(root.resolve("loaders/artifacts"), false, found);
        collectDescriptors(root.resolve("loaders/mods"), false, found);
        collectDescriptors(root.resolve("toolchains"), true, found);
        found.sort(Comparator.naturalOrder());
        return found;
    }

    private static void collectDescriptors(Path dir, boolean recurse, List<Path> out) throws IOException {
        if (!Files.isDirectory(dir)) return;
        for (Path entry : sortedChildren(dir)) {
            if (Files.isDirectory(entry)) {
                if (recurse) collectDescriptors(entry, true, out);
                continue;
            }
            String name = entry.getFileName().toString();
            if (name.endsWith(".example")) continue;
            if (name.endsWith(".properties") || name.endsWith(".json")) out.add(entry);
        }
    }

    private static List<String> extractUrls(Path file) throws IOException {
        String text = Files.readString(file, StandardCharsets.UTF_8);
        if (file.getFileName().toString().endsWith(".properties"))
            text = text.replaceAll("\\\\\\r?\\n\\s*", "");
        List<String> urls = new ArrayList<>();
        Matcher matcher = URL_PATTERN.matcher(text);
        while (matcher.find()) urls.add(trimTrailingPunctuation(matcher.group()));
        return urls;
    }

    private static void verifyArchives(Path root, Path distRoot, List<String> problems) throws IOException {
        if (!Files.isDirectory(distRoot)) return;
        List<Path> archives = new ArrayList<>();
        collectArchives(distRoot, archives);
        Path engineRoot = distRoot.resolve("engine").normalize();
        for (Path archive : archives) {
            String name = archive.getFileName().toString();
            boolean isZip = name.endsWith(".zip");
            boolean isEngineJar = name.endsWith(".jar") && archive.normalize().startsWith(engineRoot);
            if (!isZip && !isEngineJar) continue;
            verifyArchiveEntries(root, archive, problems);
        }
    }

    private static void collectArchives(Path dir, List<Path> out) throws IOException {
        for (Path entry : sortedChildren(dir)) {
            if (Files.isDirectory(entry)) collectArchives(entry, out);
            else out.add(entry);
        }
    }

    private static void verifyArchiveEntries(Path root, Path archive, List<String> problems) throws IOException {
        boolean hasNotice = false;
        boolean hasLicense = false;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory() || entry.getSize() == 0) continue;
                String base = entry.getName();
                int slash = base.lastIndexOf('/');
                String file = slash >= 0 ? base.substring(slash + 1) : base;
                if ("THIRD_PARTY_NOTICES.md".equals(file)) hasNotice = true;
                if ("LICENSE".equals(file)) hasLicense = true;
            }
        }
        String label = Files.exists(root) && archive.startsWith(root)
                ? root.relativize(archive).toString().replace('\\', '/') : archive.toString();
        if (!hasNotice) problems.add(label + ": missing non-empty THIRD_PARTY_NOTICES.md");
        if (!hasLicense) problems.add(label + ": missing non-empty LICENSE");
    }

    private static List<Path> sortedChildren(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.sorted().toList();
        }
    }

    private static String trimTrailingPunctuation(String url) {
        int end = url.length();
        while (end > 0 && ".,;".indexOf(url.charAt(end - 1)) >= 0) end--;
        return url.substring(0, end);
    }
}
