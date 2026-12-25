package org.lazuria.playtest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The names that one file gives to the slots, tanks and energy port of a machine. */
final class MachineMap {
    private static final Pattern TABLE = Pattern.compile("\\[([a-z]+)]\\s*(#.*)?");
    private static final Pattern LINE = Pattern.compile("([a-z][a-z0-9_]*)\\s*=\\s*"
            + "(\\[[^]]*]|\"[^\"]*\"|[^#\\s]+)\\s*(#.*)?");
    final String file;
    final List<String> blocks = new ArrayList<>();
    private final Map<String, Map<String, int[]>> tables = new LinkedHashMap<>();

    private MachineMap(String file) {
        this.file = file;
        for (String table : new String[] {"slots", "tanks", "gases", "energy"})
            tables.put(table, new LinkedHashMap<>());
    }

    static MachineMap parse(String file, List<String> lines) {
        MachineMap map = new MachineMap(file);
        String table = "";
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            try {
                Matcher header = TABLE.matcher(line), entry = LINE.matcher(line);
                if (header.matches()) table = map.table(header.group(1));
                else if (entry.matches()) map.add(table, entry.group(1), entry.group(2));
                else throw new IllegalArgumentException("expected [table] or key = value, found " + line);
            } catch (IllegalArgumentException failure) {
                throw new IllegalStateException("machine map " + file + ":" + (index + 1) + ": "
                        + failure.getMessage(), failure);
            }
        }
        if (map.blocks.isEmpty()) throw new IllegalStateException("machine map " + file + ": block is missing");
        return map;
    }

    private String table(String name) {
        if (tables.containsKey(name)) return name;
        throw new IllegalArgumentException("unknown table [" + name + "]; the tables are " + names(tables));
    }

    private void add(String table, String key, String value) {
        if (table.isEmpty()) {
            if (!key.equals("block")) throw new IllegalArgumentException("unknown key " + key + "; only block stands "
                    + "before the tables");
            if (!blocks.isEmpty()) throw new IllegalArgumentException("block is set twice");
            for (String block : values(value)) {
                if (!block.matches("\"[^\":]+:[^\"]+\"")) throw new IllegalArgumentException(
                        "block must be \"modid:name\", not " + block);
                blocks.add(block.substring(1, block.length() - 1));
            }
            return;
        }
        if (table.equals("energy") && !key.equals("port"))
            throw new IllegalArgumentException("unknown key energy." + key + "; the key is port");
        String[] values = values(value);
        if (value.startsWith("[") && !table.equals("slots"))
            throw new IllegalArgumentException(table + "." + key + " must be a number");
        int[] numbers = new int[values.length];
        for (int index = 0; index < values.length; index++) {
            if (!values[index].matches("[0-9]{1,4}")) throw new IllegalArgumentException(table + "." + key
                    + " must be a number" + (table.equals("slots") ? " or a list of them" : "") + ", not " + value);
            numbers[index] = Integer.parseInt(values[index]);
            if (table.equals("slots")) for (Map.Entry<String, int[]> other : tables.get(table).entrySet())
                for (int taken : other.getValue()) if (taken == numbers[index]) throw new IllegalArgumentException(
                        "slot " + taken + " is " + other.getKey() + " and " + key);
        }
        if (tables.get(table).put(key, numbers) != null)
            throw new IllegalArgumentException(table + "." + key + " is set twice");
    }

    private static String[] values(String value) {
        if (!value.startsWith("[")) return new String[] {value};
        String inside = value.substring(1, value.length() - 1).trim();
        if (inside.isEmpty()) throw new IllegalArgumentException("a list needs a value");
        return inside.split("\\s*,\\s*");
    }

    private static String names(Map<String, ?> table) {
        return table.isEmpty() ? "none" : String.join(", ", table.keySet());
    }

    /** The names in one table, in the order of the file. */
    Iterable<String> names(String table) { return Collections.unmodifiableSet(tables.get(table).keySet()); }

    /** A slot by its role; {@code index} is -1 when the test gave none. */
    int slot(String block, String role, int index) {
        int[] group = numbers("slots", "slot", block, role);
        if (index < 0 && group.length > 1) throw new IllegalArgumentException("slot \"" + role + "\" of " + block
                + " is " + group.length + " slots; name one, such as slot(\"" + role + "\", 0)");
        if (index >= group.length) throw new IllegalArgumentException(block + " has no slot \"" + role + "\" " + index
                + "; it has " + group.length);
        return group[Math.max(index, 0)];
    }

    int port(String table, String kind, String block, String name) { return numbers(table, kind, block, name)[0]; }

    /** The energy port, which is the first one unless the file says otherwise. */
    int energy() { return tables.get("energy").isEmpty() ? 0 : tables.get("energy").get("port")[0]; }

    private int[] numbers(String table, String kind, String block, String name) {
        int[] numbers = tables.get(table).get(name);
        if (numbers == null) throw new IllegalArgumentException(block + " has no " + kind + " \"" + name + "\"; "
                + (table.equals("gases") ? "gas tanks" : table) + ": " + names(tables.get(table)));
        return numbers;
    }
}
