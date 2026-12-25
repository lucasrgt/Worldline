import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Every relative link of a page names a file that exists and, on a Markdown page, a heading that exists. */
final class DocsLinkCheck {
    private static final Pattern LINK = Pattern.compile("\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)");
    private static final Pattern HEADING = Pattern.compile("#{1,6} (.*)");
    private static final Pattern NAMED = Pattern.compile("<a (?:id|name)=\"([^\"]+)\"");
    private static final Pattern FENCE = Pattern.compile("\\s*(?:```|~~~).*");
    private final Map<Path, Set<String>> anchors = new HashMap<>();

    /** The broken links of the pages. A path that starts with a slash belongs to the documentation site. */
    List<String> problems(Path root, List<Path> pages) throws Exception {
        List<String> problems = new ArrayList<>();
        for (Path page : pages) {
            for (String line : prose(page)) {
                Matcher link = LINK.matcher(line.replaceAll("`[^`]*`", ""));
                while (link.find()) {
                    String target = link.group(1);
                    if (target.startsWith("/") || target.matches("[a-z]+:.*")) continue;
                    int hash = target.indexOf('#');
                    String file = hash < 0 ? target : target.substring(0, hash);
                    Path named = file.isEmpty() ? page : page.resolveSibling(file).normalize();
                    boolean broken = !Files.exists(named) || hash >= 0 && named.toString().endsWith(".md")
                            && !anchors(named).contains(target.substring(hash + 1));
                    if (broken) problems.add("broken link in " + root.relativize(page) + ": " + target);
                }
            }
        }
        return problems;
    }

    private Set<String> anchors(Path page) throws Exception {
        Set<String> known = anchors.get(page);
        if (known != null) return known;
        Set<String> found = new HashSet<>();
        Map<String, Integer> repeated = new HashMap<>();
        for (String line : prose(page)) {
            Matcher heading = HEADING.matcher(line), named = NAMED.matcher(line);
            while (named.find()) found.add(named.group(1));
            if (!heading.matches()) continue;
            String slug = slug(heading.group(1));
            int before = repeated.merge(slug, 1, Integer::sum) - 1;
            found.add(before == 0 ? slug : slug + "-" + before);
        }
        anchors.put(page, found);
        return found;
    }

    /** The anchor GitHub gives a heading. */
    static String slug(String heading) {
        return heading.replaceAll("<!--.*?-->", "").replaceAll("\\[([^\\]]*)\\]\\([^)]*\\)", "$1").strip()
                .toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}_\\- ]", "").replace(' ', '-');
    }

    private static List<String> prose(Path page) throws Exception {
        List<String> lines = new ArrayList<>();
        boolean code = false;
        for (String line : Files.readAllLines(page, StandardCharsets.UTF_8)) {
            if (FENCE.matcher(line).matches()) code = !code;
            else if (!code) lines.add(line);
        }
        return lines;
    }
}
