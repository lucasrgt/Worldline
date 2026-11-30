package worldline.testmodel;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Deterministic compiled input artifact targeting a Worldline domain recorder. */
public final class CompiledScenario {
    private final String scenarioName;
    private final EvidenceDomain domain;
    private final VariantSpec variant;
    private final String targetFormat;
    private final String fileExtension;
    private final String content;
    private final String sha256;
    private final Map<String, String> metadata;

    public CompiledScenario(String scenarioName, EvidenceDomain domain, VariantSpec variant,
            String targetFormat, String fileExtension, String content,
            Map<String, String> metadata) {
        if (scenarioName == null || scenarioName.trim().isEmpty()) {
            throw new IllegalArgumentException("scenario name is blank");
        }
        if (domain == null || variant == null || targetFormat == null || fileExtension == null
                || content == null) {
            throw new NullPointerException("compiled scenario field");
        }
        this.scenarioName = scenarioName.trim();
        this.domain = domain;
        this.variant = variant;
        this.targetFormat = targetFormat;
        this.fileExtension = fileExtension;
        this.content = content;
        this.sha256 = ScenarioHexDigest.sha256(content);
        Map<String, String> copy = new LinkedHashMap<String, String>();
        if (metadata != null) {
            copy.putAll(metadata);
        }
        this.metadata = Collections.unmodifiableMap(copy);
    }

    public String scenarioName() {
        return scenarioName;
    }

    public EvidenceDomain domain() {
        return domain;
    }

    public VariantSpec variant() {
        return variant;
    }

    public String targetFormat() {
        return targetFormat;
    }

    public String fileExtension() {
        return fileExtension;
    }

    public String content() {
        return content;
    }

    public String sha256() {
        return sha256;
    }

    public Map<String, String> metadata() {
        return metadata;
    }

    public String metadata(String key) {
        return metadata.get(key);
    }

    public String metadata(String key, String fallback) {
        String value = metadata.get(key);
        return value == null ? fallback : value;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof CompiledScenario)) {
            return false;
        }
        CompiledScenario that = (CompiledScenario) other;
        return scenarioName.equals(that.scenarioName) && domain == that.domain
                && variant.equals(that.variant) && targetFormat.equals(that.targetFormat)
                && fileExtension.equals(that.fileExtension) && content.equals(that.content)
                && metadata.equals(that.metadata);
    }

    @Override public int hashCode() {
        return Objects.hash(scenarioName, domain, variant, targetFormat, fileExtension,
                content, metadata);
    }
}
