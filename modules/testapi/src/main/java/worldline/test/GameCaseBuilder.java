package worldline.test;

import java.nio.file.Path;

/** The Playtest name for {@link TestCaseBuilder}: same settings, and the body gets a {@link GameContext}. */
public final class GameCaseBuilder {
    private final TestCaseBuilder settings;

    GameCaseBuilder(TestCaseBuilder settings) { this.settings = settings; }

    public GameCaseBuilder runtime(String value) { settings.runtime(value); return this; }
    public GameCaseBuilder seed(long value) { settings.seed(value); return this; }
    public GameCaseBuilder mod(String value) { settings.mod(value); return this; }
    public GameCaseBuilder mod(Path value) { settings.mod(value); return this; }
    public GameCaseBuilder world(String value) { settings.world(value); return this; }
    public GameCaseBuilder world(Path value) { settings.world(value); return this; }
    public GameCaseBuilder runtimeOption(String key, String value) {
        settings.runtimeOption(key, value); return this;
    }

    /** Builds the test. A check left without {@code atTick} runs when the body returns. */
    public TestCase run(GameBody body) {
        if (body == null) throw new NullPointerException("body");
        return settings.run(context -> {
            GameContext game = new GameContext(context);
            body.run(game);
            game.flush();
        });
    }
}
