package worldline.projectconfig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Every key of playtest.toml and of the user config, with its type, default and summary. */
public final class ConfigSchema {
    public static final String PROJECT_FILE = "playtest.toml";
    public static final String DEFAULT_PROVIDER = "worldline.b173.B173TestRuntimeProvider";
    /** Hosts {@code loader} may name; {@code auto} detects one from the mods. */
    public static final List<String> LOADERS = Collections.unmodifiableList(Arrays.asList(
            "auto", "vanilla", "modloader", "stationapi", "lazuli"));
    public static final List<String> REPORTERS = Collections.unmodifiableList(Arrays.asList(
            "default", "verbose", "dot", "json", "junit", "agent"));

    /** Value types; {@code STRINGS} is an array of strings. */
    public enum Type { STRING, INTEGER, SEED, BOOLEAN, STRINGS, STRING_MAP, ORDER_MAP }

    /** One key. {@code machine} keys may also appear in the user config. */
    public static final class Key {
        public final String name, summary, example;
        public final Type type;
        public final Object fallback;
        public final boolean machine;
        Key(String name, Type type, Object fallback, boolean machine, String summary, String example) {
            this.name = name; this.type = type; this.fallback = fallback; this.machine = machine;
            this.summary = summary; this.example = example;
        }
        /** Whether this key defines its own {@code [table]} mapping keys to values. */
        public boolean isTableMap() { return type == Type.STRING_MAP || type == Type.ORDER_MAP; }
        /** The table this key lives in, or the empty string for a top-level key. */
        public String table() {
            if (isTableMap()) return name;
            int dot = name.lastIndexOf('.');
            return dot < 0 ? "" : name.substring(0, dot);
        }
        /** The key name inside its table. */
        public String local() {
            int dot = name.lastIndexOf('.');
            return dot < 0 ? name : name.substring(dot + 1);
        }
    }

    public static final List<Key> KEYS = Collections.unmodifiableList(Arrays.asList(
            key("game", Type.STRING, "b1.7.3", "Game version the specs target.", "\"b1.7.3\""),
            key("loader", Type.STRING, "auto", "Host that runs the game and loads the mods; auto detects it.",
                    "\"stationapi\""),
            key("mods", Type.STRINGS, list(), "Mod archives besides your build output; types are detected.",
                    "[\"libs/other-mod.jar\"]"),
            key("extensions", Type.STRINGS, list(), "Playtest extensions to load, as Maven coordinates.",
                    "[\"org.example:playtest-ext:1.0.0\"]"),
            key("specs", Type.STRING, "src/playtest/java",
                    "Spec source directory, or compiled classes/JAR for the CLI.", "\"src/playtest/java\""),
            key("spec_class", Type.STRING, "*", "Spec class the CLI runs; `*` runs every spec.",
                    "\"example.ChestSpec\""),
            key("classpath", Type.STRINGS, list(), "Extra classes and JARs for specs and the game.",
                    "[\"build/classes/java/main\", \"libs/api.jar\"]"),
            key("world", Type.STRING, "worldline-test-world", "World path handed to the runtime provider.",
                    "\"fixtures/flat-world\""),
            key("snapshots", Type.STRING, "snapshots", "Folder of `toMatchSnapshot` files.",
                    "\"src/test/snapshots\""),
            machine("game_files", "Folder with `minecraft.jar` and `minecraft_server.jar`; "
                    + "empty means `.local/oracles/b1.7.3`.", "\"/home/me/minecraft/b1.7.3\""),
            machine("cache", "Folder for downloaded Playtest JARs; empty means the user Playtest cache.",
                    "\"/home/me/.cache/playtest\""),
            machine("game_jdk", "JDK the Gradle plugin runs specs with; empty means Gradle's JDK.",
                    "\"/usr/lib/jvm/java-21\""),
            key("runtime.enabled", Type.BOOLEAN, Boolean.TRUE, "`false` runs specs without the game.", "false"),
            key("runtime.provider", Type.STRING, DEFAULT_PROVIDER, "Runtime provider class or runtime id.",
                    "\"stationapi-b1.7.3\""),
            key("runtime.seed", Type.SEED, Long.valueOf(173), "World seed of each run, as integer or text.", "42"),
            key("runtime.lock", Type.STRING, ".local/official-runtime.lock",
                    "File lock that keeps one game open at a time.", "\".worldline/official-runtime.lock\""),
            key("runtime.overlay", Type.BOOLEAN, Boolean.FALSE,
                    "Asks the provider to draw a progress HUD in the game window.", "true"),
            key("report.reporters", Type.STRINGS, list("default", "agent", "junit"),
                    "Reporters of a run: default, verbose, dot, json, junit, agent.", "[\"dot\", \"junit\"]"),
            key("report.artifacts", Type.STRING, "build/playtest/artifacts", "Folder of per-test artifacts.",
                    "\"build/playtest/artifacts\""),
            key("report.junit", Type.STRING, "build/playtest/junit.xml",
                    "File the junit reporter writes.", "\"build/junit.xml\""),
            key("report.json", Type.STRING, "build/playtest/report.json", "File the json reporter writes.",
                    "\"build/report.json\""),
            key("report.html", Type.STRING, "build/playtest/report.html", "Offline HTML report written after each run.",
                    "\"build/playtest/report.html\""),
            key("modpack.name", Type.STRING, "", "Display name of the modpack shown in headers.",
                    "\"Skyblock Classic\""),
            key("modpack.loader", Type.STRING, "", "Host that loads the modpack; empty uses top-level loader.",
                    "\"modloader\""),
            key("modpack.mods", Type.STRINGS, list(), "Mod paths and globs that form the modpack.",
                    "[\"pack/mods/*.jar\"]"),
            key("modpack.exclude", Type.STRINGS, list(), "Paths and globs excluded from modpack.mods.",
                    "[\"pack/mods/old-*.jar\"]"),
            key("modpack.world", Type.STRING, "", "Save folder copied for modpack world checks and heal.",
                    "\"pack/world\""),
            key("modpack.side", Type.STRING_MAP, map(), "Mods restricted to `client` or `server` side.",
                    "\"minimap\" = \"client\""),
            key("modpack.order", Type.ORDER_MAP, map(), "Per-mod load order rules (`after`, `before`).",
                    "\"better-arrows\" = { after = [\"arrow-fix\"] }"),
            key("modpack.config", Type.STRING_MAP, map(), "Config files copied into the game `config/` folder.",
                    "\"examplemod.cfg\" = \"pack/config/examplemod.cfg\""),
            key("modpack.download", Type.STRING_MAP, map(), "Mod download URLs pinned into `playtest.lock`.",
                    "\"better-arrows\" = \"https://example.com/better-arrows-1.2.zip\""),
            key("doctor.base", Type.STRING, "", "Worldline variant a pack runs on; the Doctor's `--base`.",
                    "\"stationapi\""),
            key("doctor.suppressions", Type.STRINGS, list(), "Suppression files the Doctor applies.",
                    "[\"doctor-suppressions.json\"]"),
            key("doctor.allow", Type.STRING_MAP, map(), "Accepted Doctor finding keys mapped to reasons.",
                    "\"class-overlap:EntityArrow\" = \"arrow-fix replaces the arrow on purpose\""),
            key("doctor.budget.tick", Type.STRING, "", "Per-tick budget enforced by `playtestDoctor --run`.",
                    "\"5ms\""),
            key("doctor.budget.memory", Type.STRING, "", "Memory budget enforced by `playtestDoctor --run`.",
                    "\"150MB\""),
            key("matrix.loader", Type.STRINGS, list(), "Hosts to run the same tests on, one run each.",
                    "[\"modloader\", \"stationapi\"]")));

