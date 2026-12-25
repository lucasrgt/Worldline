import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Emits a Java 8 constants class and parser skeleton for one format schema. */
final class ContractJava {
    private static final Set<String> RESERVED = Set.of("abstract", "assert", "boolean", "break", "byte", "case",
            "catch", "char", "class", "const", "continue", "default", "do", "double", "else", "enum", "extends",
            "final", "finally", "float", "for", "goto", "if", "implements", "import", "instanceof", "int",
            "interface", "long", "native", "new", "package", "private", "protected", "public", "return", "short",
            "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws", "transient", "try",
            "void", "volatile", "while", "true", "false", "null", "record", "var", "block");

    private ContractJava() {}

    static String className(ContractSchema schema) { return ContractNames.camel(schema.id, true) + "Format"; }

    static String emit(ContractSchema schema, String pkg) {
        StringBuilder out = new StringBuilder();
        out.append("package ").append(pkg).append(";\n\n");
        out.append("import java.util.ArrayList;\nimport java.util.Collections;\nimport java.util.List;\n");
        out.append("import java.util.Properties;\nimport java.util.regex.Matcher;\n");
        out.append("import java.util.regex.Pattern;\n\n");
        out.append("/** Generated from contracts/formats/").append(schema.id).append(".format (status ")
                .append(schema.status).append("). Do not edit: change the schema and regenerate. */\n");
        out.append("public final class ").append(className(schema)).append(" {\n");
        out.append("    public static final String ID = ").append(ContractNames.quote(schema.id)).append(";\n");
        out.append("    public static final int[] VERSIONS = {").append(schema.versions.stream()
                .map(String::valueOf).collect(Collectors.joining(", "))).append("};\n");
        out.append("    public static final String HEADER = ")
                .append(schema.header == null ? "null" : ContractNames.quote(schema.header)).append(";\n");
        out.append("    public static final String VERSION_KEY = ")
                .append(schema.versionKey == null ? "null" : ContractNames.quote(schema.versionKey)).append(";\n");
        Set<String> constants = new LinkedHashSet<>();
        for (String tag : schema.tags(false)) {
            String name = (schema.kind == ContractSchema.Kind.LINES ? "TAG_" : "KEY_") + ContractNames.constant(tag);
            if (constants.add(name))
                out.append("    public static final String ").append(name).append(" = ")
                        .append(ContractNames.quote(tag)).append(";\n");
        }
        out.append("\n    private ").append(className(schema)).append("() {}\n");
        if (schema.kind == ContractSchema.Kind.LINES) lines(schema, out); else properties(schema, out);
        return out.append("}\n").toString();
    }

    private static void lines(ContractSchema schema, StringBuilder out) {
        List<String> blocks = ContractNames.blockNames(schema);
        out.append("\n    /** One parsed line: its block and the raw value of each field (null when absent). */\n");
        out.append("    public static final class Record {\n        public final String block;\n");
        out.append("        public final List<String> values;\n");
        out.append("        Record(String block, List<String> values) { this.block = block; this.values = values; }\n");
        out.append("    }\n");
        for (int b = 0; b < schema.lines.size(); b++) typed(schema, schema.lines.get(b), blocks.get(b), out);
        out.append("\n    private static final String[] BLOCKS = {")
                .append(blocks.stream().map(ContractNames::quote).collect(Collectors.joining(", "))).append("};\n");
        out.append("    /** Per block, per version in VERSIONS: the exact line regex, or null outside them. */\n");
        out.append("    private static final Pattern[][] PATTERNS = {\n");
        for (ContractSchema.Line line : schema.lines) {
            List<String> row = new ArrayList<>();
            for (int version : schema.versions)
                row.add(line.versions().has(version) ? "Pattern.compile(" + ContractNames.quote(
                        ContractMatch.lineRegex(schema, line, version, true)) + ")" : "null");
            out.append("        {").append(String.join(", ", row)).append("},\n");
        }
        out.append("    };\n    /** Per block, per field: the key prefix stripped from repeated values, or null. */\n");
        out.append("    private static final String[][] REPEATED = {\n");
        for (ContractSchema.Line line : schema.lines) {
            List<String> row = new ArrayList<>();
            for (ContractSchema.Field field : line.fields())
                row.add(field.repeat() == ContractSchema.Repeat.STAR || field.repeat() == ContractSchema.Repeat.PLUS
                        ? ContractNames.quote(field.keyed() ? field.name() + "=" : "") : "null");
            out.append("        {").append(String.join(", ", row)).append("},\n");
        }
        out.append("    };\n\n");
        out.append("""
                    /** Parses one line of the given version; null when no block describes it. */
                    public static Record parse(String line, int version) {
                        int column = -1;
                        for (int i = 0; i < VERSIONS.length; i++) if (VERSIONS[i] == version) column = i;
                        if (column < 0) return null;
                        for (int b = 0; b < BLOCKS.length; b++) {
                            Pattern pattern = PATTERNS[b][column];
                            if (pattern == null) continue;
                            Matcher matcher = pattern.matcher(line);
                            if (!matcher.matches()) continue;
                            List<String> values = new ArrayList<String>();
                            for (int f = 0; f < REPEATED[b].length; f++) {
                                boolean named = pattern.pattern().contains("(?<g" + f + ">");
                                values.add(named ? matcher.group("g" + f) : null);
                            }
                            return new Record(BLOCKS[b], Collections.unmodifiableList(values));
                        }
                        return null;
                    }

                    /** The values of a repeated field, split on spaces with the key prefix removed. */
                    public static List<String> repeated(Record record, int field) {
                        List<String> out = new ArrayList<String>();
                        String span = record.values.get(field);
                        if (span == null || span.isEmpty()) return out;
                        int block = -1;
                        for (int b = 0; b < BLOCKS.length; b++) if (BLOCKS[b].equals(record.block)) block = b;
                        String prefix = REPEATED[block][field] == null ? "" : REPEATED[block][field];
                        for (String token : span.substring(1).split(" "))
                            out.add(token.startsWith(prefix) ? token.substring(prefix.length()) : token);
                        return out;
                    }
                """);
    }

