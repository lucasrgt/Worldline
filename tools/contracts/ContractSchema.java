import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The schema IR of one cross-project format, read from {@code contracts/formats/<id>.format}. */
final class ContractSchema {
    enum Kind { LINES, PROPERTIES, JSON }
    enum Repeat { ONE, OPTIONAL, STAR, PLUS }

    /** A version set; {@code null} members means every version of the format. */
    record Versions(TreeSet<Integer> members) {
        static final Versions ALL = new Versions(null);
        boolean has(int version) { return members == null || members.contains(version); }
        boolean all(List<Integer> versions) { return members == null || members.containsAll(versions); }
        static Versions parse(String text) {
            TreeSet<Integer> set = new TreeSet<>();
            for (String part : text.split(",")) {
                String[] range = part.split("-", 2);
                int low = Integer.parseInt(range[0]);
                int high = range.length == 2 ? Integer.parseInt(range[1]) : low;
                if (high < low) throw new IllegalArgumentException("bad version range " + text);
                for (int value = low; value <= high; value++) set.add(value);
            }
            return new Versions(set);
        }
    }

    record Field(String name, boolean keyed, String literal, String type, Repeat repeat, boolean rest,
            Versions versions) {}

    record Line(String tag, String label, Versions versions, boolean first, boolean last, boolean once,
            int indent, boolean noscan, List<Field> fields, int source) {}

    record Key(String pattern, String type, boolean required, Versions versions) {}

    record Scan(String path, String mode, Pattern regex) {}

    static final Map<String, String> BUILTIN = Map.ofEntries(
            Map.entry("int", "-?[0-9]+"), Map.entry("uint", "[0-9]+"), Map.entry("long", "-?[0-9]+"),
            Map.entry("hex", "[0-9a-f]+"), Map.entry("hex8", "[0-9a-f]{8}"), Map.entry("hex16", "[0-9a-f]{16}"),
            Map.entry("sha256", "[0-9a-f]{64}"), Map.entry("bits32", "[0-9a-f]{1,8}"),
            Map.entry("bits64", "[0-9a-f]{1,16}"), Map.entry("bool01", "[01]"), Map.entry("bool", "true|false"),
            Map.entry("token", "[^ ]+"), Map.entry("text", ".*"), Map.entry("path", "[^ ]+"),
            Map.entry("dash", "-"));

    final Path source;
    String id;
    String status = "stable";
    final List<Integer> versions = new ArrayList<>();
    Kind kind;
    String header;
    String versionKey;
    String versionTemplate;
    Integer fixedVersion;
    boolean comments;
    boolean handEdited;
    long sampleOver = 524_288;
    final List<String> docs = new ArrayList<>();
    final List<String> evidence = new ArrayList<>();
    final List<Scan> scans = new ArrayList<>();
    final Map<String, String> types = new LinkedHashMap<>();
    final Map<String, List<String>> enums = new LinkedHashMap<>();
    final Map<String, String> params = new LinkedHashMap<>();
    final List<Line> lines = new ArrayList<>();
    final List<Key> keys = new ArrayList<>();

    private ContractSchema(Path source) { this.source = source; }

    static List<ContractSchema> readAll(Path root) throws IOException { return readAll(root, List.of()); }

    /** Every schema, or only the named formats when {@code only} is not empty. */
    static List<ContractSchema> readAll(Path root, List<String> only) throws IOException {
        List<ContractSchema> all = new ArrayList<>();
        try (Stream<Path> stream = Files.list(root.resolve("contracts/formats"))) {
            for (Path path : stream.sorted().toList()) {
                String name = path.getFileName().toString();
                if (name.endsWith(".format") && (only.isEmpty() || only.contains(name.replace(".format", ""))))
                    all.add(read(path));
            }
        }
        if (all.isEmpty()) throw new IllegalStateException("no schemas under contracts/formats");
        return all;
    }

