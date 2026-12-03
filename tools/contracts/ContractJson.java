import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A {@code kind json} file checked as key paths. Object members join with {@code .}, array elements are
 * {@code []}; an object or array value reads {@code {}} or {@code []}, a scalar its JSON text without quotes.
 * A required key must appear in every object that holds its parent path, so {@code findings[].id} is
 * required in each finding and nowhere else.
 */
final class ContractJson {
    private final ContractSchema schema;
    private final ContractMatch match;
    private final Map<String, String> values = new LinkedHashMap<>();
    private final Set<String> objects = new LinkedHashSet<>();

    ContractJson(ContractSchema schema, ContractMatch match) {
        this.schema = schema;
        this.match = match;
    }

    ContractMatch.Result check(Path file) throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, Object> root;
        try {
            root = MiniJson.object(Files.readString(file, StandardCharsets.UTF_8));
        } catch (RuntimeException error) {
            problems.add("not a JSON object: " + error.getMessage());
            return new ContractMatch.Result(-1, 0, false, problems);
        }
        flatten("", root);
        int number;
        if (schema.versionKey == null) {
            number = schema.fixedVersion;
        } else {
            String marker = values.get(schema.versionKey);
            Matcher version = Pattern.compile(Pattern.quote(schema.versionTemplate).replace("{version}",
                    "\\E([0-9]+)\\Q")).matcher(marker == null ? "" : marker);
            if (!version.matches() || !schema.versions.contains(Integer.parseInt(version.group(1)))) {
                problems.add(schema.versionKey + " is not one of the schema's versions");
                return new ContractMatch.Result(-1, values.size(), false, problems);
            }
            number = Integer.parseInt(version.group(1));
        }
        Map<ContractSchema.Key, Pattern> patterns = match.keyPatterns(number);
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = generic(entry.getKey());
            if (key.equals(schema.versionKey)) continue; // null when the format has a fixed version
            ContractSchema.Key found = null;
            for (Map.Entry<ContractSchema.Key, Pattern> pattern : patterns.entrySet())
                if (pattern.getValue().matcher(key).matches()) { found = pattern.getKey(); break; }
            if (found == null) { problems.add("key " + key + " is not described"); continue; }
            if (!Pattern.compile(schema.typeRegex(found.type()), Pattern.DOTALL).matcher(entry.getValue()).matches())
                problems.add("key " + entry.getKey() + " value is not " + found.type() + ": "
                        + ContractMatch.clip(entry.getValue()));
        }
        for (ContractSchema.Key key : patterns.keySet()) {
            if (!key.required() || key.pattern().contains("{")) continue;
            int dot = key.pattern().lastIndexOf('.');
            String parent = dot < 0 ? "" : key.pattern().substring(0, dot);
            for (String object : objects) {
                if (generic(object).equals(parent) && !values.containsKey(object.isEmpty()
                        ? key.pattern() : object + key.pattern().substring(dot)))
                    problems.add("required key " + key.pattern() + " is missing at "
                            + (object.isEmpty() ? "/" : object));
            }
        }
        return new ContractMatch.Result(number, values.size(), false, problems);
    }

    private void flatten(String path, Object value) {
        if (value instanceof Map<?, ?> map) {
            objects.add(path);
            if (!path.isEmpty()) values.put(path, "{}");
            for (Map.Entry<?, ?> entry : map.entrySet())
                flatten(path.isEmpty() ? entry.getKey().toString() : path + "." + entry.getKey(), entry.getValue());
        } else if (value instanceof List<?> list) {
            values.put(path, "[]");
            for (int index = 0; index < list.size(); index++) flatten(path + "[" + index + "]", list.get(index));
        } else {
            values.put(path, String.valueOf(value));
        }
    }

    /** A concrete path with every element index written as {@code []}. */
    static String generic(String path) {
        return path.replaceAll("\\[[0-9]+\\]", "[]");
    }

    /** A key path and a member name a writer spells agree on the last segment; a {param} segment takes any. */
    static boolean sameMember(String a, String b) {
        String left = leaf(a), right = leaf(b);
        return left.equals(right) || left.matches("\\{[A-Za-z0-9_-]+\\}") || right.matches("\\{[A-Za-z0-9_-]+\\}");
    }

    /** The member name a writer spells for a key path: its last segment without array marks. */
    static String leaf(String path) {
        String last = path.substring(path.lastIndexOf('.') + 1);
        return last.replace("[]", "");
    }
}
