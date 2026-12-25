package worldline.cli;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

/** Block entity data as a fixture file writes it, always in the same order. */
final class FixtureText {
    /** The block entities of the game; the types of their keys are known, so their numbers need no suffix. */
    private static final Set<String> VANILLA =
            Set.of("Chest", "Furnace", "Trap", "Sign", "MobSpawner", "Music", "RecordPlayer", "Piston");
    private static final Set<String> WRITTEN_BY_THE_GAME = Set.of("id", "x", "y", "z");
    private static final List<String> FIRST = List.of("Slot", "id", "Count", "Damage");

    private FixtureText() {}

    /** Empty when the block entity is as a new one is. */
    static String data(Map<?, ?> saved) {
        boolean vanilla = VANILLA.contains(saved.get("id"));
        // A new spawner has a delay of its own, so a saved 0 is not what leaving it out gives.
        boolean defaults = vanilla && !"MobSpawner".equals(saved.get("id"));
        Map<String, Object> kept = sorted(saved);
        kept.keySet().removeAll(WRITTEN_BY_THE_GAME);
        if (defaults) kept.values().removeIf(FixtureText::empty);
        return kept.isEmpty() ? "" : compound(kept, vanilla);
    }

    private static Map<String, Object> sorted(Map<?, ?> values) {
        Map<String, Object> sorted = new TreeMap<>(Comparator.comparingInt(FixtureText::rank)
                .thenComparing(Comparator.naturalOrder()));
        values.forEach((key, value) -> sorted.put((String) key, value));
        return sorted;
    }

    private static int rank(String key) { return FIRST.contains(key) ? FIRST.indexOf(key) : FIRST.size(); }

    private static boolean empty(Object value) {
        return value instanceof Number number && number.doubleValue() == 0 || "".equals(value)
                || value instanceof List<?> list && list.isEmpty();
    }

    private static String compound(Map<String, Object> values, boolean vanilla) {
        return values.entrySet().stream().map(entry -> key(entry.getKey()) + ": " + value(entry, vanilla))
                .collect(Collectors.joining(", ", "{", "}"));
    }

    private static String key(String key) {
        if (key.matches("[A-Za-z_][A-Za-z0-9_]*")) return key;
        throw new IllegalArgumentException("a fixture file cannot write the key \"" + key + "\"");
    }

    private static String value(Map.Entry<String, Object> entry, boolean vanilla) {
        try { return value(entry.getValue(), vanilla); }
        catch (ClassCastException bytes) {
            throw new IllegalArgumentException("a fixture file cannot write " + entry.getKey() + ", which is bytes");
        }
    }

    private static String value(Object value, boolean vanilla) {
        if (value instanceof Map<?, ?> map) {
            Map<String, Object> item = sorted(map);
            if (vanilla && Short.valueOf((short) 0).equals(item.get("Damage"))) item.remove("Damage");
            return compound(item, vanilla);
        }
        if (value instanceof List<?> list)
            return list.stream().map(each -> value(each, vanilla)).collect(Collectors.joining(", ", "[", "]"));
        if (value instanceof String text) return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
        return ((Number) value) + (value instanceof Integer || vanilla && value instanceof Short
                || vanilla && value instanceof Byte ? "" : suffix(value));
    }

    private static String suffix(Object number) {
        return number instanceof Byte ? "b" : number instanceof Short ? "s" : number instanceof Long ? "L"
                : number instanceof Float ? "f" : "d";
    }
}
