package worldline.projectconfig;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Reads the files Playtest used before playtest.toml: {@code worldline-test.properties},
 * {@code worldline.toml} and {@code ~/.worldline/config.toml}. Kept for one release.
 */
public final class LegacyConfigFiles {
    public static final String PROPERTIES = "worldline-test.properties";
    public static final String TOML = "worldline.toml";
    public static final String DEFAULT_PROFILE = "b173-local";
    private static final List<String> PROPERTY_KEYS = Arrays.asList("format", "source", "spec", "classpath", "mod",
            "world", "provider", "reporter", "artifacts", "snapshots", "runtime.lock", "overlay");
    private static final List<String> TOML_KEYS = Arrays.asList("runtime", "profile", "noRuntime", "loader");

    /** The project settings of the old files and the user-config profile they name. */
    public static final class Project {
        public final Map<String, Object> values;
        public final String profile;
        public final List<Path> files;
        Project(Map<String, Object> values, String profile, List<Path> files) {
            this.values = Collections.unmodifiableMap(values); this.profile = profile;
            this.files = Collections.unmodifiableList(files);
        }
    }

    /** The game JAR paths of one profile in {@code ~/.worldline/config.toml}; either may be null. */
    public static final class UserProfile {
        public final String client, server;
        UserProfile(String client, String server) { this.client = client; this.server = server; }
    }

    private LegacyConfigFiles() {}

    /** The old project files present in {@code folder}. */
    public static List<Path> present(Path folder) {
        List<Path> files = new ArrayList<Path>();
        for (String name : new String[] {PROPERTIES, TOML})
            if (Files.isRegularFile(folder.resolve(name))) files.add(folder.resolve(name));
        return files;
    }

    /**
     * Converts the old files of {@code folder} into playtest.toml keys. Keys that
     * worldline-test.properties leaves unset get the value the CLI used for them, so a run stays the same.
     */
    public static Project read(Path folder) throws IOException {
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        Path properties = folder.resolve(PROPERTIES), toml = folder.resolve(TOML);
        if (Files.isRegularFile(properties)) readProperties(properties, values);
        String profile = DEFAULT_PROFILE;
        if (Files.isRegularFile(toml)) profile = readToml(toml, values);
        return new Project(values, profile, present(folder));
    }

    /** The JAR paths of {@code profile} in the old user config, or null when absent. */
    public static UserProfile userProfile(Path file, String profile) throws IOException {
        if (!Files.isRegularFile(file)) return null;
        Map<String, Object> values = TomlDocument.read(file).values();
        String prefix = "profiles." + profile + ".";
        Object client = values.get(prefix + "clientJar"), server = values.get(prefix + "serverJar");
        if (client == null && server == null) return null;
        return new UserProfile(text(file, prefix + "clientJar", client), text(file, prefix + "serverJar", server));
    }

    private static void readProperties(Path file, Map<String, Object> values) throws IOException {
        Properties source = new Properties();
        try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) { source.load(reader); }
        for (String key : source.stringPropertyNames())
            if (!PROPERTY_KEYS.contains(key)) throw new IllegalArgumentException("unknown test project property: "
                    + key + " in " + file + "; did you mean " + nearest(key, PROPERTY_KEYS) + "?");
        if (!"1".equals(trimmed(source, "format"))) throw new IllegalArgumentException("test project format must be 1");
        String specs = trimmed(source, "source");
        if (specs == null || specs.isEmpty())
            throw new IllegalArgumentException("missing test project property: source");
        values.put("specs", specs);
        values.put("spec_class", required(source, "spec", "*"));
        String classpath = source.getProperty("classpath");
        List<String> entries = new ArrayList<String>();
        if (classpath != null) for (String item : required(source, "classpath", "").split(
                java.util.regex.Pattern.quote(java.io.File.pathSeparator), -1)) entries.add(item.trim());
        values.put("classpath", entries);
        String mod = source.getProperty("mod") == null ? null : required(source, "mod", "");
        values.put("mods", mod == null ? Collections.<String>emptyList() : Collections.singletonList(mod));
        values.put("world", required(source, "world", "worldline-test-world"));
        values.put("runtime.provider", required(source, "provider", ConfigSchema.DEFAULT_PROVIDER));
        values.put("report.reporters", Arrays.asList(required(source, "reporter", "default").split(",", -1)));
        values.put("report.artifacts", required(source, "artifacts", ".worldline/test-results"));
        values.put("snapshots", required(source, "snapshots", "__snapshots__"));
        values.put("runtime.lock", required(source, "runtime.lock", ".worldline/official-runtime.lock"));
        values.put("report.junit", ".worldline/reports/worldline-test.xml");
        values.put("report.json", ".worldline/reports/worldline-test.json");
        String overlay = required(source, "overlay", "false");
        if (!overlay.equals("true") && !overlay.equals("false"))
            throw new IllegalArgumentException("overlay must be true or false");
        values.put("runtime.overlay", Boolean.valueOf(overlay));
    }

    private static String readToml(Path file, Map<String, Object> values) throws IOException {
        TomlDocument document = TomlDocument.read(file);
        if (!document.tables().isEmpty())
            throw new IllegalArgumentException(file + ": tables are not allowed in " + TOML);
        Map<String, Object> source = document.values();
        for (String key : source.keySet())
            if (!TOML_KEYS.contains(key)) throw new IllegalArgumentException("unknown key " + key + " in " + file
                    + "; did you mean " + nearest(key, TOML_KEYS) + "?");
        if (source.containsKey("runtime")) values.put("game", text(file, "runtime", source.get("runtime")));
        // loader was descriptive in worldline.toml; playtest.toml detects the host from the mods instead.
        if (source.containsKey("loader")) text(file, "loader", source.get("loader"));
        if (source.containsKey("noRuntime")) {
            String noRuntime = text(file, "noRuntime", source.get("noRuntime"));
            if (!noRuntime.equals("true") && !noRuntime.equals("false"))
                throw new IllegalArgumentException(file + ": noRuntime must be \"true\" or \"false\"");
            values.put("runtime.enabled", Boolean.valueOf(!Boolean.parseBoolean(noRuntime)));
        }
        return source.containsKey("profile") ? text(file, "profile", source.get("profile")) : DEFAULT_PROFILE;
    }

    private static String required(Properties source, String key, String fallback) {
        String value = source.getProperty(key);
        if (value == null) return fallback;
        if (value.trim().isEmpty()) throw new IllegalArgumentException("blank test project property: " + key);
        return value.trim();
    }
    private static String trimmed(Properties source, String key) {
        String value = source.getProperty(key); return value == null ? null : value.trim();
    }
    private static String text(Path file, String key, Object value) {
        if (value == null) return null;
        if (!(value instanceof String)) throw new IllegalArgumentException(file + ": " + key + " must be a string");
        return (String) value;
    }
    private static String nearest(String unknown, List<String> keys) {
        String best = keys.get(0);
        for (String key : keys)
            if (ConfigSchema.distance(unknown, key) < ConfigSchema.distance(unknown, best)) best = key;
        return best;
    }
}
