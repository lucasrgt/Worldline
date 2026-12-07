package worldline.projectconfig;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

/** The strict TOML subset: what it reads and what it refuses with a file and a line. */
public final class TomlDocumentTest {
    private TomlDocumentTest() {}

    public static void main(String[] arguments) {
        readsTheSubset();
        refusesEverythingElse();
        writesWhatItReads();
        System.out.println("TomlDocumentTest passed");
    }

    private static void readsTheSubset() {
        Map<String, Object> values = TomlDocument.parse("t.toml", "\uFEFF# comment\n"
                + "game = \"b1.7.3\"   # trailing comment\n"
                + "path = 'C:\\mods\\x.jar'\n"
                + "escaped = \"a\\\"b\\\\c\\n\\u00e9\\U0001F600\"\n"
                + "count = -1_000\nzero = 0\nyes = true\nno = false\n"
                + "empty = []\n"
                + "mods = [\n  \"a.jar\", # first\n  \"b.jar\",\n]\n"
                + "\r\n[runtime]\r\nseed = 173\r\n[profiles.b173-local]\nclientJar = \"x\"\n"
                + "[modpack.order]\n\"better-arrows\" = { after = [\"arrow-fix\"] }\n"
                + "[doctor.allow]\n\"class-overlap:EntityArrow\" = \"kept\"\n").values();
        require(values.get("game").equals("b1.7.3"), "basic string");
        require(values.get("path").equals("C:\\mods\\x.jar"), "literal string keeps backslashes");
        require(values.get("escaped").equals("a\"b\\c\n\u00e9\uD83D\uDE00"), "escapes");
        require(values.get("count").equals(Long.valueOf(-1000)) && values.get("zero").equals(Long.valueOf(0)),
                "integers");
        require(values.get("yes").equals(Boolean.TRUE) && values.get("no").equals(Boolean.FALSE), "booleans");
        require(values.get("empty").equals(Collections.emptyList()), "empty array");
        require(values.get("mods").equals(Arrays.asList("a.jar", "b.jar")), "multi-line array");
        require(values.get("runtime.seed").equals(Long.valueOf(173)), "table key");
        require(values.get("profiles.b173-local.clientJar").equals("x"), "dotted table header");
        Map<?, ?> order = (Map<?, ?>) values.get("modpack.order.better-arrows");
        require(order.get("after").equals(Arrays.asList("arrow-fix")), "inline table");
        TomlDocument doc = TomlDocument.parse("k.toml", "[modpack.config]\n\"a.cfg\" = \"p/a.cfg\"\n");
        require(doc.tableValues("modpack.config").get("a.cfg").equals("p/a.cfg"), "quoted dotted local key");
        require(doc.line("modpack.config", "a.cfg") == 2, "table entry line number");
        require(TomlDocument.parse("e.toml", "").values().isEmpty(), "empty file");
        require(TomlDocument.parse("l.toml", "a = 1\n\nb = 2").line("b") == 3, "line numbers");
    }

    private static void refusesEverythingElse() {
        refuses("a = 1\na = 2\n", "t.toml:2: duplicate key a");
        refuses("[r]\n[r]\n", "duplicate table [r]");
        refuses("a.b = 1\n", "dotted keys are not supported");
        refuses("[[r]]\n", "arrays of tables are not supported");
        refuses("a = 1.5\n", "floats, dates and times are not supported");
        refuses("a = 1979-05-27\n", "dates and times");
        refuses("a = 012\n", "leading zeros");
        refuses("a = 99999999999999999999\n", "out of range");
        refuses("a = \"open\n", "unterminated string");
        refuses("a = \"\\q\"\n", "invalid escape");
        refuses("a = [1, \"x\"]\n", "same type");
        refuses("a = [[1]]\n", "nested arrays");
        refuses("a = { b = 1\n", "expected ',' or '}'");
        refuses("a = { b = 1, b = 2 }\n", "duplicate key b");
        refuses("a = 1 b = 2\n", "t.toml:1: expected the end of the line");
        refuses("= 1\n", "expected a key");
        refuses("a = yes\n", "expected a string");
        refuses("a = [1, 2\n", "expected ',' or ']'");
    }

    private static void writesWhatItReads() {
        for (Object value : new Object[] {"plain", "q\"uote\\back\nline\ttab\u0001", Long.valueOf(-5), Boolean.TRUE,
                Arrays.asList("x", "y\\z"), Collections.emptyList()}) {
            Object read = TomlDocument.parse("w.toml", "v = " + ConfigMigration.format(value) + "\n").values().get("v");
            require(read.equals(value), "round trip of " + value);
        }
    }

    private static void refuses(String text, String message) {
        try { TomlDocument.parse("t.toml", text); }
        catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains(message), "wrong error for " + text + ": " + expected.getMessage());
            return;
        }
        throw new AssertionError("accepted: " + text);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
