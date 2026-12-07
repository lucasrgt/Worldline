package worldline.projectconfig;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolved Playtest settings: built-in defaults, then the user config, then playtest.toml (or the old
 * project files), then front-end overrides. Every schema key always has a value.
 */
public final class ProjectConfig {
    private final Path project;
    private final Map<String, Object> values;
    private final Map<String, String> origins;
    private final List<String> warnings;
    private final LegacyConfigFiles.UserProfile legacyProfile;

    ProjectConfig(Path project, Map<String, Object> values, Map<String, String> origins, List<String> warnings,
            LegacyConfigFiles.UserProfile legacyProfile) {
        this.project = project; this.values = values; this.origins = origins;
        this.warnings = warnings; this.legacyProfile = legacyProfile;
    }

    /** Built-in defaults only, for a project rooted at {@code project}. */
    public static ProjectConfig defaults(Path project) {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        Map<String, String> origins = new LinkedHashMap<String, String>();
        for (ConfigSchema.Key key : ConfigSchema.KEYS) {
            values.put(key.name, key.fallback); origins.put(key.name, "default");
        }
        return new ProjectConfig(project, values, origins, new ArrayList<String>(), null);
    }

    /** A copy with {@code layer} applied on top; {@code origin} names where the values came from. */
    public ProjectConfig with(Map<String, Object> layer, String origin) {
        Map<String, Object> merged = new LinkedHashMap<String, Object>(values);
        Map<String, String> sources = new LinkedHashMap<String, String>(origins);
        for (Map.Entry<String, Object> entry : layer.entrySet()) {
            ConfigSchema.Key key = ConfigSchema.key(entry.getKey());
            if (key == null) throw new IllegalArgumentException("unknown setting " + entry.getKey()
                    + " from " + origin + "; did you mean " + ConfigSchema.nearest(entry.getKey(), false) + "?");
            merged.put(key.name, check(key, entry.getValue(), origin));
            sources.put(key.name, origin);
        }
        return new ProjectConfig(project, merged, sources, warnings, legacyProfile);
    }

    ProjectConfig withWarnings(List<String> notes) {
        return new ProjectConfig(project, values, origins, new ArrayList<String>(notes), legacyProfile);
    }

    ProjectConfig withLegacyProfile(LegacyConfigFiles.UserProfile profile) {
        return new ProjectConfig(project, values, origins, warnings, profile);
    }

    public Path project() { return project; }
    public String string(String key) { return (String) value(key, ConfigSchema.Type.STRING); }
    public long integer(String key) {
        ConfigSchema.Key schema = ConfigSchema.key(key);
        if (schema != null && schema.type == ConfigSchema.Type.SEED) return ((Long) value(key, null)).longValue();
        return ((Long) value(key, ConfigSchema.Type.INTEGER)).longValue();
    }
    public boolean flag(String key) { return (Boolean) value(key, ConfigSchema.Type.BOOLEAN); }
    public List<String> strings(String key) {
        List<String> items = new ArrayList<String>();
        for (Object item : (List<?>) value(key, ConfigSchema.Type.STRINGS)) items.add((String) item);
        return Collections.unmodifiableList(items);
    }
    /** Reads a map of strings (for example {@code [modpack.side]} or {@code [doctor.allow]}). */
    public Map<String, String> stringMap(String key) {
        Map<?, ?> raw = (Map<?, ?>) value(key, ConfigSchema.Type.STRING_MAP);
        Map<String, String> copy = new LinkedHashMap<String, String>();
        for (Map.Entry<?, ?> entry : raw.entrySet())
            copy.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
        return Collections.unmodifiableMap(copy);
    }
    /** Reads load-order constraints keyed by mod id ({@code [modpack.order]}). */
    public Map<String, Map<String, List<String>>> orderMap(String key) {
        Map<?, ?> raw = (Map<?, ?>) value(key, ConfigSchema.Type.ORDER_MAP);
        Map<String, Map<String, List<String>>> copy = new LinkedHashMap<String, Map<String, List<String>>>();
        for (Map.Entry<?, ?> entry : raw.entrySet()) {
            Map<String, List<String>> rules = new LinkedHashMap<String, List<String>>();
            for (Map.Entry<?, ?> rule : ((Map<?, ?>) entry.getValue()).entrySet()) {
                List<String> ids = new ArrayList<String>();
                for (Object id : (List<?>) rule.getValue()) ids.add(String.valueOf(id));
                rules.put(String.valueOf(rule.getKey()), Collections.unmodifiableList(ids));
            }
            copy.put(String.valueOf(entry.getKey()), Collections.unmodifiableMap(rules));
        }
        return Collections.unmodifiableMap(copy);
    }
    /** A path setting resolved against the project folder. */
    public Path path(String key) { return project.resolve(string(key)).toAbsolutePath().normalize(); }
    /** Where {@code key} got its value: {@code default}, a file path or a front-end name. */
    public String origin(String key) { value(key, null); return origins.get(key); }
    /** Every value by key, in schema order. */
    public Map<String, Object> values() { return Collections.unmodifiableMap(values); }
    /** Warnings about old or overlapping files, each printed once by the front-end. */
    public List<String> warnings() { return Collections.unmodifiableList(warnings); }
    LegacyConfigFiles.UserProfile legacyProfile() { return legacyProfile; }

