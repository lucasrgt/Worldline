import java.util.Properties;

/**
 * Smoke descriptors name their Playtest identity under {@code playtest.*} and
 * {@code qualification.playtest[.reason]}. Descriptors frozen before 2.0 spell these keys
 * {@code testkit.*}; readers see them under the new names, and a descriptor may not set both.
 */
final class PlaytestKeys {
    static final String[] NAMES = {"contract", "fixture", "actions", "observations", "binding", "evidence"};

    private PlaytestKeys() { }

    /** Copies each frozen key to its Playtest name and returns the same descriptor. */
    static Properties read(Properties descriptor) {
        for (String name : NAMES) adopt(descriptor, "testkit." + name, "playtest." + name);
        adopt(descriptor, "qualification.testkit", "qualification.playtest");
        adopt(descriptor, "qualification.testkit.reason", "qualification.playtest.reason");
        return descriptor;
    }

    private static void adopt(Properties descriptor, String frozen, String current) {
        String value = descriptor.getProperty(frozen);
        if (value == null) return;
        if (descriptor.getProperty(current) != null)
            throw new IllegalStateException("descriptor sets both " + frozen + " and " + current);
        descriptor.setProperty(current, value);
    }
}