    private static void typed(ContractSchema schema, ContractSchema.Line line, String block, StringBuilder out) {
        String type = ContractNames.camel(block, true);
        out.append("\n    /** Line {@code ").append(line.tag()).append(line.label() == null ? "" : " " + line.label())
                .append("}. */\n    public static final class ").append(type).append(" {\n");
        List<String> assigns = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        for (int f = 0; f < line.fields().size(); f++) {
            ContractSchema.Field field = line.fields().get(f);
            if (field.literal() != null) continue;
            String name = unique(identifier(field.name()), used);
            boolean many = field.repeat() == ContractSchema.Repeat.STAR || field.repeat() == ContractSchema.Repeat.PLUS;
            out.append("        /** ").append(field.keyed() ? field.name() + "=" : "")
                    .append(field.type().toString().replace("*/", "*&#47;")) // the pattern may end the comment
                    .append(field.repeat() == ContractSchema.Repeat.ONE && field.versions().all(schema.versions)
                            && !field.rest() ? "" : " (may be absent)").append(" */\n");
            out.append("        public final ").append(many ? "List<String> " : "String ").append(name).append(";\n");
            assigns.add("            this." + name + " = " + (many ? "repeated(record, " + f + ")"
                    : "record.values.get(" + f + ")") + ";");
        }
        out.append("        public ").append(type).append("(Record record) {\n");
        assigns.forEach(line2 -> out.append(line2).append("\n"));
        out.append("        }\n    }\n");
    }

    private static void properties(ContractSchema schema, StringBuilder out) {
        out.append("\n    /** Key pattern, type regex, required flag and versions of every key. */\n");
        out.append("    private static final String[][] KEYS = {\n");
        ContractMatch match = new ContractMatch(schema);
        for (ContractSchema.Key key : schema.keys) {
            String versions = schema.versions.stream().filter(key.versions()::has).map(String::valueOf)
                    .collect(Collectors.joining(","));
            out.append("        {").append(ContractNames.quote(match.keyRegex(key.pattern()))).append(", ")
                    .append(ContractNames.quote(schema.typeRegex(key.type()))).append(", ")
                    .append(ContractNames.quote(key.required() && !key.pattern().contains("{")
                            ? "required" : "optional"))
                    .append(", ").append(ContractNames.quote("," + versions + ",")).append("},\n");
        }
        out.append("    };\n\n");
        out.append("""
                    /** Every problem of a properties file of the given version against the schema. */
                    public static List<String> validate(Properties properties, int version) {
                        List<String> problems = new ArrayList<String>();
                        String marker = "," + version + ",";
                        for (String key : properties.stringPropertyNames()) {
                            if (key.equals(VERSION_KEY)) continue;
                            String[] match = null;
                            for (String[] entry : KEYS)
                                if (entry[3].contains(marker) && key.matches(entry[0])) { match = entry; break; }
                            if (match == null) problems.add("key " + key + " is not described");
                            else if (!Pattern.compile(match[1], Pattern.DOTALL)
                                    .matcher(properties.getProperty(key)).matches())
                                problems.add("key " + key + " has a bad value");
                        }
                        for (String[] entry : KEYS)
                            if (entry[2].equals("required") && entry[3].contains(marker)
                                    && properties.getProperty(literal(entry[0])) == null)
                                problems.add("required key " + entry[0] + " is missing");
                        return problems;
                    }

                    private static String literal(String regex) {
                        return regex.replace("\\\\Q", "").replace("\\\\E", "");
                    }
                """);
    }

    static String identifier(String name) {
        String id = ContractNames.camel(name, false);
        return RESERVED.contains(id) ? id + "Value" : id;
    }

    private static String unique(String name, Set<String> used) {
        String result = name;
        for (int i = 2; !used.add(result); i++) result = name + i;
        return result;
    }
}
