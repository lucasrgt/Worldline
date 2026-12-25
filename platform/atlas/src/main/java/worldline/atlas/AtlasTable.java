package worldline.atlas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads a tab-separated table whose first line that is not a comment names the columns. */
final class AtlasTable {
    private AtlasTable() {}

    static List<Row> read(Path path) throws IOException {
        String[] header = null;
        List<Row> rows = new ArrayList<Row>();
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            if (line.trim().isEmpty() || line.startsWith("#")) continue;
            String[] values = line.split("\t", -1);
            if (header == null) { header = values; continue; }
            if (values.length != header.length) throw new IllegalArgumentException("TSV width " + path);
            Map<String, String> fields = new LinkedHashMap<String, String>();
            for (int field = 0; field < header.length; field++) fields.put(header[field], values[field]);
            rows.add(new Row(fields));
        }
        if (header == null) throw new IllegalArgumentException("empty TSV " + path);
        return rows;
    }

    static final class Row {
        private final Map<String, String> fields;
        Row(Map<String, String> fields) { this.fields = fields; }
        String get(String key) {
            String value = fields.get(key); return value == null ? "" : value;
        }
        boolean has(String key) { return fields.containsKey(key); }
        int number(String key) { return Integer.parseInt(get(key)); }
    }
}
