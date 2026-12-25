package worldline.testmodel;

/** The evidence domains a scenario file can use. */
public enum EvidenceDomain {
    SERVER_SIMULATION("server-simulation", "lockstep-trace", "tick"),
    /** Server lockstep that also records every light update between two ticks. */
    LIGHTING("lighting", "lockstep-trace", "tick"),
    CLIENT_SIMULATION("client-simulation", "client-trace", "tick"),
    PROTOCOL("protocol", "wire-trace", "packet"),
    WORLDGEN("worldgen", "terrain-trace", "chunk"),
    SAVES("saves", "saves-digest", "file"),
    RENDERING("rendering", "render-evidence", "frame");

    private final String id;
    private final String traceFormat;
    private final String unitKind;

    EvidenceDomain(String id, String traceFormat, String unitKind) {
        this.id = id;
        this.traceFormat = traceFormat;
        this.unitKind = unitKind;
    }

    public String id() {
        return id;
    }

    public String traceFormat() {
        return traceFormat;
    }

    public String unitKind() {
        return unitKind;
    }

    public static EvidenceDomain parse(String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("evidence domain is blank");
        }
        String normalized = value.trim();
        for (EvidenceDomain domain : values()) {
            if (domain.id.equals(normalized)) {
                return domain;
            }
        }
        throw new IllegalArgumentException("unknown evidence domain: " + value);
    }
}
