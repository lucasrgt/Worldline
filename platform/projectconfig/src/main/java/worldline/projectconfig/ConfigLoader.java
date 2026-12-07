package worldline.projectconfig;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The one reader of Playtest configuration, shared by the CLI and the Gradle plugin. Layers, low to high:
 * built-in defaults, the user config, then playtest.toml (or, for one release, the old project files).
 */
public final class ConfigLoader {
    private ConfigLoader() {}

    /** Loads the settings of the project in {@code folder}. */
    public static ProjectConfig load(Path folder, ConfigLocations locations) throws IOException {
        Path project = folder.toAbsolutePath().normalize();
        List<String> warnings = new ArrayList<String>();
        ProjectConfig config = ProjectConfig.defaults(project);
        Path user = locations.userConfig(), legacyUser = locations.legacyUserConfig();
        if (Files.isRegularFile(user)) {
            config = config.with(layer(TomlDocument.read(user), true, project, locations), user.toString());
            if (Files.isRegularFile(legacyUser))
                warnings.add(user + " wins; " + legacyUser + " is ignored and can be deleted");
        }
        Path file = project.resolve(ConfigSchema.PROJECT_FILE);
        List<Path> old = LegacyConfigFiles.present(project);
        String profile = LegacyConfigFiles.DEFAULT_PROFILE;
        if (Files.isRegularFile(file)) {
            config = config.with(layer(TomlDocument.read(file), false, project, locations), file.toString());
            if (!old.isEmpty()) warnings.add(ConfigSchema.PROJECT_FILE + " wins; " + names(old) + " in " + project
                    + " " + (old.size() == 1 ? "is" : "are") + " ignored and can be deleted");
        } else if (!old.isEmpty()) {
            LegacyConfigFiles.Project legacy = LegacyConfigFiles.read(project);
            config = config.with(legacy.values, names(old)); profile = legacy.profile;
            warnings.add(names(old) + " in " + project + " " + (old.size() == 1 ? "is" : "are")
                    + " read for one more release; run `worldline playtest migrate --root=" + project
                    + "` to write " + ConfigSchema.PROJECT_FILE);
        }
        if (!Files.isRegularFile(user) && Files.isRegularFile(legacyUser)) {
            LegacyConfigFiles.UserProfile found = LegacyConfigFiles.userProfile(legacyUser, profile);
            config = config.withLegacyProfile(found);
            if (found != null) warnings.add(legacyUser + " is read for one more release; set game_files in " + user);
        }
        return config.withWarnings(warnings);
    }

    /** Validates one parsed file and returns its values by schema key. */
    public static Map<String, Object> layer(TomlDocument document, boolean userConfig, Path project,
            ConfigLocations locations) {
        for (String table : document.tables()) {
            if (userConfig || !ConfigSchema.tables().contains(table)) throw new IllegalArgumentException(
                    document.source() + ": unknown table [" + table + "]" + (userConfig
                    ? "; the user config holds only game_files, cache and game_jdk"
                    : "; did you mean [" + nearestTable(table) + "]?"));
        }
        Map<String, Object> values = new LinkedHashMap<String, Object>();
        List<String> sections = new ArrayList<String>();
        sections.add("");
        sections.addAll(document.tables());
        for (String table : sections) {
            ConfigSchema.Key tableKey = table.isEmpty() ? null : ConfigSchema.key(table);
            if (tableKey != null && tableKey.isTableMap()) {
                values.put(tableKey.name, ProjectConfig.check(tableKey, document.tableValues(table),
                        document.source() + ":[" + table + "]"));
                continue;
            }
            for (Map.Entry<String, Object> entry : document.tableValues(table).entrySet()) {
                String local = entry.getKey();
                String name = table.isEmpty() ? local : table + "." + local;
                String where = document.source() + ":" + document.line(table, local);
                ConfigSchema.Key key = ConfigSchema.key(name);
                if (key == null) throw new IllegalArgumentException(where + ": unknown key " + name
                        + "; did you mean " + ConfigSchema.nearest(name, userConfig) + "?");
                if (userConfig && !key.machine) throw new IllegalArgumentException(where + ": " + name
                        + " belongs in " + ConfigSchema.PROJECT_FILE + "; the user config holds only game_files,"
                        + " cache and game_jdk");
                Object value = ProjectConfig.check(key, entry.getValue(), where);
                if (key.machine && !((String) value).isEmpty()) value = machinePath((String) value, userConfig,
                        project, locations, where + ": " + name);
                values.put(name, value);
            }
        }
        return values;
    }

    private static String machinePath(String value, boolean userConfig, Path project, ConfigLocations locations,
            String label) {
        Path path = Paths.get(locations.expand(value));
        if (userConfig && !path.isAbsolute())
            throw new IllegalArgumentException(label + " must be an absolute path or start with ~/");
        return project.resolve(path).toAbsolutePath().normalize().toString();
    }

    private static String nearestTable(String table) {
        String best = null;
        for (String candidate : ConfigSchema.tables())
            if (best == null || ConfigSchema.distance(table, candidate) < ConfigSchema.distance(table, best))
                best = candidate;
        return best;
    }

    private static String names(List<Path> files) {
        StringBuilder text = new StringBuilder();
        for (Path file : files) text.append(text.length() == 0 ? "" : " and ").append(file.getFileName());
        return text.toString();
    }
}
