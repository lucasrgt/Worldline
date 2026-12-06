package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/** Immutable TestKit 2.0 scenario declared over a Worldline evidence domain. */
public final class EvidenceScenario {
    public static final int FORMAT_VERSION = 2;
    public static final String DEFAULT_GAME = "b1.7.3";
    private static final Pattern NAME = Pattern.compile("[a-z0-9][a-z0-9._-]*");
    private static final Pattern OPTION_KEY = Pattern.compile("[a-z0-9][a-z0-9._-]*");

    private final String name;
    private final String gameVersion;
    private final VariantSpec variant;
    private final EvidenceDomain domain;
    private final Map<String, String> options;
    private final List<ScenarioAction> steps;
    private final List<ScenarioObservation> observations;

    public EvidenceScenario(String name, String gameVersion, VariantSpec variant,
            EvidenceDomain domain, Map<String, String> options, List<ScenarioAction> steps,
            List<ScenarioObservation> observations) {
        if (name == null || !NAME.matcher(name.trim()).matches()) {
            throw new IllegalArgumentException("invalid scenario name: " + name);
        }
        String cleanGame = gameVersion == null ? DEFAULT_GAME : gameVersion.trim();
        if (!DEFAULT_GAME.equals(cleanGame)) {
            throw new IllegalArgumentException("unsupported game version: " + cleanGame);
        }
        if (variant == null) {
            throw new NullPointerException("variant");
        }
        if (domain == null) {
            throw new NullPointerException("domain");
        }
        this.name = name.trim();
        this.gameVersion = cleanGame;
        this.variant = variant;
        this.domain = domain;
        Map<String, String> copyOptions = new LinkedHashMap<String, String>();
        if (options != null) {
            for (Map.Entry<String, String> entry : options.entrySet()) {
                String key = requireOptionKey(entry.getKey());
                String value = requireOptionValue(key, entry.getValue());
                copyOptions.put(key, value);
            }
        }
        this.options = Collections.unmodifiableMap(copyOptions);
        List<ScenarioAction> copySteps = new ArrayList<ScenarioAction>();
        if (steps != null) {
            for (ScenarioAction step : steps) {
                if (step == null) {
                    throw new NullPointerException("step");
                }
                copySteps.add(step);
            }
        }
        this.steps = Collections.unmodifiableList(copySteps);
        List<ScenarioObservation> copyObs = new ArrayList<ScenarioObservation>();
        if (observations != null) {
            for (ScenarioObservation observation : observations) {
                if (observation == null) {
                    throw new NullPointerException("observation");
                }
                copyObs.add(observation);
            }
        }
        this.observations = Collections.unmodifiableList(copyObs);
    }

    public String name() {
        return name;
    }

    public String gameVersion() {
        return gameVersion;
    }

    public VariantSpec variant() {
        return variant;
    }

    public EvidenceDomain domain() {
        return domain;
    }

    public Map<String, String> options() {
        return options;
    }

    public String option(String key) {
        return options.get(key);
    }

    public String option(String key, String fallback) {
        String value = options.get(key);
        return value == null ? fallback : value;
    }

    public List<ScenarioAction> steps() {
        return steps;
    }

    public List<ScenarioObservation> observations() {
        return observations;
    }

    private static String requireOptionKey(String key) {
        if (key == null || !OPTION_KEY.matcher(key.trim()).matches()) {
            throw new IllegalArgumentException("invalid option key: " + key);
        }
        return key.trim();
    }

    private static String requireOptionValue(String key, String value) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("blank option value for " + key);
        }
        String trimmed = value.trim();
        for (int index = 0; index < trimmed.length(); index++) {
            char ch = trimmed.charAt(index);
            if (ch == '\n' || ch == '\r' || Character.isISOControl(ch)) {
                throw new IllegalArgumentException("invalid option value for " + key);
            }
        }
        return trimmed;
    }

    @Override public boolean equals(Object other) {
        if (!(other instanceof EvidenceScenario)) {
            return false;
        }
        EvidenceScenario that = (EvidenceScenario) other;
        return name.equals(that.name) && gameVersion.equals(that.gameVersion)
                && variant.equals(that.variant) && domain == that.domain
                && options.equals(that.options) && steps.equals(that.steps)
                && observations.equals(that.observations);
    }

    @Override public int hashCode() {
        return Objects.hash(name, gameVersion, variant, domain, options, steps, observations);
    }

    @Override public String toString() {
        return "EvidenceScenario[" + name + " " + gameVersion + "/" + variant + "/"
                + domain.id() + "]";
    }
}
