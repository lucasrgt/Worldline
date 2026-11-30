package worldline.testapi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioAction;
import worldline.testmodel.ScenarioObservation;
import worldline.testmodel.VariantSpec;

/** Fluent Java 8 authoring entry point for TestKit 2.0 evidence scenarios. */
public final class Scenarios {
    private Scenarios() {
    }

    public static Builder scenario(String name) {
        return new Builder(name);
    }

    public static final class Builder {
        private final String name;
        private String gameVersion = EvidenceScenario.DEFAULT_GAME;
        private VariantSpec variant = VariantSpec.vanilla();
        private EvidenceDomain domain;
        private final Map<String, String> options = new LinkedHashMap<String, String>();
        private final List<ScenarioAction> steps = new ArrayList<ScenarioAction>();
        private final List<ScenarioObservation> observations = new ArrayList<ScenarioObservation>();

        Builder(String name) {
            this.name = name;
        }

        public Builder game(String gameVersion) {
            this.gameVersion = gameVersion;
            return this;
        }

        public Builder variant(String variant) {
            this.variant = VariantSpec.parse(variant);
            return this;
        }

        public Builder variant(VariantSpec variant) {
            if (variant == null) {
                throw new NullPointerException("variant");
            }
            this.variant = variant;
            return this;
        }

        public Builder modVariant(String loader, String... mods) {
            this.variant = VariantSpec.of(loader, Arrays.asList(mods));
            return this;
        }

        public Builder domain(EvidenceDomain domain) {
            if (domain == null) {
                throw new NullPointerException("domain");
            }
            this.domain = domain;
            return this;
        }

        public Builder domain(String domainId) {
            return domain(EvidenceDomain.parse(domainId));
        }

        public Builder option(String key, String value) {
            options.put(key, value);
            return this;
        }

        public Builder seed(long seed) {
            return option("seed", Long.toString(seed));
        }

        public Builder ticks(int ticks) {
            return option("ticks", Integer.toString(ticks));
        }

        public Builder preload(int preload) {
            return option("preload", Integer.toString(preload));
        }

        public Builder mobs(boolean enabled) {
            return option("mobs", enabled ? "1" : "0");
        }

        public Builder anchor(String anchor) {
            return option("anchor", anchor);
        }

        public Builder digestEvery(int ticks) {
            return option("digest-every", Integer.toString(ticks));
        }

        public Builder dimension(int dimension) {
            return option("dimension", Integer.toString(dimension));
        }

        public Builder worldMode(String mode) {
            return option("world", mode);
        }

        public Builder renderMode(String mode) {
            return option("render", mode);
        }

        public Builder difficulty(int difficulty) {
            return option("difficulty", Integer.toString(difficulty));
        }

        public Builder entityRadius(int radius) {
            return option("entity-radius", Integer.toString(radius));
        }

        public Builder saveCase(String caseName) {
            return option("case", caseName);
        }

        public Builder scene(String sceneName) {
            return option("scene", sceneName);
        }

        public Builder side(String side) {
            return option("side", side);
        }

        public Builder at(int tick, String op, String... args) {
            steps.add(ScenarioAction.at(tick, op, Arrays.asList(args)));
            return this;
        }

        public Builder setBlock(int tick, int x, String y, int z, int id, int meta) {
            return at(tick, "set", Integer.toString(x), y, Integer.toString(z),
                    Integer.toString(id), Integer.toString(meta));
        }

        public Builder breakBlock(int tick, int x, String y, int z) {
            return at(tick, "break", Integer.toString(x), y, Integer.toString(z));
        }

        public Builder useBlock(int tick, int x, String y, int z, int side,
                int item, int count, int damage) {
            return at(tick, "use", Integer.toString(x), y, Integer.toString(z),
                    Integer.toString(side), Integer.toString(item),
                    Integer.toString(count), Integer.toString(damage));
        }

        public Builder spawnEntity(int tick, int x, String y, int z, String entityName, int yaw) {
            return at(tick, "spawn", Integer.toString(x), y, Integer.toString(z),
                    entityName, Integer.toString(yaw));
        }

        public Builder key(int tick, String keyName, String state) {
            return at(tick, "key", keyName, state);
        }

        public Builder mouse(int tick, int button, String state) {
            return at(tick, "mouse", Integer.toString(button), state);
        }

        public Builder step(String op, String... args) {
            steps.add(ScenarioAction.directive(op, Arrays.asList(args)));
            return this;
        }

        public Builder observe(String kind, String... args) {
            observations.add(ScenarioObservation.of(kind, Arrays.asList(args)));
            return this;
        }

        public Builder observeTwinsMatch() {
            return observe("twins-match");
        }

        public Builder observeContains(String text) {
            return observe("contains", text);
        }

        public Builder observeMinTicks(int ticks) {
            return observe("min-ticks", Integer.toString(ticks));
        }

        public Builder observeBlockStateSeen(int id, int meta) {
            return observe("block-state-seen", Integer.toString(id), Integer.toString(meta));
        }

        public Builder observeChunkCount(int count) {
            return observe("chunk-count", Integer.toString(count));
        }

        public Builder observeMarker(String... tokens) {
            observations.add(ScenarioObservation.of("marker",
                    tokens == null ? Collections.<String>emptyList() : Arrays.asList(tokens)));
            return this;
        }

        public EvidenceScenario build() {
            if (domain == null) {
                throw new IllegalStateException("scenario domain is required");
            }
            return new EvidenceScenario(name, gameVersion, variant, domain,
                    options, steps, observations);
        }
    }
}
