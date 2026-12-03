import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Matches files against a schema: every line (or key) must be described by the schema's version. */
final class ContractMatch {
    static final int HEAD = 4096;
    static final int TAIL = 1024;
    static final int STRIDE = 16;

    /** Result of one file: the version, lines checked, whether it was sampled, and every problem. */
    record Result(int version, int checked, boolean sampled, List<String> problems) {}

    private final ContractSchema schema;
    private final Map<Integer, List<Compiled>> compiled = new HashMap<>();

    private record Compiled(ContractSchema.Line line, Pattern pattern) {}

    ContractMatch(ContractSchema schema) { this.schema = schema; }

    /** The full-line regex of one block in one version: fields joined by single spaces. */
    static String lineRegex(ContractSchema schema, ContractSchema.Line line, int version) {
        return lineRegex(schema, line, version, false);
    }

    /**
     * As {@link #lineRegex(ContractSchema, ContractSchema.Line, int)}; with {@code capture}, field {@code i}
     * is the named group {@code g<i>}: the value of a single or optional field, the whole span of a repeated one.
     */
    static String lineRegex(ContractSchema schema, ContractSchema.Line line, int version, boolean capture) {
        StringBuilder regex = new StringBuilder(" ".repeat(line.indent()));
        boolean tagless = line.tag().equals("-");
        if (!tagless) regex.append(Pattern.quote(line.tag()));
        boolean leading = tagless;
        List<ContractSchema.Field> fields = line.fields();
        for (int index = 0; index < fields.size(); index++) {
            ContractSchema.Field field = fields.get(index);
            if (!field.versions().has(version)) continue;
            String separator = leading ? "" : " ";
            leading = false;
            String token = token(schema, field, capture && field.repeat() != ContractSchema.Repeat.STAR
                    && field.repeat() != ContractSchema.Repeat.PLUS ? "g" + index : null);
            if (field.rest()) { regex.append("(?:").append(separator).append(token).append(")??"); continue; }
            String piece = separator + token;
            String open = capture && (field.repeat() == ContractSchema.Repeat.STAR
                    || field.repeat() == ContractSchema.Repeat.PLUS) ? "(?<g" + index + ">" : "(?:";
            switch (field.repeat()) {
                case ONE -> regex.append(piece);
                case OPTIONAL -> regex.append("(?:").append(piece).append(")?");
                case STAR -> regex.append(open).append("(?:").append(piece).append(")*)");
                case PLUS -> regex.append(open).append("(?:").append(piece).append(")+)");
            }
        }
        return regex.toString();
    }

    private static String token(ContractSchema schema, ContractSchema.Field field, String group) {
        if (field.literal() != null) return Pattern.quote(field.literal());
        String value = field.rest() && field.type().equals("text") ? ".*?" : schema.typeRegex(field.type());
        value = group == null ? "(?:" + value + ")" : "(?<" + group + ">" + value + ")";
        return field.keyed() ? Pattern.quote(field.name() + "=") + value : value;
    }

    private List<Compiled> blocks(int version) {
        return compiled.computeIfAbsent(version, key -> {
            List<Compiled> list = new ArrayList<>();
            for (ContractSchema.Line line : schema.lines)
                if (line.versions().has(version))
                    list.add(new Compiled(line, Pattern.compile(lineRegex(schema, line, version))));
            return list;
        });
    }

    Result check(Path file) throws IOException {
        if (schema.kind == ContractSchema.Kind.JSON) return new ContractJson(schema, this).check(file);
        return schema.kind == ContractSchema.Kind.LINES ? checkLines(file) : checkProperties(file);
    }

    private Result checkLines(Path file) throws IOException {
        List<String> problems = new ArrayList<>();
        String content = Files.readString(file, StandardCharsets.UTF_8);
        if (!content.isEmpty() && !content.endsWith("\n")) problems.add("no final newline");
        List<String> lines = List.of(content.split("\n", -1));
        lines = lines.subList(0, Math.max(0, lines.size() - 1));
        int version = version(lines, problems);
        if (version < 0) return new Result(version, 0, false, problems);
        boolean sampled = Files.size(file) > schema.sampleOver;
        List<Compiled> blocks = blocks(version);
        Set<ContractSchema.Line> seen = new HashSet<>();
        int checked = 0;
        int start = schema.header != null ? 1 : 0;
        for (int index = start; index < lines.size(); index++) {
            if (sampled && index >= HEAD && index < lines.size() - TAIL && index % STRIDE != 0) continue;
            String line = lines.get(index);
            if (schema.comments && (line.isBlank() || line.strip().startsWith("#"))) continue;
            checked++;
            ContractSchema.Line match = null;
            for (Compiled block : blocks) if (block.pattern().matcher(line).matches()) { match = block.line(); break; }
            if (match == null) { problems.add("line " + (index + 1) + " is not described: " + clip(line)); continue; }
            if (match.first() && index != start) problems.add("line " + (index + 1) + " must be first: " + clip(line));
            if (match.last() && index != lines.size() - 1)
                problems.add("line " + (index + 1) + " must be last: " + clip(line));
            if (match.once() && !seen.add(match)) problems.add("line " + (index + 1) + " repeats: " + clip(line));
        }
        return new Result(version, checked, sampled, problems);
    }

