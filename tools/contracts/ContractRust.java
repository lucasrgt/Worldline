import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Emits a Rust module with constants, spec tables and a parser skeleton for one format schema. */
final class ContractRust {
    static final Set<String> RESERVED = Set.of("as", "async", "await", "break", "const", "continue", "crate", "do",
            "dyn", "else", "enum", "extern", "false", "final", "fn", "for", "gen", "if", "impl", "in", "let", "loop",
            "macro", "match", "mod", "move", "mut", "override", "priv", "pub", "ref", "return", "self", "static",
            "struct", "super", "trait", "true", "try", "type", "typeof", "unsafe", "unsized", "use", "virtual",
            "where", "while", "yield", "abstract", "become", "box");

    private ContractRust() {}

    static String module(ContractSchema schema) { return ContractNames.snake(schema.id); }

    static String emit(ContractSchema schema) {
        StringBuilder out = new StringBuilder();
        out.append("//! Generated from contracts/formats/").append(schema.id).append(".format (status ")
                .append(schema.status).append("). Do not edit: change the schema and regenerate.\n");
        out.append("#![allow(dead_code)]\n\nuse super::runtime::*;\n\n");
        out.append("pub const ID: &str = ").append(ContractNames.quoteRust(schema.id)).append(";\n");
        out.append("pub const VERSIONS: &[u32] = &[").append(join(schema.versions)).append("];\n");
        out.append("pub const HEADER: Option<&str> = ").append(option(schema.header)).append(";\n");
        out.append("pub const VERSION_KEY: Option<&str> = ").append(option(schema.versionKey)).append(";\n");
        Set<String> constants = new LinkedHashSet<>();
        for (String tag : schema.tags(false)) {
            String name = (schema.kind == ContractSchema.Kind.LINES ? "TAG_" : "KEY_") + ContractNames.constant(tag);
            if (constants.add(name))
                out.append("pub const ").append(name).append(": &str = ").append(ContractNames.quoteRust(tag))
                        .append(";\n");
        }
        if (schema.kind == ContractSchema.Kind.LINES) lines(schema, out); else properties(schema, out);
        return out.toString();
    }

    private static void lines(ContractSchema schema, StringBuilder out) {
        List<String> blocks = ContractNames.blockNames(schema);
        out.append("\npub static BLOCKS: &[BlockSpec] = &[\n");
        for (int b = 0; b < schema.lines.size(); b++) {
            ContractSchema.Line line = schema.lines.get(b);
            out.append("    BlockSpec { tag: ").append(ContractNames.quoteRust(line.tag())).append(", label: ")
                    .append(ContractNames.quoteRust(blocks.get(b))).append(", indent: ").append(line.indent())
                    .append(", versions: &[").append(versions(schema, line.versions())).append("], fields: &[\n");
            for (ContractSchema.Field field : line.fields())
                out.append("        FieldSpec { name: ")
                        .append(ContractNames.quoteRust(field.name() == null ? "" : field.name()))
                        .append(", keyed: ").append(field.keyed()).append(", literal: ").append(option(field.literal()))
                        .append(", value: ").append(value(schema, field.type())).append(", repeat: Repeat::")
                        .append(repeat(field.repeat())).append(", rest: ").append(field.rest())
                        .append(", versions: &[").append(versions(schema, field.versions())).append("] },\n");
            out.append("    ] },\n");
        }
        out.append("];\n");
        List<String> variants = new ArrayList<>();
        for (int b = 0; b < schema.lines.size(); b++)
            variants.add(typed(schema, schema.lines.get(b), blocks.get(b), out));
        out.append("\n/// Every line kind of this format.\n#[derive(Clone, Debug, PartialEq)]\npub enum Line {\n");
        for (String variant : variants) out.append("    ").append(variant).append("(").append(variant).append("),\n");
        out.append("}\n\n/// Parses one line of the given version; `None` when no block describes it.\n");
        out.append("pub fn parse_line(line: &str, version: u32) -> Option<Line> {\n");
        out.append("    for (index, block) in BLOCKS.iter().enumerate() {\n");
        out.append("        if let Some(values) = match_block(block, line, version) {\n");
        out.append("            return Some(match index {\n");
        for (int b = 0; b < variants.size(); b++)
            out.append("                ").append(b).append(" => Line::").append(variants.get(b)).append("(")
                    .append(variants.get(b)).append("::from_values(&values)),\n");
        out.append("                _ => unreachable!(),\n            });\n        }\n    }\n    None\n}\n");
    }

