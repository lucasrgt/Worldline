import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/** Emits the hook surface as one Java 8 source (lazuli-loader) and one Rust module (lazuli-hooks). */
final class HookEmit {
    private HookEmit() {}

    static String java(HookSurface surface, String pkg) {
        StringBuilder out = new StringBuilder("package " + pkg + ";\n\nimport java.util.List;\n\n");
        out.append("/** Generated from contracts/hooks/surface.idl (status ").append(surface.status)
                .append(", version ").append(surface.version).append("). Do not edit. */\n");
        out.append("public final class HookSurface {\n    private HookSurface() {}\n\n");
        out.append("    /** Stable ids of every event, call and behaviour method, for the coverage test. */\n");
        out.append("    public static final String[] SURFACE = {\n");
        for (String id : surface.surfaceIds()) out.append("        ").append(ContractNames.quote(id)).append(",\n");
        out.append("    };\n");
        surface.handles.forEach((name, doc) -> out.append("\n    /** ").append(text(doc, "Opaque host handle."))
                .append(" */\n    public interface ").append(name).append(" { long handle(); }\n"));
        surface.enums.forEach((name, values) -> out.append("\n    public enum ").append(name).append(" { ")
                .append(values.stream().map(ContractNames::constant).collect(Collectors.joining(", "))).append(" }\n"));
        surface.structs.forEach((name, fields) -> {
            out.append("\n    public static final class ").append(name).append(" {\n");
            for (HookSurface.Param field : fields)
                out.append("        public ").append(javaType(field.type(), false)).append(" ")
                        .append(ContractJava.identifier(field.name())).append(";\n");
            out.append("    }\n");
        });
        out.append("\n    /** Notifications from the host; every method defaults to doing nothing. */\n");
        out.append("    public interface Events {\n");
        for (HookSurface.Member event : surface.events) javaMember(event, true, out);
        out.append("    }\n\n    /** Requests a mod makes of the host; both loaders implement every method. */\n");
        out.append("    public interface Host {\n");
        for (HookSurface.Member call : surface.calls) javaMember(call, false, out);
        out.append("    }\n");
        for (HookSurface.Behavior behavior : surface.behaviors) {
            out.append("\n    /** ").append(text(behavior.doc(), "Callbacks of a registered object."))
                    .append(" Unoverridden methods keep the vanilla behaviour. */\n");
            out.append("    public interface ").append(behavior.name()).append(" {\n");
            for (HookSurface.Member method : behavior.methods()) javaMember(method, true, out);
            out.append("    }\n");
        }
        return out.append("}\n").toString();
    }

    private static void javaMember(HookSurface.Member member, boolean defaults, StringBuilder out) {
        String name = member.kind().equals("event") ? ContractNames.camel("on " + member.name(), false)
                : ContractNames.camel(member.name(), false);
        String returns = member.cancellable() ? "boolean" : javaType(member.returns(), false);
        out.append("        /** ").append(text(member.doc(), member.name())).append(member.cancellable()
                ? " Return false to cancel." : "").append(seeds(member)).append(" */\n        ");
        if (defaults) out.append("default ");
        out.append(returns).append(" ").append(name).append("(").append(member.params().stream()
                .map(p -> javaType(p.type(), false) + " " + ContractJava.identifier(p.name()))
                .collect(Collectors.joining(", "))).append(")");
        if (!defaults) { out.append(";\n"); return; }
        out.append(" { ").append(returns.equals("void") ? "" : "return " + javaDefault(returns) + "; ").append("}\n");
    }

    private static String javaType(String type, boolean boxed) {
        if (type.startsWith("list<")) return "List<" + javaType(inner(type), true) + ">";
        if (type.startsWith("option<")) return javaType(inner(type), true);
        return switch (type) {
            case "bool" -> boxed ? "Boolean" : "boolean";
            case "i32" -> boxed ? "Integer" : "int";
            case "i64" -> boxed ? "Long" : "long";
            case "f32" -> boxed ? "Float" : "float";
            case "f64" -> boxed ? "Double" : "double";
            case "string" -> "String";
            case "bytes" -> "byte[]";
            default -> type;
        };
    }

    private static String javaDefault(String type) {
        return switch (type) {
            case "boolean" -> "false";
            case "int", "long" -> "0";
            case "float" -> "0f";
            case "double" -> "0d";
            default -> "null";
        };
    }

