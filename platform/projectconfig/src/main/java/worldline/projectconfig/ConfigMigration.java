package worldline.projectconfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;

/** Writes playtest.toml: the file {@code init} starts with, and the lossless copy of the old project files. */
public final class ConfigMigration {
    private ConfigMigration() {}

    /** Writes {@link #initial} to {@code folder/playtest.toml}; refuses an existing file. */
    public static Path init(Path folder, String loader, boolean hostOnly) throws IOException {
        Path target = folder.resolve(ConfigSchema.PROJECT_FILE);
        if (Files.exists(target))
            throw new IllegalStateException(ConfigSchema.PROJECT_FILE + " already exists: " + target);
        ProjectConfig.check(ConfigSchema.key("loader"), loader, "--loader");
        Files.createDirectories(folder);
        Files.write(target, initial(loader, hostOnly).getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
        return target;
    }

    /** The short commented file a new project starts with. */
    public static String initial(String loader, boolean hostOnly) {
        return "# Playtest settings for this project. Every key is optional and has a default.\n"
                + "# Keys: docs/reference/playtest/config-reference.md in the Worldline repository.\n\n"
                + "# Host that runs the game and loads the mods: auto (detected from the mods), vanilla,\n"
                + "# modloader, stationapi or lazuli.\nloader = " + quote(loader) + "\n\n"
                + "[runtime]\n# false runs specs without the game.\nenabled = " + !hostOnly + "\n";
    }

    /**
     * Writes {@code folder/playtest.toml} from the old project files of {@code folder} and keeps the old files.
     * Fails when playtest.toml exists, when no old file exists, or when the written file reads back differently.
     */
    public static Path migrate(Path folder) throws IOException {
        Path project = folder.toAbsolutePath().normalize(), target = project.resolve(ConfigSchema.PROJECT_FILE);
        if (Files.exists(target))
            throw new IllegalStateException(ConfigSchema.PROJECT_FILE + " already exists: " + target);
        LegacyConfigFiles.Project legacy = LegacyConfigFiles.read(project);
        if (legacy.files.isEmpty()) throw new IllegalStateException("no " + LegacyConfigFiles.PROPERTIES + " or "
                + LegacyConfigFiles.TOML + " in " + project);
        if (!legacy.profile.equals(LegacyConfigFiles.DEFAULT_PROFILE)) throw new IllegalStateException(
                LegacyConfigFiles.TOML + " names profile " + legacy.profile + ", and playtest.toml has no profiles."
                + " Set game_files in the user config to the folder of that profile's JARs, remove profile from "
                + LegacyConfigFiles.TOML + ", then run migrate again");
        ProjectConfig expected = ProjectConfig.defaults(project).with(legacy.values, "old project files");
        String text = render(expected.values(), legacy.files);
        Map<String, Object> written = ConfigLoader.layer(TomlDocument.parse(target.toString(), text), false,
                project, ConfigLocations.current());
        if (!ProjectConfig.defaults(project).with(written, target.toString()).values().equals(expected.values()))
            throw new IllegalStateException("migrated settings do not read back the same; nothing was written");
        Files.write(target, text.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE_NEW);
        return target;
    }

    /** The playtest.toml text holding every value of {@code values} that differs from its default. */
    public static String render(Map<String, Object> values, List<Path> from) {
        StringBuilder text = new StringBuilder("# Playtest settings, written by `worldline playtest migrate`");
        if (!from.isEmpty()) {
            text.append(" from");
            for (int index = 0; index < from.size(); index++)
                text.append(index == 0 ? " " : " and ").append(from.get(index).getFileName());
        }
        text.append(".\n# Every key is optional; a missing key takes its default.\n");
        section(text, values, "");
        for (String table : ConfigSchema.tables()) section(text, values, table);
        return text.toString();
    }

    private static void section(StringBuilder text, Map<String, Object> values, String table) {
        boolean header = table.isEmpty();
        for (ConfigSchema.Key key : ConfigSchema.KEYS) {
            if (!key.table().equals(table) || !values.containsKey(key.name)) continue;
            Object value = values.get(key.name);
            if (value.equals(key.fallback)) continue;
            if (key.isTableMap()) {
                Map<?, ?> map = (Map<?, ?>) value;
                if (map.isEmpty()) continue;
                text.append("\n[").append(key.name).append("]\n");
                for (Map.Entry<?, ?> entry : map.entrySet())
                    text.append(quote(String.valueOf(entry.getKey()))).append(" = ")
                            .append(format(entry.getValue())).append('\n');
                continue;
            }
            if (!header) { text.append("\n[").append(table).append("]\n"); header = true; }
            text.append(key.local()).append(" = ").append(format(value)).append('\n');
        }
    }

    /** One value in TOML syntax. */
    public static String format(Object value) {
        if (value instanceof String) return quote((String) value);
        if (value instanceof Map) {
            StringBuilder text = new StringBuilder("{ ");
            int count = 0;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (count++ > 0) text.append(", ");
                text.append(quote(String.valueOf(entry.getKey()))).append(" = ").append(format(entry.getValue()));
            }
            return text.append(count == 0 ? "}" : " }").toString();
        }
        if (!(value instanceof List)) return String.valueOf(value);
        StringBuilder text = new StringBuilder("[");
        for (Object item : (List<?>) value) text.append(text.length() == 1 ? "" : ", ").append(format(item));
        return text.append(']').toString();
    }

    static String quote(String value) {
        StringBuilder text = new StringBuilder("\"");
        for (int index = 0; index < value.length(); index++) {
            char next = value.charAt(index);
            if (next == '"' || next == '\\') text.append('\\').append(next);
            else if (next == '\n') text.append("\\n");
            else if (next == '\t') text.append("\\t");
            else if (next < 0x20 || next == 0x7f) text.append(String.format("\\u%04X", (int) next));
            else text.append(next);
        }
        return text.append('"').toString();
    }
}
