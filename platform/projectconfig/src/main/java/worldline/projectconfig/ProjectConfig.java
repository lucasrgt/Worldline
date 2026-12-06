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
    public long integer(String key) { return (Long) value(key, ConfigSchema.Type.INTEGER); }
    public boolean flag(String key) { return (Boolean) value(key, ConfigSchema.Type.BOOLEAN); }
    public List<String> strings(String key) {
        List<String> items = new ArrayList<String>();
        for (Object item : (List<?>) value(key, ConfigSchema.Type.STRINGS)) items.add((String) item);
        return Collections.unmodifiableList(items);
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
                if (!(value instanceof String)) throw new IllegalArgumentException(label + " must be a string");
                if (!key.machine && !key.name.equals("doctor.base") && ((String) value).trim().isEmpty())
                    throw new IllegalArgumentException(label + " must not be empty");
                if (key.name.equals("loader") && !ConfigSchema.LOADERS.contains(value))
                    throw new IllegalArgumentException(label + " must be one of " + String.join(", ",
                            ConfigSchema.LOADERS));
                return value;
            case INTEGER:
                if (!(value instanceof Long)) throw new IllegalArgumentException(label + " must be an integer");
                return value;
            case BOOLEAN:
                if (!(value instanceof Boolean)) throw new IllegalArgumentException(label + " must be true or false");
                return value;
            default:
                return strings(key, value, label);
        }
    }

    private static List<String> strings(ConfigSchema.Key key, Object value, String label) {
        if (!(value instanceof List)) throw new IllegalArgumentException(label + " must be an array of strings");
        List<String> items = new ArrayList<String>();
        for (Object item : (List<?>) value) {
            if (!(item instanceof String) || ((String) item).trim().isEmpty())
                throw new IllegalArgumentException(label + " must hold only non-empty strings");
            items.add((String) item);
        }
        if (key.name.equals("matrix.loader")) for (String item : items)
            if (item.equals("auto") || !ConfigSchema.LOADERS.contains(item))
                throw new IllegalArgumentException(label + " has unknown loader " + item
                        + "; use vanilla, modloader, stationapi or lazuli");
        if (key.name.equals("report.reporters")) {
            if (items.isEmpty()) throw new IllegalArgumentException(label + " needs at least one reporter");
            for (String item : items) if (!ConfigSchema.REPORTERS.contains(item))
                throw new IllegalArgumentException(label + " has unknown reporter " + item
                        + "; use " + String.join(", ", ConfigSchema.REPORTERS));
        }
        return Collections.unmodifiableList(items);
    }
}