    private int version(List<String> lines, List<String> problems) {
        if (schema.header == null) return schema.fixedVersion;
        if (lines.isEmpty()) { problems.add("empty file"); return -1; }
        String[] parts = schema.header.split(Pattern.quote("{version}"), -1);
        StringBuilder regex = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) regex.append("([0-9]+)");
            regex.append(Pattern.quote(parts[i]));
        }
        Matcher matcher = Pattern.compile(regex.toString()).matcher(lines.get(0));
        if (!matcher.matches()) {
            problems.add("header is not '" + schema.header + "': " + clip(lines.get(0)));
            return -1;
        }
        int version = parts.length > 1 ? Integer.parseInt(matcher.group(1)) : schema.fixedVersion;
        if (!schema.versions.contains(version)) {
            problems.add("version " + version + " is not in the schema");
            return -1;
        }
        return version;
    }

    private Result checkProperties(Path file) throws IOException {
        List<String> problems = new ArrayList<>();
        Properties properties = new Properties();
        properties.load(new StringReader(Files.readString(file, StandardCharsets.UTF_8)));
        int version;
        if (schema.versionKey != null) {
            String value = properties.getProperty(schema.versionKey);
            Matcher matcher = Pattern.compile(Pattern.quote(schema.versionTemplate).replace("{version}",
                    "\\E([0-9]+)\\Q")).matcher(value == null ? "" : value);
            if (!matcher.matches()) {
                problems.add(schema.versionKey + "= is not " + schema.versionTemplate);
                return new Result(-1, 0, false, problems);
            }
            version = Integer.parseInt(matcher.group(1));
            if (!schema.versions.contains(version)) {
                problems.add("version " + version + " is not in the schema");
                return new Result(version, 0, false, problems);
            }
        } else version = schema.fixedVersion;
        Map<ContractSchema.Key, Pattern> patterns = keyPatterns(version);
        for (String key : properties.stringPropertyNames()) {
            if (key.equals(schema.versionKey)) continue;
            ContractSchema.Key match = null;
            for (Map.Entry<ContractSchema.Key, Pattern> entry : patterns.entrySet())
                if (entry.getValue().matcher(key).matches()) { match = entry.getKey(); break; }
            if (match == null) { problems.add("key " + key + " is not described"); continue; }
            String value = properties.getProperty(key);
            if (!Pattern.compile(schema.typeRegex(match.type()), Pattern.DOTALL).matcher(value).matches())
                problems.add("key " + key + " value is not " + match.type() + ": " + clip(value));
        }
        for (ContractSchema.Key key : patterns.keySet())
            if (key.required() && !key.pattern().contains("{") && properties.getProperty(key.pattern()) == null)
                problems.add("required key " + key.pattern() + " is missing");
        return new Result(version, properties.size(), false, problems);
    }

    /** Key patterns of one version, most specific (fewest parameters) first. */
    Map<ContractSchema.Key, Pattern> keyPatterns(int version) {
        List<ContractSchema.Key> keys = new ArrayList<>();
        for (ContractSchema.Key key : schema.keys) if (key.versions().has(version)) keys.add(key);
        keys.sort((a, b) -> Long.compare(a.pattern().chars().filter(c -> c == '{').count(),
                b.pattern().chars().filter(c -> c == '{').count()));
        Map<ContractSchema.Key, Pattern> patterns = new LinkedHashMap<>();
        for (ContractSchema.Key key : keys) patterns.put(key, Pattern.compile(keyRegex(key.pattern())));
        return patterns;
    }

    String keyRegex(String pattern) {
        StringBuilder regex = new StringBuilder();
        Matcher matcher = Pattern.compile("\\{([A-Za-z0-9_-]+)\\}").matcher(pattern);
        int end = 0;
        while (matcher.find()) {
            regex.append(Pattern.quote(pattern.substring(end, matcher.start())));
            String param = schema.params.get(matcher.group(1));
            if (param == null) throw new IllegalArgumentException(schema.id + ": unknown param " + matcher.group(1));
            regex.append("(?:").append(param).append(")");
            end = matcher.end();
        }
        return regex.append(Pattern.quote(pattern.substring(end))).toString();
    }

    static String clip(String text) { return text.length() > 160 ? text.substring(0, 160) + "..." : text; }
}
