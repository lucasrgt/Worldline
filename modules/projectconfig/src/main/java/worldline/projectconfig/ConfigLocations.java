package worldline.projectconfig;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Collections;
import java.util.Map;

/** Where the user config lives on this machine, from the environment, the OS name and the home folder. */
public final class ConfigLocations {
    private final Map<String, String> environment;
    private final String osName;
    private final Path home;

    public ConfigLocations(Map<String, String> environment, String osName, Path home) {
        this.environment = Collections.unmodifiableMap(environment); this.osName = osName; this.home = home;
    }

    /** The locations of the running JVM. */
    public static ConfigLocations current() {
        return new ConfigLocations(System.getenv(), System.getProperty("os.name", ""),
                Paths.get(System.getProperty("user.home")));
    }

    /** {@code %APPDATA%\playtest\config.toml} on Windows, else {@code $XDG_CONFIG_HOME/playtest/config.toml}. */
    public Path userConfig() {
        if (windows()) {
            String appData = variable("APPDATA");
            Path base = appData != null ? Paths.get(appData) : home.resolve("AppData").resolve("Roaming");
            return base.resolve("playtest").resolve("config.toml");
        }
        String xdg = variable("XDG_CONFIG_HOME");
        Path base = xdg != null && Paths.get(xdg).isAbsolute() ? Paths.get(xdg) : home.resolve(".config");
        return base.resolve("playtest").resolve("config.toml");
    }

    /** The user config read before playtest.toml existed. */
    public Path legacyUserConfig() { return home.resolve(".worldline").resolve("config.toml"); }

    /** A non-blank environment variable, trimmed, or null. */
    public String variable(String name) {
        String value = environment.get(name);
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    /** Expands a leading {@code ~/} against the home folder. */
    public String expand(String value) {
        if (value.equals("~")) return home.toString();
        if (value.startsWith("~/") || value.startsWith("~\\")) return home.resolve(value.substring(2)).toString();
        return value;
    }

    public Path home() { return home; }
    boolean windows() { return osName.toLowerCase(java.util.Locale.ROOT).startsWith("windows"); }
}