    static ContractSchema read(Path path) throws IOException {
        ContractSchema schema = new ContractSchema(path);
        List<String> text = Files.readAllLines(path, StandardCharsets.UTF_8);
        String file = path.getFileName().toString();
        List<Field> fields = null;
        for (int number = 1; number <= text.size(); number++) {
            String raw = text.get(number - 1);
            String statement = raw.stripLeading();
            if (statement.isBlank() || statement.startsWith("#")) continue;
            try {
                if (!raw.startsWith(" ")) fields = schema.statement(statement, number);
                else if (fields == null) throw new IllegalArgumentException("indented field outside a line block");
                else fields.add(field(statement.strip().split(" +")));
            } catch (RuntimeException error) {
                throw new IllegalArgumentException(file + ":" + number + ": " + error.getMessage(), error);
            }
        }
        schema.validate(file);
        return schema;
    }

    /** Applies one unindented statement; returns the field list a new line block opens, else null. */
    private List<Field> statement(String statement, int number) {
        String[] words = statement.split(" +");
        String rest = statement.substring(words[0].length()).strip();
        switch (words[0]) {
            case "format" -> id = one(words);
            case "status" -> status = choice(one(words), "stable", "draft");
            case "versions" -> { for (int i = 1; i < words.length; i++) versions.add(Integer.parseInt(words[i])); }
            case "kind" -> kind = Kind.valueOf(choice(one(words), "lines", "properties", "json").toUpperCase());
            case "header" -> header = rest;
            case "version-key" -> {
                versionKey = words[1];
                versionTemplate = words.length > 2 ? words[2] : "{version}";
            }
            case "fixed-version" -> fixedVersion = Integer.parseInt(one(words));
            case "comments" -> comments = true;
            case "hand-edited" -> handEdited = true;
            case "doc" -> docs.add(one(words));
            case "evidence" -> evidence.add(one(words));
            case "sample-over" -> sampleOver = Long.parseLong(one(words));
            case "writer" -> scans.add(new Scan(words[1], "writer", Pattern.compile(after(statement, 2))));
            case "reader" -> scans.add(new Scan(words[1], choice(words[2], "full", "subset"),
                    Pattern.compile(after(statement, 3))));
            case "type" -> types.put(words[1], slashed(after(statement, 2)));
            case "param" -> params.put(words[1], slashed(after(statement, 2)));
            case "enum" -> enums.put(words[1], List.copyOf(Arrays.asList(words).subList(2, words.length)));
            case "line" -> { return line(words, number); }
            case "key" -> keys.add(key(words));
            default -> throw new IllegalArgumentException("unknown statement " + words[0]);
        }
        return null;
    }

    private List<Field> line(String[] words, int number) {
        String tag = words[1];
        String label = null;
        Versions range = Versions.ALL;
        boolean first = false, last = false, once = false, noscan = false;
        int indent = 0;
        for (int i = 2; i < words.length; i++) {
            String word = words[i];
            if (word.matches("v[0-9][0-9,-]*")) range = Versions.parse(word.substring(1));
            else if (word.equals("first")) first = true;
            else if (word.equals("last")) last = true;
            else if (word.equals("once")) once = true;
            else if (word.equals("noscan")) noscan = true;
            else if (word.equals("indent")) indent = Integer.parseInt(words[++i]);
            else if (label == null && i == 2) label = word;
            else throw new IllegalArgumentException("unknown line flag " + word);
        }
        List<Field> fields = new ArrayList<>();
        lines.add(new Line(tag, label, range, first, last, once, indent, noscan, fields, number));
        return fields;
    }

    private static Field field(String[] words) {
        int index = 0;
        String name = null, literal = null, type = null;
        boolean keyed = false;
        String head = words[index++];
        if (head.length() >= 2 && head.startsWith("'") && head.endsWith("'")) {
            literal = head.substring(1, head.length() - 1);
        } else {
            keyed = head.endsWith("=");
            name = keyed ? head.substring(0, head.length() - 1) : head;
            if (!name.matches("[A-Za-z0-9_.+-]+")) throw new IllegalArgumentException("bad field name " + head);
            if (index >= words.length) throw new IllegalArgumentException("field " + name + " has no type");
            type = words[index++];
        }
        Repeat repeat = Repeat.ONE;
        boolean rest = false;
        Versions range = Versions.ALL;
        for (; index < words.length; index++) {
            switch (words[index]) {
                case "?" -> repeat = Repeat.OPTIONAL;
                case "*" -> repeat = Repeat.STAR;
                case "+" -> repeat = Repeat.PLUS;
                case "..." -> rest = true;
                default -> {
                    if (!words[index].matches("v[0-9][0-9,-]*"))
                        throw new IllegalArgumentException("unknown field modifier " + words[index]);
                    range = Versions.parse(words[index].substring(1));
                }
            }
        }
        return new Field(name, keyed, literal, type, repeat, rest, range);
    }