    private Object value(String name, ConfigSchema.Type type) {
        ConfigSchema.Key key = ConfigSchema.key(name);
        if (key == null) throw new IllegalArgumentException("unknown setting " + name);
        if (type != null && key.type != type) throw new IllegalArgumentException(name + " is not a " + type);
        return values.get(name);
    }

    /** Validates one value against its key and returns the stored form. */
    static Object check(ConfigSchema.Key key, Object value, String where) {
        String label = key.name + " in " + where;
        switch (key.type) {
            case STRING:
                return checkString(key, value, label);
            case INTEGER:
                if (!(value instanceof Long)) throw new IllegalArgumentException(label + " must be an integer");
                return value;
            case SEED:
                return Long.valueOf(parseSeed(value, label));
            case BOOLEAN:
                if (!(value instanceof Boolean)) throw new IllegalArgumentException(label + " must be true or false");
                return value;
            case STRING_MAP:
                return stringMapValue(key, value, label);
            case ORDER_MAP:
                return orderMapValue(value, label);
            default:
                return strings(key, value, label);
        }
    }

    /** Parses an integer or non-empty string seed ({@code "42"} == {@code 42}; other text uses {@code hashCode()}). */
    public static long parseSeed(Object value, String label) {
        if (value instanceof Long) return ((Long) value).longValue();
        if (value instanceof Integer) return ((Integer) value).longValue();
        if (!(value instanceof String)) throw new IllegalArgumentException(label + " must be an integer or string");
        String text = (String) value;
        if (text.trim().isEmpty()) throw new IllegalArgumentException(label + " must not be empty");
        if (looksLikeInteger(text)) {
            try { return Long.parseLong(text); }
            catch (NumberFormatException outOfRange) { return text.hashCode(); }
        }
        return text.hashCode();
    }

    private static boolean looksLikeInteger(String text) {
        int index = text.startsWith("+") || text.startsWith("-") ? 1 : 0;
        if (index >= text.length()) return false;
        for (; index < text.length(); index++) {
            char ch = text.charAt(index);
            if (ch < '0' || ch > '9') return false;
        }
        return true;
    }

    private static String checkString(ConfigSchema.Key key, Object value, String label) {
        if (!(value instanceof String)) throw new IllegalArgumentException(label + " must be a string");
        String text = (String) value;
        boolean emptyAllowed = "".equals(key.fallback);
        if (!emptyAllowed && text.trim().isEmpty()) throw new IllegalArgumentException(label + " must not be empty");
        if (key.name.equals("loader") && !LoaderHosts.isKnownLoader(text))
            throw new IllegalArgumentException(label + " must be one of "
                    + String.join(", ", LoaderHosts.knownLoaders()));
        if (key.name.equals("modpack.loader") && !text.isEmpty() && !LoaderHosts.isKnownLoader(text))
            throw new IllegalArgumentException(label + " must be one of "
                    + String.join(", ", LoaderHosts.knownLoaders()));
        if (key.name.equals("doctor.budget.tick") && !text.isEmpty() && !validTickBudget(text))
            throw new IllegalArgumentException(label + " must be a duration like \"5ms\"");
        if (key.name.equals("doctor.budget.memory") && !text.isEmpty() && !validMemoryBudget(text))
            throw new IllegalArgumentException(label + " must be a size like \"150MB\"");
        return text;
    }

