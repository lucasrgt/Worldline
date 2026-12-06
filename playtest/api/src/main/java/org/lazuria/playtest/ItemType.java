package org.lazuria.playtest;

/** An item a spec can put into a container or compare. */
public interface ItemType {
    String key();
    int legacyId();
    default int damage() { return 0; }
}
