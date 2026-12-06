package worldline.cli;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Reads, writes and checks {@code playtest.lock} for local and downloaded modpack archives. */
final class ModpackLock {
    static final String LOCK_FILE = "playtest.lock";

    record Entry(String id, String source, String url, String sha256, long bytes) {}

    private ModpackLock() {}

    static Path path(Path project) { return project.resolve(LOCK_FILE); }

    static Map<String, Entry> read(Path project) throws Exception {
        Path file = path(project);
        Map<String, Entry> result = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) return result;
        Map<String, Object> root = MiniJson.parseObject(Files.readString(file, StandardCharsets.UTF_8));
        Object schema = root.get("schema");
        if (!Long.valueOf(1L).equals(schema))
            throw new IllegalArgumentException(file + ": unsupported playtest.lock schema " + schema);
        Object rawMods = root.get("mods");
        if (!(rawMods instanceof List<?> list)) return result;
        for (Object item : list) {
            if (!(item instanceof Map<?, ?> map)) continue;
            String id = text(map.get("id")), source = text(map.get("source")),
                    url = text(map.get("url")), sha256 = text(map.get("sha256"));
            long bytes = map.get("bytes") instanceof Number num ? num.longValue() : -1L;
            result.put(id, new Entry(id, source, url, sha256, bytes));
        }
        return result;
    }

    static Path write(Path project, List<Entry> entries) throws Exception {
        List<Entry> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.comparing(Entry::id));
        List<Map<String, Object>> mods = new ArrayList<>();
        for (Entry e : sorted) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", e.id());
            row.put("source", e.source());
            if (!e.url().isEmpty()) row.put("url", e.url());
            row.put("sha256", e.sha256());
            row.put("bytes", e.bytes());
            mods.add(row);
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("schema", 1);
        root.put("mods", mods);
        Path target = path(project);
        Files.writeString(target, MiniJson.format(root), StandardCharsets.UTF_8);
        return target;
    }

    static List<String> verify(Path project, List<ModpackSupport.ResolvedMod> current) throws Exception {
        Map<String, Entry> locked = read(project);
        List<String> problems = new ArrayList<>();
        for (ModpackSupport.ResolvedMod mod : current) {
            Entry prev = locked.get(mod.id());
            if (prev == null) {
                problems.add("Mod added: " + mod.id() + "\n   " + mod.source()
                        + " is not in " + LOCK_FILE + ".\n   Fix: run ./gradlew playtestLock if intended.");
                continue;
            }
            if (!prev.sha256().equals(mod.sha256())) {
                if (!mod.url().isEmpty()) {
                    problems.add("Download changed: " + mod.id() + "\n   " + mod.url()
                            + " served a different file than " + LOCK_FILE
                            + ".\n   Fix: run ./gradlew playtestLock if you meant to update it.");
                } else {
                    problems.add("Mod changed: " + mod.id() + "\n   " + mod.source()
                            + " is not the file in " + LOCK_FILE
                            + ".\n   Fix: run ./gradlew playtestLock if you meant to update it.");
                }
            }
        }
        for (String id : locked.keySet()) {
            boolean present = current.stream().anyMatch(m -> m.id().equals(id));
            if (!present) {
                problems.add("Mod removed: " + id + "\n   Missing from current modpack."
                        + "\n   Fix: run ./gradlew playtestLock if intended.");
            }
        }
        return problems;
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }
}
