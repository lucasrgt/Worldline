package org.lazuria.playtest;

/** Adapter precision for an externally observable mutation boundary. */
public enum MutationQuality {
    PUSH,
    DIRTY_NOTIFY,
    POLL
}
