import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Identifier and literal spelling shared by the Java and Rust emitters. */
final class ContractNames {
    private ContractNames() {}

    /** Readable words of a tag or field name: {@code c+} is "c plus", {@code te-} is "te minus". */
    static List<String> words(String text) {
        String spelled = text.replace("+", " plus ").replace("@", " at ").replace("#", " hash ")
                .replaceAll("-$", " minus ").replaceAll("-(?=[0-9])", " minus ").replaceAll("^-", " minus ");
        List<String> words = new ArrayList<>();
        for (String word : spelled.split("[^A-Za-z0-9]+")) {
            if (word.isEmpty()) continue;
            for (String part : word.split("(?<=[a-z0-9])(?=[A-Z])")) words.add(part.toLowerCase());
        }
        if (words.isEmpty()) words.add("line");
        if (Character.isDigit(words.get(0).charAt(0))) words.add(0, "n");
        return words;
    }

    static String camel(String text, boolean upper) {
        StringBuilder out = new StringBuilder();
        for (String word : words(text)) {
            boolean capital = upper || out.length() > 0;
            out.append(capital ? Character.toUpperCase(word.charAt(0)) + word.substring(1) : word);
        }
        return out.toString();
    }

    static String snake(String text) { return String.join("_", words(text)); }

    static String constant(String text) { return snake(text).toUpperCase(); }

    /** One unique name per line block: its label, else its tag, numbered when tags repeat. */
    static List<String> blockNames(ContractSchema schema) {
        List<String> names = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (ContractSchema.Line line : schema.lines) {
            String base = line.tag().equals("-") ? "entry" : line.tag();
            if (line.label() != null) base = base + " " + line.label();
            String name = snake(base);
            String unique = name;
            for (int i = 2; !used.add(unique); i++) unique = name + "_" + i;
            names.add(unique);
        }
        return names;
    }

    /** A double-quoted Java literal. */
    static String quote(String text) { return quote(text, false); }

    /** A double-quoted Rust literal. */
    static String quoteRust(String text) { return quote(text, true); }

    private static String quote(String text, boolean rust) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : text.toCharArray()) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20 || c > 0x7e) out.append(String.format(rust ? "\\u{%x}" : "\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        return out.append('"').toString();
    }
}