    private static Key key(String[] words) {
        if (words.length < 4) throw new IllegalArgumentException("key needs <pattern> <type> required|optional");
        Versions range = words.length > 4 ? Versions.parse(words[4].substring(1)) : Versions.ALL;
        return new Key(words[1], words[2], choice(words[3], "required", "optional").equals("required"), range);
    }

    private void validate(String file) {
        if (id == null || !file.equals(id + ".format")) throw new IllegalArgumentException(file + ": format id");
        if (kind == null || versions.isEmpty()) throw new IllegalArgumentException(file + ": kind and versions");
        if (kind == Kind.LINES && header == null && fixedVersion == null)
            throw new IllegalArgumentException(file + ": a lines format needs header or fixed-version");
        if (kind == Kind.PROPERTIES && versionKey == null && fixedVersion == null)
            throw new IllegalArgumentException(file + ": a properties format needs version-key or fixed-version");
        if (kind == Kind.JSON && versionKey == null && fixedVersion == null)
            throw new IllegalArgumentException(file + ": a json format needs version-key or fixed-version");
        if (status.equals("stable") && !handEdited && scans.stream().noneMatch(scan -> scan.mode.equals("writer")))
            throw new IllegalArgumentException(file + ": a stable format names its writer");
        for (Line line : lines) {
            for (Field field : line.fields) if (field.type != null) typeRegex(field.type);
            if (line.tag.equals("-") && !line.fields.isEmpty() && line.fields.get(0).repeat != Repeat.ONE)
                throw new IllegalArgumentException(file + ":" + line.source + ": a tagless line starts with one field");
        }
        for (Key key : keys) typeRegex(key.type);
    }

    /** The Java regex of a field type: a built-in, a named type or enum, an inline /regex/ or a|b list. */
    String typeRegex(String type) {
        if (BUILTIN.containsKey(type)) return BUILTIN.get(type);
        if (types.containsKey(type)) return types.get(type);
        if (enums.containsKey(type)) return alternation(enums.get(type));
        if (type.length() > 1 && type.startsWith("/") && type.endsWith("/"))
            return type.substring(1, type.length() - 1);
        if (type.contains("|")) return alternation(Arrays.asList(type.split("\\|")));
        throw new IllegalArgumentException("unknown type " + type);
    }

    /** Every line tag (or key pattern) this format declares; {@code scanned} leaves out noscan tags. */
    TreeSet<String> tags(boolean scanned) {
        TreeSet<String> tags = new TreeSet<>();
        if (kind != Kind.LINES) {
            for (Key key : keys) tags.add(key.pattern);
            if (versionKey != null) tags.add(versionKey);
            return tags;
        }
        for (Line line : lines) if (!line.tag.equals("-") && !(scanned && line.noscan)) tags.add(line.tag);
        return tags;
    }

    private static String alternation(List<String> values) {
        return String.join("|", values.stream().map(Pattern::quote).toList());
    }

    private static String one(String[] words) {
        if (words.length != 2) throw new IllegalArgumentException(words[0] + " takes one value");
        return words[1];
    }

    private static String choice(String value, String... allowed) {
        if (!Arrays.asList(allowed).contains(value))
            throw new IllegalArgumentException(value + " is not one of " + String.join("|", allowed));
        return value;
    }

    private static String after(String statement, int words) {
        String rest = statement;
        for (int i = 0; i < words; i++) rest = rest.stripLeading().substring(rest.stripLeading().indexOf(' ') + 1);
        return rest.stripLeading();
    }

    private static String slashed(String raw) {
        String text = raw.strip();
        if (text.length() < 2 || !text.startsWith("/") || !text.endsWith("/"))
            throw new IllegalArgumentException("expected /regex/, got " + text);
        String regex = text.substring(1, text.length() - 1);
        Pattern.compile(regex);
        return regex;
    }
}
