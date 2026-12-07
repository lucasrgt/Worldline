package worldline.projectconfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Strict TOML subset: {@code [table]} headers, bare and quoted keys, basic and literal strings, decimal integers,
 * booleans, single-type arrays and single-line inline tables. Anything else fails with the file and line.
 */
public final class TomlDocument {
    private final String source;
    private final Map<String, Object> values = new LinkedHashMap<String, Object>();
    private final Map<String, Map<String, Object>> tableValues = new LinkedHashMap<String, Map<String, Object>>();
    private final Map<String, Integer> lines = new LinkedHashMap<String, Integer>();
    private final Map<String, Integer> entryLines = new LinkedHashMap<String, Integer>();
    private final Set<String> tables = new LinkedHashSet<String>();
    private String text;
    private int at, line = 1;

    private TomlDocument(String source) { this.source = source; }

    /** Parses {@code text}; {@code source} names the file in error messages. */
    public static TomlDocument parse(String source, String text) {
        TomlDocument document = new TomlDocument(source);
        document.text = text.startsWith("﻿") ? text.substring(1) : text;
        document.document();
        document.text = null;
        return document;
    }

    /** Reads and parses one UTF-8 file. */
    public static TomlDocument read(Path path) throws IOException {
        return parse(path.toString(), new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
    }

    /** Values by dotted name ({@code table.key}): String, Long, Boolean, List or Map. */
    public Map<String, Object> values() { return Collections.unmodifiableMap(values); }
    /** Entries assigned directly inside {@code [table]}, keyed by local key (including quoted keys). */
    public Map<String, Object> tableValues(String table) {
        Map<String, Object> found = tableValues.get(table);
        return found == null ? Collections.<String, Object>emptyMap() : Collections.unmodifiableMap(found);
    }
    /** Every table header, in file order. */
    public Set<String> tables() { return Collections.unmodifiableSet(tables); }
    /** The line that assigned {@code key}, or 0. */
    public int line(String key) { Integer value = lines.get(key); return value == null ? 0 : value; }
    /** The line that assigned {@code localKey} inside {@code [table]}, or 0. */
    public int line(String table, String localKey) {
        Integer value = entryLines.get(table + '\0' + localKey);
        return value == null ? 0 : value;
    }
    public String source() { return source; }

    private void document() {
        String table = "";
        while (true) {
            blank(true);
            if (at >= text.length()) return;
            if (peek() == '[') { table = header(); continue; }
            int start = line; String key = key("key");
            if (peek() == '.') fail("dotted keys are not supported; use a [table] header");
            spaces(); expect('='); spaces();
            Object value = value(); endOfLine();
            String full = table.isEmpty() ? key : table + "." + key;
            Map<String, Object> entries = tableValues.get(table);
            if (entries != null && entries.containsKey(key) || values.containsKey(full) || tables.contains(full))
                fail(start, "duplicate key " + full);
            if (entries == null) {
                entries = new LinkedHashMap<String, Object>(); tableValues.put(table, entries);
            }
            entries.put(key, value); values.put(full, value);
            lines.put(full, start); entryLines.put(table + '\0' + key, start);
        }
    }

    private String header() {
        expect('[');
        if (peek() == '[') fail("arrays of tables are not supported");
        spaces(); StringBuilder name = new StringBuilder(bareKey("table name"));
        while (peek() == '.') { at++; name.append('.').append(bareKey("table name")); }
        spaces(); expect(']'); endOfLine();
        String table = name.toString();
        if (!tables.add(table) || values.containsKey(table)) fail("duplicate table [" + table + "]");
        return table;
    }

    private String key(String what) {
        if (peek() == '"') return basicString();
        if (peek() == '\'') return literalString();
        return bareKey(what);
    }

    private String bareKey(String what) {
        int start = at;
        while (at < text.length() && (Character.isLetterOrDigit(peek()) && peek() < 128
                || peek() == '_' || peek() == '-')) at++;
        if (start == at) fail("expected a " + what + " made of letters, digits, '_' or '-'");
        return text.substring(start, at);
    }

    private Object value() {
        char first = peek();
        if (first == '"') return basicString();
        if (first == '\'') return literalString();
        if (first == '[') return array();
        if (first == '{') return inlineTable();
        if (text.startsWith("true", at)) { at += 4; return Boolean.TRUE; }
        if (text.startsWith("false", at)) { at += 5; return Boolean.FALSE; }
        if (first == '+' || first == '-' || first >= '0' && first <= '9') return integer();
        throw fail("expected a string, integer, boolean, array or inline table");
    }

    private Map<String, Object> inlineTable() {
        expect('{'); Map<String, Object> map = new LinkedHashMap<String, Object>();
        spaces();
        if (peek() == '}') { at++; return Collections.unmodifiableMap(map); }
        while (true) {
            spaces(); String entryKey = key("key");
            if (map.containsKey(entryKey)) fail("duplicate key " + entryKey + " in inline table");
            spaces(); expect('='); spaces();
            Object item = value();
            if (item instanceof Map) fail("nested inline tables are not supported");
            map.put(entryKey, item); spaces();
            if (peek() == ',') { at++; spaces(); }
            else if (peek() == '}') { at++; return Collections.unmodifiableMap(map); }
            else fail("expected ',' or '}' in inline table");
        }
    }

    private List<Object> array() {
        expect('['); List<Object> items = new ArrayList<Object>();
        while (true) {
            blank(true);
            if (peek() == ']') { at++; return items; }
            Object item = value();
            if (item instanceof List) fail("nested arrays are not supported");
            if (!items.isEmpty() && items.get(0).getClass() != item.getClass())
                fail("array items must all have the same type");
            items.add(item); blank(true);
            if (peek() == ',') at++;
            else if (peek() != ']') fail("expected ',' or ']' in array");
        }
    }

    private Long integer() {
        int start = at;
        if (peek() == '+' || peek() == '-') at++;
        int digits = at;
        while (at < text.length() && (Character.isDigit(peek()) || peek() == '_')) at++;
        String raw = text.substring(digits, at);
        if (raw.isEmpty() || raw.startsWith("_") || raw.endsWith("_") || raw.contains("__"))
            fail("invalid integer");
        if (at < text.length() && ".eE:-".indexOf(peek()) >= 0)
            fail("floats, dates and times are not supported");
        String number = raw.replace("_", "");
        if (number.length() > 1 && number.startsWith("0")) fail("integers cannot have leading zeros");
        try { return Long.valueOf(text.substring(start, digits) + number); }
        catch (NumberFormatException error) { throw fail("integer out of range"); }
    }

    private String literalString() {
        expect('\''); int start = at;
        while (at < text.length() && peek() != '\'') {
            if (peek() == '\n') fail("strings cannot span lines");
            at++;
        }
        expect('\''); return text.substring(start, at - 1);
    }

    private String basicString() {
        expect('"'); StringBuilder value = new StringBuilder();
        while (true) {
            if (at >= text.length() || peek() == '\n') throw fail("unterminated string");
            char next = text.charAt(at++);
            if (next == '"') return value.toString();
            if (next < 0x20 && next != '\t' || next == 0x7f) fail("control characters must be escaped");
            if (next != '\\') { value.append(next); continue; }
            if (at >= text.length()) throw fail("unterminated string");
            char escape = text.charAt(at++);
            switch (escape) {
                case 'b': value.append('\b'); break;
                case 't': value.append('\t'); break;
                case 'n': value.append('\n'); break;
                case 'f': value.append('\f'); break;
                case 'r': value.append('\r'); break;
                case '"': value.append('"'); break;
                case '\\': value.append('\\'); break;
                case 'u': value.appendCodePoint(hex(4)); break;
                case 'U': value.appendCodePoint(hex(8)); break;
                default: fail("invalid escape \\" + escape);
            }
        }
    }

    private int hex(int length) {
        if (at + length > text.length()) fail("short unicode escape");
        String digits = text.substring(at, at + length); at += length;
        try {
            int code = Integer.parseInt(digits, 16);
            if (Character.isValidCodePoint(code) && (code < 0xD800 || code > 0xDFFF)) return code;
        } catch (NumberFormatException ignored) { /* reported below */ }
        throw fail("invalid unicode escape");
    }

    private void endOfLine() {
        spaces();
        if (at < text.length() && peek() == '#') comment();
        if (at < text.length() && peek() == '\r') at++;
        if (at < text.length() && peek() != '\n') fail("expected the end of the line");
    }

    private void blank(boolean newlines) {
        while (at < text.length()) {
            char next = peek();
            if (next == ' ' || next == '\t' || next == '\r') at++;
            else if (next == '\n' && newlines) { at++; line++; }
            else if (next == '#') comment();
            else return;
        }
    }

    private void comment() {
        while (at < text.length() && peek() != '\n') {
            char next = peek();
            if (next < 0x20 && next != '\t' && next != '\r') fail("control characters are not allowed");
            at++;
        }
    }

    private void spaces() { while (at < text.length() && (peek() == ' ' || peek() == '\t')) at++; }
    private char peek() { return at < text.length() ? text.charAt(at) : '\0'; }
    private void expect(char wanted) {
        if (peek() != wanted) fail("expected '" + wanted + "'");
        at++;
    }
    private IllegalArgumentException fail(String message) { return fail(line, message); }
    private IllegalArgumentException fail(int where, String message) {
        throw new IllegalArgumentException(source + ":" + where + ": " + message);
    }
}