    private ConfigSchema() {}

    /** The key named {@code name}, or null. */
    public static Key key(String name) {
        for (Key key : KEYS) if (key.name.equals(name)) return key;
        return null;
    }

    /** Every table name, in schema order. */
    public static List<String> tables() {
        List<String> tables = new ArrayList<String>();
        for (Key key : KEYS) if (!key.table().isEmpty() && !tables.contains(key.table())) tables.add(key.table());
        return tables;
    }

    /** The valid key closest to {@code unknown} by edit distance; machine keys only when asked. */
    public static String nearest(String unknown, boolean machineOnly) {
        String best = null; int score = Integer.MAX_VALUE;
        for (Key key : KEYS) {
            if (machineOnly && !key.machine) continue;
            int distance = Math.min(distance(unknown, key.name), distance(unknown, key.local()) + 1);
            if (distance < score) { score = distance; best = key.name; }
        }
        return best;
    }

    static int distance(String left, String right) {
        int[] previous = new int[right.length() + 1], current = new int[right.length() + 1];
        for (int j = 0; j <= right.length(); j++) previous[j] = j;
        for (int i = 1; i <= left.length(); i++) {
            current[0] = i;
            for (int j = 1; j <= right.length(); j++) {
                int cost = Character.toLowerCase(left.charAt(i - 1)) == Character.toLowerCase(right.charAt(j - 1))
                        ? 0 : 1;
                current[j] = Math.min(Math.min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost);
            }
            int[] swap = previous; previous = current; current = swap;
        }
        return previous[right.length()];
    }

    private static Key key(String name, Type type, Object fallback, String summary, String example) {
        return new Key(name, type, fallback, false, summary, example);
    }
    private static Key machine(String name, String summary, String example) {
        return new Key(name, Type.STRING, "", true, summary, example);
    }
    private static List<String> list(String... items) {
        return Collections.unmodifiableList(Arrays.asList(items));
    }
    private static Map<String, Object> map() { return Collections.emptyMap(); }
}