    private static String typed(ContractSchema schema, ContractSchema.Line line, String block, StringBuilder out) {
        String type = ContractNames.camel(block, true);
        out.append("\n/// Line `").append(line.tag()).append(line.label() == null ? "" : " " + line.label())
                .append("`.\n#[derive(Clone, Debug, Default, PartialEq)]\npub struct ").append(type).append(" {\n");
        List<String> assigns = new ArrayList<>();
        Set<String> used = new LinkedHashSet<>();
        for (int f = 0; f < line.fields().size(); f++) {
            ContractSchema.Field field = line.fields().get(f);
            if (field.literal() != null) continue;
            String name = ContractNames.snake(field.name());
            if (RESERVED.contains(name)) name = name + "_value";
            String unique = name;
            for (int i = 2; !used.add(unique); i++) unique = name + "_" + i;
            boolean many = field.repeat() == ContractSchema.Repeat.STAR || field.repeat() == ContractSchema.Repeat.PLUS;
            boolean always = field.repeat() == ContractSchema.Repeat.ONE && !field.rest()
                    && versionsCover(schema, line, field);
            String rustType = many ? "Vec<String>" : always ? "String" : "Option<String>";
            out.append("    /// `").append(field.keyed() ? field.name() + "=" : "").append(field.type()).append("`\n");
            out.append("    pub ").append(unique).append(": ").append(rustType).append(",\n");
            assigns.add("            " + unique + ": " + (many ? "values[" + f + "].clone()"
                    : always ? "first(&values[" + f + "])" : "optional(&values[" + f + "])") + ",");
        }
        out.append("}\n\nimpl ").append(type).append(" {\n    pub fn from_values(values: &[Vec<String>]) -> Self {\n");
        if (assigns.isEmpty()) out.append("        let _ = values;\n        Self {}\n");
        else {
            out.append("        Self {\n");
            assigns.forEach(assign -> out.append(assign).append("\n"));
            out.append("        }\n");
        }
        out.append("    }\n}\n");
        return type;
    }

    private static boolean versionsCover(ContractSchema schema, ContractSchema.Line line, ContractSchema.Field field) {
        return schema.versions.stream().filter(line.versions()::has).allMatch(field.versions()::has);
    }

    private static void properties(ContractSchema schema, StringBuilder out) {
        out.append("\npub static KEYS: &[KeySpec] = &[\n");
        for (ContractSchema.Key key : schema.keys)
            out.append("    KeySpec { pattern: ").append(ContractNames.quoteRust(key.pattern())).append(", value: ")
                    .append(value(schema, key.type())).append(", required: ")
                    .append(key.required() && !key.pattern().contains("{")).append(", versions: &[")
                    .append(versions(schema, key.versions())).append("] },\n");
        out.append("];\n\n/// The spec of a key in the given version, if the schema describes it.\n");
        out.append("pub fn key_spec(key: &str, version: u32) -> Option<&'static KeySpec> {\n");
        out.append("    KEYS.iter()\n");
        out.append("        .find(|spec| in_versions(spec.versions, version) && key_matches(spec.pattern, key))\n");
        out.append("}\n");
    }

    private static String value(ContractSchema schema, String type) {
        if (type == null) return "Value::Token";
        switch (type) {
            case "int", "long": return "Value::Int";
            case "uint": return "Value::Uint";
            case "hex": return "Value::Hex";
            case "hex8": return "Value::HexN(8)";
            case "hex16": return "Value::HexN(16)";
            case "sha256": return "Value::HexN(64)";
            case "bits32": return "Value::BitsN(8)";
            case "bits64": return "Value::BitsN(16)";
            case "bool01": return "Value::Bool01";
            case "bool": return "Value::Bool";
            case "token", "path": return "Value::Token";
            case "text": return "Value::Text";
            case "dash": return "Value::Dash";
            default: break;
        }
        List<String> members = schema.enums.get(type);
        if (members == null && type.contains("|") && !type.startsWith("/")) members = List.of(type.split("\\|"));
        if (members != null)
            return "Value::OneOf(&[" + members.stream().map(ContractNames::quoteRust)
                    .collect(Collectors.joining(", ")) + "])";
        return "Value::Pattern(" + ContractNames.quoteRust(schema.typeRegex(type)) + ")";
    }

    private static String versions(ContractSchema schema, ContractSchema.Versions range) {
        return range.all(schema.versions) ? "" : join(schema.versions.stream().filter(range::has).toList());
    }

    private static String repeat(ContractSchema.Repeat repeat) {
        return switch (repeat) {
            case ONE -> "One";
            case OPTIONAL -> "Optional";
            case STAR -> "Star";
            case PLUS -> "Plus";
        };
    }

    private static String option(String text) {
        return text == null ? "None" : "Some(" + ContractNames.quoteRust(text) + ")";
    }

    private static String join(List<Integer> values) {
        return values.stream().map(String::valueOf).collect(Collectors.joining(", "));
    }
}
