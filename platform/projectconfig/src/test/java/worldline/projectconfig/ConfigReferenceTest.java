package worldline.projectconfig;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Keeps the config reference page in step with {@link ConfigSchema}: the quick-reference table is generated
 * from the schema, and every key has its own entry. Run with {@code --write} to regenerate the table.
 */
public final class ConfigReferenceTest {
    static final Path PAGE = Paths.get("docs/reference/playtest/config-reference.md");
    private static final String START = "<!-- config-keys:start -->\n", END = "<!-- config-keys:end -->";
    private static final Pattern ENTRY = Pattern.compile("(?m)^### `([a-z_.]+)`$");

    private ConfigReferenceTest() {}

    public static void main(String[] arguments) throws Exception {
        String page = new String(Files.readAllBytes(PAGE), StandardCharsets.UTF_8);
        int start = page.indexOf(START), end = page.indexOf(END);
        require(start >= 0 && end > start, PAGE + " lacks the config-keys markers");
        String current = page.substring(start + START.length(), end), expected = table();
        if (arguments.length == 1 && arguments[0].equals("--write")) {
            Files.write(PAGE, (page.substring(0, start + START.length()) + expected + page.substring(end))
                    .getBytes(StandardCharsets.UTF_8));
            System.out.println("wrote " + PAGE); return;
        }
        require(current.equals(expected), PAGE + " key table drifted from ConfigSchema; regenerate it with "
                + "ConfigReferenceTest --write. Expected:\n" + expected);
        List<String> entries = new ArrayList<String>(), keys = new ArrayList<String>();
        Matcher matcher = ENTRY.matcher(page);
        while (matcher.find()) entries.add(matcher.group(1));
        for (ConfigSchema.Key key : ConfigSchema.KEYS) keys.add(key.name);
        require(entries.equals(keys), PAGE + " entries " + entries + " differ from the schema keys " + keys);
        System.out.println("ConfigReferenceTest passed");
    }

    static String table() {
        StringBuilder text = new StringBuilder("| Key | Type | Default | File | Use |\n")
                .append("| --- | --- | --- | --- | --- |\n");
        for (ConfigSchema.Key key : ConfigSchema.KEYS)
            text.append("| `").append(key.name).append("` | ").append(type(key.type)).append(" | `")
                    .append(ConfigMigration.format(key.fallback)).append("` | ")
                    .append(key.machine ? "both" : "project").append(" | ").append(key.summary).append(" |\n");
        return text.toString();
    }

    private static String type(ConfigSchema.Type type) {
        switch (type) {
            case STRING: return "string";
            case INTEGER: return "integer";
            case SEED: return "integer or string";
            case BOOLEAN: return "boolean";
            case STRING_MAP: return "table of strings";
            case ORDER_MAP: return "table of order rules";
            default: return "array of strings";
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
