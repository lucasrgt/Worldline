package org.lazuria.playtest;

import java.nio.file.Path;

/** The Playtest name for {@link TestCaseBuilder}: same settings, and the body gets a {@link GameContext}. */
public final class GameCaseBuilder {
    private final TestCaseBuilder settings;
    private static final long WORLDGEN_MILLIS = 60_000L;
    private boolean player, generated, timed;

    GameCaseBuilder(TestCaseBuilder settings) { this.settings = settings; }

    public GameCaseBuilder runtime(String value) { settings.runtime(value); return this; }
    public GameCaseBuilder seed(long value) { settings.seed(value); return this; }

    /** The seed as typed in the Create World screen: a whole number, or the hash code of any other text. */
    public GameCaseBuilder seed(String text) {
        if (text == null || text.trim().isEmpty()) throw new IllegalArgumentException("seed is blank");
        try { return seed(Long.parseLong(text)); }
        catch (NumberFormatException words) { return seed(text.hashCode()); }
    }

    /** The time limit of one attempt in milliseconds: 5,000 unless set, and 60,000 for {@link #worldgen}. */
    public GameCaseBuilder timeout(long millis) { settings.timeout(millis); timed = true; return this; }

    public GameCaseBuilder mod(String value) { settings.mod(value); return this; }
    public GameCaseBuilder mod(Path value) { settings.mod(value); return this; }
    public GameCaseBuilder world(String value) { settings.world(value); return this; }
    public GameCaseBuilder world(Path value) { settings.world(value); return this; }
    public GameCaseBuilder runtimeOption(String key, String value) {
        settings.runtimeOption(key, value); player |= "player".equals(key); return this;
    }

    /**
     * Starts in the terrain that the seed generates, in place of flat stone. The player stands on the
     * surface at x 0 and z 0.
     */
    public GameCaseBuilder worldgen() {
        settings.runtimeOption("world", "generated"); generated = true; return this;
    }

    /**
     * Builds the test. The game ticks the local player, so it falls, walks and picks items up
     * (runtime option {@code player=ticked}, unless the test sets {@code player} itself). A check
     * left without {@code atTick} runs when the body returns.
     */
    public TestCase run(GameBody body) {
        if (body == null) throw new NullPointerException("body");
        if (generated && !timed) settings.timeout(WORLDGEN_MILLIS);
        if (!player) settings.runtimeOption("player", "ticked");
        return settings.run(context -> {
            GameContext game = new GameContext(context);
            game.activate();
            try {
                body.run(game);
                game.flush();
            } finally {
                GameContext.deactivate();
            }
        });
    }
}
