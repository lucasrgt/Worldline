package worldline.testkit;

/** Terminal and intermediate states visible to reporters. */
public enum TestStatus {
    QUEUED, RUNNING, PASSED, FAILED, SKIPPED, TODO, INTERRUPTED, FLAKY,
    /** A test that may fail did; the run goes on as if it had passed. */
    OPTIONAL_FAILED
}
