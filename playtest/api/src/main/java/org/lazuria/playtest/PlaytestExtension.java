package org.lazuria.playtest;

/**
 * What a mod teaches Playtest about itself. Playtest finds the ones in the project's specs on its own, and
 * those in a JAR through its {@code META-INF/services} file.
 */
public interface PlaytestExtension {
    /** The mod id in front of the names of this extension's fixtures and environments; null when it has none. */
    default String mod() { return null; }

    default void register(Registry registry) {}
}
