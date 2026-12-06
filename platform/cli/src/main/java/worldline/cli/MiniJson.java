package worldline.cli;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Minimal zero-dependency JSON parser and formatter for lock, manifest and Doctor reports. */
final class MiniJson {
    private final String text;
    private int at;

    private MiniJson(String text) { this.text = text; }

    static Object parse(String text) {
        MiniJson parser = new MiniJson(text);
        Object value = parser.value();
        parser.spaces();
        if (parser.at < text.length()) throw parser.fail("unexpected trailing content");
        return value;
    }

    static Map<String, Object> parseObject(String text) {
        Object parsed = parse(text);
        if (!(parsed instanceof Map<?, ?> raw)) throw new IllegalArgumentException("expected JSON object");
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) out.put(String.valueOf(entry.getKey()), entry.getValue());
        return Collections.unmodifiableMap(out);
    }

    static String format(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 0);
        return out.append('\n').toString();
    }

    private static void write(StringBuilder out, Object value, int indent) {
        if (value == null) { out.append("null"); return; }
        if (value instanceof Boolean || value instanceof Number) { out.append(value); return; }
        if (value instanceof String) { quote(out, (String) value); return; }
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) { out.append("{}"); return; }
            out.append("{\n"); int idx = 0;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (idx++ > 0) out.append(",\n");
                pad(out, indent + 2);
                quote(out, String.valueOf(e.getKey()));
                out.append(": ");
                write(out, e.getValue(), indent + 2);
            }
            out.append('\n'); pad(out, indent); out.append('}'); return;
        }
        if (value instanceof List<?> list) {
            if (list.isEmpty()) { out.append("[]"); return; }
            out.append("[\n");
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) out.append(",\n");
                pad(out, indent + 2);
                write(out, list.get(i), indent + 2);
            }
            out.append('\n'); pad(out, indent); out.append(']'); return;
        }
        quote(out, String.valueOf(value));
    }

    private static void pad(StringBuilder out, int spaces) {
        for (int i = 0; i < spaces; i++) out.append(' ');
    }

    private static void quote(StringBuilder out, String text) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
                    else out.append(c);
                }
            }
        }
        out.append('"');
    }

    private Object value() {
        spaces();
        if (at >= text.length()) throw fail("unexpected end of JSON");
        char ch = text.charAt(at);
        return switch (ch) {
            case '{' -> object();
            case '[' -> array();
            case '"' -> string();
            case 't' -> literal("true", Boolean.TRUE);
            case 'f' -> literal("false", Boolean.FALSE);
            case 'n' -> literal("null", null);
            default -> {
                if (ch == '-' || (ch >= '0' && ch <= '9')) yield number();
                throw fail("unexpected character '" + ch + "'");
            }
        };
    }

    private Map<String, Object> object() {
        expect('{'); Map<String, Object> map = new LinkedHashMap<>(); spaces();
        if (peek() == '}') { at++; return Collections.unmodifiableMap(map); }
        while (true) {
            spaces(); String key = string(); spaces(); expect(':');
            map.put(key, value()); spaces();
            if (peek() == ',') { at++; continue; }
            if (peek() == '}') { at++; return Collections.unmodifiableMap(map); }
            throw fail("expected ',' or '}' in object");
        }
    }

    private List<Object> array() {
        expect('['); List<Object> items = new ArrayList<>(); spaces();
        if (peek() == ']') { at++; return Collections.unmodifiableList(items); }
        while (true) {
            items.add(value()); spaces();
            if (peek() == ',') { at++; continue; }
            if (peek() == ']') { at++; return Collections.unmodifiableList(items); }
            throw fail("expected ',' or ']' in array");
        }
    }

    private String string() {
        expect('"'); StringBuilder out = new StringBuilder();
        while (at < text.length()) {
            char ch = text.charAt(at++);
            if (ch == '"') return out.toString();
            if (ch != '\\') { out.append(ch); continue; }
            if (at >= text.length()) throw fail("unterminated escape");
            char esc = text.charAt(at++);
            switch (esc) {
                case '"', '\\', '/' -> out.append(esc);
                case 'b' -> out.append('\b');
                case 'f' -> out.append('\f');
                case 'n' -> out.append('\n');
                case 'r' -> out.append('\r');
                case 't' -> out.append('\t');
                case 'u' -> {
                    if (at + 4 > text.length()) throw fail("short unicode escape");
                    out.append((char) Integer.parseInt(text.substring(at, at + 4), 16));
                    at += 4;
                }
                default -> throw fail("invalid escape \\" + esc);
            }
        }
        throw fail("unterminated string");
    }

    private Number number() {
        int start = at;
        if (peek() == '-') at++;
        while (at < text.length() && Character.isDigit(text.charAt(at))) at++;
        boolean fp = false;
        if (peek() == '.') { fp = true; at++; while (at < text.length() && Character.isDigit(text.charAt(at))) at++; }
        if (peek() == 'e' || peek() == 'E') {
            fp = true; at++; if (peek() == '+' || peek() == '-') at++;
            while (at < text.length() && Character.isDigit(text.charAt(at))) at++;
        }
        String raw = text.substring(start, at);
        if (fp) return Double.valueOf(raw);
        return Long.valueOf(raw);
    }

    private Object literal(String word, Object value) {
        if (!text.startsWith(word, at)) throw fail("expected " + word);
        at += word.length(); return value;
    }

    private void spaces() { while (at < text.length() && Character.isWhitespace(text.charAt(at))) at++; }
    private char peek() { return at < text.length() ? text.charAt(at) : '\0'; }
    private void expect(char expected) {
        if (peek() != expected) throw fail("expected '" + expected + "'");
        at++;
    }
    private IllegalArgumentException fail(String message) {
        return new IllegalArgumentException(message + " at offset " + at);
    }
}