    static String rust(HookSurface surface) {
        StringBuilder out = new StringBuilder("//! Generated from contracts/hooks/surface.idl (status ")
                .append(surface.status).append(", version ").append(surface.version).append("). Do not edit.\n");
        out.append("#![allow(dead_code, unused_variables)]\n\n");
        out.append("/// Stable ids of every event, call and behaviour method, for the coverage test.\n");
        out.append("pub const SURFACE: &[&str] = &[\n");
        for (String id : surface.surfaceIds()) out.append("    ").append(ContractNames.quoteRust(id)).append(",\n");
        out.append("];\n");
        surface.handles.forEach((name, doc) -> out.append("\n/// ").append(text(doc, "Opaque host handle."))
                .append("\n#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Hash)]\npub struct ").append(name)
                .append("(pub u64);\n"));
        surface.enums.forEach((name, values) -> {
            out.append("\n#[derive(Clone, Copy, Debug, Default, PartialEq, Eq, Hash)]\npub enum ").append(name)
                    .append(" {\n");
            for (int i = 0; i < values.size(); i++)
                out.append(i == 0 ? "    #[default]\n" : "").append("    ")
                        .append(ContractNames.camel(values.get(i), true))
                        .append(",\n");
            out.append("}\n");
        });
        surface.structs.forEach((name, fields) -> {
            out.append("\n#[derive(Clone, Debug, Default, PartialEq)]\npub struct ").append(name).append(" {\n");
            for (HookSurface.Param field : fields)
                out.append("    pub ").append(rustName(field.name())).append(": ").append(rustType(field.type(), false))
                        .append(",\n");
            out.append("}\n");
        });
        out.append("\n/// Notifications from the host; every method defaults to doing nothing.\npub trait Events {\n");
        for (HookSurface.Member event : surface.events) rustMember(event, true, out);
        out.append("}\n\n/// Requests a mod makes of the host; both loaders implement every method.\n");
        out.append("pub trait Host {\n");
        for (HookSurface.Member call : surface.calls) rustMember(call, false, out);
        out.append("}\n");
        for (HookSurface.Behavior behavior : surface.behaviors) {
            out.append("\n/// ").append(text(behavior.doc(), "Callbacks of a registered object."))
                    .append(" Unoverridden methods keep the vanilla behaviour.\npub trait ").append(behavior.name())
                    .append(" {\n");
            for (HookSurface.Member method : behavior.methods()) rustMember(method, true, out);
            out.append("}\n");
        }
        return out.toString();
    }

    private static void rustMember(HookSurface.Member member, boolean defaults, StringBuilder out) {
        String name = rustName(member.kind().equals("event") ? "on " + member.name() : member.name());
        String returns = member.cancellable() ? "bool" : rustType(member.returns(), false);
        out.append("    /// ").append(text(member.doc(), member.name())).append(member.cancellable()
                ? " Return false to cancel." : "").append(seeds(member)).append("\n    fn ").append(name)
                .append("(&mut self");
        for (HookSurface.Param param : member.params())
            out.append(", ").append(rustName(param.name())).append(": ").append(rustType(param.type(), true));
        out.append(")").append(returns.equals("()") ? "" : " -> " + returns);
        if (!defaults) { out.append(";\n"); return; }
        out.append(" {").append(returns.equals("()") ? "" : member.cancellable() ? " true " : " Default::default() ")
                .append("}\n");
    }

    private static String rustType(String type, boolean parameter) {
        if (type.startsWith("list<")) return parameter ? "&[" + rustType(inner(type), false) + "]"
                : "Vec<" + rustType(inner(type), false) + ">";
        if (type.startsWith("option<")) return "Option<" + rustType(inner(type), false) + ">";
        return switch (type) {
            case "void" -> "()";
            case "string" -> parameter ? "&str" : "String";
            case "bytes" -> parameter ? "&[u8]" : "Vec<u8>";
            case "bool", "i32", "i64", "f32", "f64" -> type;
            default -> type;
        };
    }

    private static String rustName(String name) {
        String snake = ContractNames.snake(name);
        return ContractRust.RESERVED.contains(snake) ? snake + "_value" : snake;
    }

    private static String inner(String type) { return type.substring(type.indexOf('<') + 1, type.length() - 1); }

    private static String text(String doc, String fallback) { return doc.isEmpty() ? fallback : doc; }

    private static String seeds(HookSurface.Member member) {
        List<String> from = new ArrayList<>(member.from());
        return from.isEmpty() ? "" : " Seeded from " + String.join(", ", from) + ".";
    }
}
