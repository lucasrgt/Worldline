import java.util.ArrayList;
import java.util.List;

/** Emits host handles and one interface per owner so large mod packs stay below classfile limits. */
final class HookCensusEmit {
    private HookCensusEmit() {}

    static String java(HookCensus census) {
        StringBuilder out = new StringBuilder("package lazuli.loader.hooks;\n\npublic final class CensusHooks {\n"
                + "    private CensusHooks() {}\n    public interface Ref { long handle(); }\n");
        for (var group : census.groups().entrySet()) {
            out.append("    public interface ").append(group.getKey()).append(" {\n");
            for (var b : group.getValue()) {
                out.append("        ").append(javaType(b.result())).append(' ').append(b.name()).append('(');
                List<String> params = new ArrayList<>();
                for (int i=0; i<b.params().size(); i++) params.add(javaType(b.params().get(i)) + " arg" + i);
                out.append(String.join(", ", params)).append(");\n");
            }
            out.append("    }\n");
        }
        return out.append("}\n").toString();
    }

    static String rust(HookCensus census) {
        StringBuilder out = new StringBuilder("/// Opaque object, array or class reference in the host.\n"
                + "#[derive(Clone, Copy, Debug, PartialEq, Eq)]\npub struct Ref(pub u64);\n");
        for (var group : census.groups().entrySet()) {
            out.append("pub trait ").append(group.getKey()).append(" {\n");
            for (var b : group.getValue()) {
                out.append("    fn ").append(b.name()).append("(&mut self");
                for (int i=0; i<b.params().size(); i++)
                    out.append(", arg").append(i).append(": ").append(rustType(b.params().get(i)));
                out.append(')');
                if (!b.result().equals("void")) out.append(" -> ").append(rustType(b.result()));
                out.append(";\n");
            }
            out.append("}\n");
        }
        return out.toString();
    }

    private static String javaType(String value) { return value.equals("ref") ? "Ref" : value; }

    private static String rustType(String value) {
        return switch (value) {
            case "ref" -> "Ref";
            case "boolean" -> "bool";
            case "byte" -> "i8";
            case "char" -> "u16";
            case "short" -> "i16";
            case "int" -> "i32";
            case "long" -> "i64";
            case "float" -> "f32";
            case "double" -> "f64";
            default -> throw new IllegalArgumentException("invalid hook data type " + value);
        };
    }
}
