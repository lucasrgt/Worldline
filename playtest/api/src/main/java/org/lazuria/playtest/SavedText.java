package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads the data of a block entity as a fixture file writes it: {@code {Items: [{Slot: 0, id: 263}]}}. */
final class SavedText {
    private static final Pattern KEY = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");
    private static final Pattern NUMBER = Pattern.compile("(-?\\d+(\\.\\d+)?)([bsLfd])?");
    private final String text;
    private int at;

    private SavedText(String text) { this.text = text; }

    static Map<String, Object> compound(String text) {
        SavedText reader = new SavedText(text);
        Map<String, Object> values = reader.compound();
        reader.space();
        if (reader.at < text.length()) throw reader.expected("the end of the data");
        return values;
    }

    private Map<String, Object> compound() {
        Map<String, Object> values = new LinkedHashMap<>();
        take('{');
        if (next('}')) return values;
        do {
            String key = match(KEY, "a key").group();
            take(':');
            if (values.put(key, value()) != null) throw new IllegalArgumentException(key + " is written twice");
        } while (next(','));
        take('}');
        return values;
    }

    private List<Object> list() {
        List<Object> values = new ArrayList<>();
        take('[');
        if (next(']')) return values;
        do values.add(value()); while (next(','));
        take(']');
        return values;
    }

    private Object value() {
        space();
        char first = at < text.length() ? text.charAt(at) : ' ';
        return first == '{' ? compound() : first == '[' ? list() : first == '"' ? string() : number();
    }

    private String string() {
        StringBuilder value = new StringBuilder();
        for (at++; at < text.length(); at++) {
            char next = text.charAt(at);
            if (next == '"') { at++; return value.toString(); }
            if (next == '\\' && ++at < text.length()) next = text.charAt(at);
            value.append(next);
        }
        throw expected("a closing quote");
    }

    private Object number() {
        Matcher number = match(NUMBER, "a value");
        String digits = number.group(1), type = number.group(3);
        boolean whole = number.group(2) == null;
        if (type == null) return whole ? (Object) Integer.valueOf(digits) : (Object) Double.valueOf(digits);
        switch (type) {
            case "b": return Byte.valueOf(digits);
            case "s": return Short.valueOf(digits);
            case "L": return Long.valueOf(digits);
            case "f": return Float.valueOf(digits);
            default: return Double.valueOf(digits);
        }
    }

    private Matcher match(Pattern pattern, String name) {
        space();
        Matcher found = pattern.matcher(text).region(at, text.length());
        if (!found.lookingAt()) throw expected(name);
        at = found.end(); return found;
    }

    private void take(char wanted) { if (!next(wanted)) throw expected("'" + wanted + "'"); }

    private boolean next(char wanted) {
        space();
        if (at >= text.length() || text.charAt(at) != wanted) return false;
        at++; return true;
    }

    private void space() { while (at < text.length() && text.charAt(at) == ' ') at++; }

    private IllegalArgumentException expected(String what) {
        return new IllegalArgumentException("expected " + what + " at character " + (at + 1) + " of " + text);
    }
}
