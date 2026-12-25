package org.lazuria.playtest;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The world a test starts in, from {@code game()}. Inside {@code describe(name, game, body)} it begins
 * with the settings of the group, and what a test sets replaces them.
 */
public final class GameCaseBuilder {
    private static final long WORLDGEN_MILLIS = 60_000L;
    private final Map<String, Consumer<TestCaseBuilder>> settings = new LinkedHashMap<>();
    private final Set<String> chosen = new HashSet<>();
    private final Playtest.Names names;
    private final GameSetup setup;

    /** The settings of the group around this test, or null, and the names its spec declared. */
    GameCaseBuilder(GameCaseBuilder group, Playtest.Names names) {
        this.names = names;
        setup = group == null ? new GameSetup() : group.setup.copy();
        if (group != null) settings.putAll(group.settings);
    }

    public GameCaseBuilder runtime(String value) { return set("runtime", test -> test.runtime(value)); }
    public GameCaseBuilder seed(long value) { return set("seed", test -> test.seed(value)); }

    /** The seed as typed in the Create World screen: a whole number, or the hash code of any other text. */
    public GameCaseBuilder seed(String text) {
        if (text == null || text.trim().isEmpty()) throw new IllegalArgumentException("seed is blank");
        try { return seed(Long.parseLong(text)); }
        catch (NumberFormatException words) { return seed(text.hashCode()); }
    }

    /** The time limit of one attempt in milliseconds: 5,000 unless set, and 60,000 for {@link #worldgen}. */
    public GameCaseBuilder timeout(long millis) { return set("timeout", test -> test.timeout(millis)); }

    /** Every check waits up to 200 ticks to pass, as if it ended in {@code within(200)}. */
    public GameCaseBuilder autoTick() { return autoTick(GameContext.AUTO_TICKS); }
    public GameCaseBuilder autoTick(int maximum) {
        if (maximum < 1) throw new IllegalArgumentException("auto-tick needs at least 1 tick");
        setup.autoTicks = maximum; return this;
    }

    /** Checks run at once; the game moves only when the test ticks it. */
    public GameCaseBuilder manualTick() { setup.autoTicks = 0; return this; }

    public GameCaseBuilder mod(String value) { return set("mod", test -> test.mod(value)); }
    public GameCaseBuilder mod(Path value) { return set("mod", test -> test.mod(value)); }
    public GameCaseBuilder world(String value) { return set("world", test -> test.world(value)); }
    public GameCaseBuilder world(Path value) { return set("world", test -> test.world(value)); }
    public GameCaseBuilder runtimeOption(String key, String value) {
        return set("option " + key, test -> test.runtimeOption(key, value));
    }

    /**
     * Starts in the terrain that the seed generates, in place of flat stone. The player stands on the
     * surface at x 0 and z 0.
     */
    public GameCaseBuilder worldgen() { return runtimeOption("world", "generated"); }

    /** Starts in a named environment: one the spec declared, or a file in {@code src/playtest/environments}. */
    public GameCaseBuilder environment(String name) {
        names.environments.checked(name);
        setup.environment = () -> names.environments.find(name); return this;
    }

    public GameCaseBuilder environment(Environment environment) {
        if (environment == null) throw new NullPointerException("environment");
        setup.environment = () -> environment; return this;
    }

    /** Builds a named structure first: one the spec declared, or a file in {@code src/playtest/fixtures}. */
    public GameCaseBuilder fixture(String name) {
        names.fixtures.checked(name);
        setup.fixture = () -> names.fixtures.find(name); return this;
    }

    public GameCaseBuilder fixture(Fixture fixture) {
        if (fixture == null) throw new NullPointerException("fixture");
        setup.fixture = () -> fixture; return this;
    }

    /** Runs {@code ticks} ticks before the test, which still starts at tick 0. */
    public GameCaseBuilder setupTicks(int ticks) {
        if (ticks < 0) throw new IllegalArgumentException("setup ticks must not be negative");
        setup.setupTicks = ticks; return this;
    }

    /** Runs the test once per rotation, with the fixture and {@code ctx.rel} turned: {@code rotations(ALL)}. */
    public GameCaseBuilder rotations(List<Rotation> turns) {
        if (turns.isEmpty()) throw new IllegalArgumentException("no rotation");
        setup.rotations = Collections.unmodifiableList(new ArrayList<>(new LinkedHashSet<>(turns))); return this;
    }

    public GameCaseBuilder rotations(Rotation... turns) { return rotations(Arrays.asList(turns)); }

    /** Puts the fixture in an empty world, where a block that appears outside its box fails the test. */
    public GameCaseBuilder sealed() { setup.sealed = true; return this; }

    /**
     * Builds the test. The game ticks the local player, so it falls, walks and picks items up
     * (runtime option {@code player=ticked}, unless the test sets {@code player} itself).
     */
    public TestCase run(GameBody body) {
        if (body == null) throw new NullPointerException("body");
        boolean generated = settings.containsKey("option world");
        setup.check(generated);
        TestCaseBuilder test = new TestCaseBuilder();
        for (Consumer<TestCaseBuilder> setting : settings.values()) setting.accept(test);
        if (generated && !settings.containsKey("timeout")) test.timeout(WORLDGEN_MILLIS);
        if (!settings.containsKey("option player")) test.runtimeOption("player", "ticked");
        if (setup.sealed) test.runtimeOption("world", "empty");
        return test.run(setup.copy(), context -> GameContext.of(context).body(body));
    }

    /** Checks a setting now, so that its error points at its line, and keeps it for {@link #run}. */
    private GameCaseBuilder set(String name, Consumer<TestCaseBuilder> setting) {
        setting.accept(new TestCaseBuilder());
        if (!chosen.add(name)) throw new IllegalArgumentException(name + " is already configured");
        settings.put(name, setting); return this;
    }
}