    private static boolean validTickBudget(String text) {
        return text.trim().toLowerCase(java.util.Locale.ROOT).matches("\\d+(\\.\\d+)?\\s*(ns|us|ms|s)");
    }

    private static boolean validMemoryBudget(String text) {
        return text.trim().toLowerCase(java.util.Locale.ROOT).matches("\\d+(\\.\\d+)?\\s*(b|kb|mb|gb|kib|mib|gib)");
    }

    private static Map<String, String> stringMapValue(ConfigSchema.Key key, Object value, String label) {
        if (!(value instanceof Map)) throw new IllegalArgumentException(label + " must be a table of strings");
        Map<String, String> result = new LinkedHashMap<String, String>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
            String k = String.valueOf(entry.getKey());
            if (k.trim().isEmpty()) throw new IllegalArgumentException(label + " must hold non-empty keys");
            if (!(entry.getValue() instanceof String) || ((String) entry.getValue()).trim().isEmpty())
                throw new IllegalArgumentException(label + "." + k + " must be a non-empty string");
            String v = (String) entry.getValue();
            if (key.name.equals("modpack.side") && !v.equals("client") && !v.equals("server"))
                throw new IllegalArgumentException(label + "." + k + " must be \"client\" or \"server\"");
            result.put(k, v);
        }
        return Collections.unmodifiableMap(result);
    }

    private static Map<String, Map<String, List<String>>> orderMapValue(Object value, String label) {
        if (!(value instanceof Map)) throw new IllegalArgumentException(label + " must be a table of order rules");
        Map<String, Map<String, List<String>>> result = new LinkedHashMap<String, Map<String, List<String>>>();
        for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
            String mod = String.valueOf(entry.getKey());
            if (mod.trim().isEmpty()) throw new IllegalArgumentException(label + " must hold non-empty mod ids");
            if (!(entry.getValue() instanceof Map))
                throw new IllegalArgumentException(label + "." + mod + " must be an inline table");
            Map<String, List<String>> rules = new LinkedHashMap<String, List<String>>();
            for (Map.Entry<?, ?> rule : ((Map<?, ?>) entry.getValue()).entrySet()) {
                String dir = String.valueOf(rule.getKey());
                if (!dir.equals("after") && !dir.equals("before"))
                    throw new IllegalArgumentException(label + "." + mod + " supports only after and before");
                rules.put(dir, stringList(rule.getValue(), label + "." + mod + "." + dir));
            }
            if (rules.isEmpty()) throw new IllegalArgumentException(label + "." + mod + " must specify after/before");
            result.put(mod, Collections.unmodifiableMap(rules));
        }
        return Collections.unmodifiableMap(result);
    }

    private static List<String> strings(ConfigSchema.Key key, Object value, String label) {
        List<String> items = stringList(value, label);
        if (key.name.equals("matrix.loader")) for (String item : items)
            if (item.equals("auto") || !LoaderHosts.isKnownLoader(item))
                throw new IllegalArgumentException(label + " has unknown loader " + item
                        + "; use vanilla, modloader, stationapi or lazuli");
        if (key.name.equals("report.reporters")) {
            if (items.isEmpty()) throw new IllegalArgumentException(label + " needs at least one reporter");
            for (String item : items) if (!ConfigSchema.REPORTERS.contains(item))
                throw new IllegalArgumentException(label + " has unknown reporter " + item
                        + "; use " + String.join(", ", ConfigSchema.REPORTERS));
        }
        return items;
    }

    private static List<String> stringList(Object value, String label) {
        if (!(value instanceof List)) throw new IllegalArgumentException(label + " must be an array of strings");
        List<String> items = new ArrayList<String>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof String) || ((String) item).trim().isEmpty())
                throw new IllegalArgumentException(label + " must hold only non-empty strings");
            items.add((String) item);
        }
        return Collections.unmodifiableList(items);
    }
}
