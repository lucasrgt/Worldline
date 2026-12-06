package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Host types of the foreign UI contract: the comma-separated class names in the
 * {@code worldline.ui.hosts} system property, by default Butter's {@code butter.testing.HostUi}.
 * Names that do not load in this JVM are skipped.
 */
final class B173ForeignUiHosts {
    static final String PROPERTY = "worldline.ui.hosts";
    static final String DEFAULT = "butter.testing.HostUi";
    private static final List<String> NAMES = parse();
    private static final List<Class<?>> TYPES = load();

    private B173ForeignUiHosts() {}

    static List<String> names() { return NAMES; }

    private static List<String> parse() {
        List<String> names = new ArrayList<String>();
        for (String name : System.getProperty(PROPERTY, DEFAULT).split(","))
            if (!name.trim().isEmpty()) names.add(name.trim());
        return Collections.unmodifiableList(names);
    }

    static boolean listed(Object screen) {
        if (screen == null) return false;
        for (Class<?> type : TYPES) if (type.isInstance(screen)) return true;
        return false;
    }

    private static List<Class<?>> load() {
        List<Class<?>> types = new ArrayList<Class<?>>();
        for (String name : NAMES) {
            try { types.add(Class.forName(name)); }
            catch (ClassNotFoundException ignored) { }
        }
        return Collections.unmodifiableList(types);
    }
}
