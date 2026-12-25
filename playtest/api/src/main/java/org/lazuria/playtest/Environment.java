package org.lazuria.playtest;

import worldline.api.GameWorld;

/** Conditions a test starts in: {@code time(13000).rain()}. Each method returns a new environment. */
public final class Environment {
    static final Environment DEFAULT = new Environment(null, false, false, null, null);
    private static final int HARDEST = 3;
    private final Long time;
    private final boolean rain, thunder;
    private final Integer difficulty;
    private final Pos spawn;

    private Environment(Long time, boolean rain, boolean thunder, Integer difficulty, Pos spawn) {
        this.time = time; this.rain = rain; this.thunder = thunder;
        this.difficulty = difficulty; this.spawn = spawn;
    }

    /** World time in ticks: 0 is sunrise, 6000 noon, 13000 nightfall and 18000 midnight. */
    public Environment time(long value) {
        if (value < 0) throw new IllegalArgumentException("the time must not be negative");
        return new Environment(value, rain, thunder, difficulty, spawn);
    }

    /** Rain, for as long as the test runs. */
    public Environment rain() { return new Environment(time, true, thunder, difficulty, spawn); }

    /** Rain and thunder, for as long as the test runs. */
    public Environment thunder() { return new Environment(time, true, true, difficulty, spawn); }

    /** 0 peaceful, as every test starts, 1 easy, 2 normal or 3 hard. */
    public Environment difficulty(int value) {
        if (value < 0 || value > HARDEST) throw new IllegalArgumentException("difficulty must be 0..3");
        return new Environment(time, rain, thunder, value, spawn);
    }

    /** The spawn point of the world. */
    public Environment spawn(Pos value) {
        if (value == null) throw new NullPointerException("spawn");
        return new Environment(time, rain, thunder, difficulty, value);
    }

    void apply(GameWorld world) {
        if (time != null) world.setTime(time);
        if (rain) world.setWeather(true, thunder);
        if (difficulty != null) world.setDifficulty(difficulty);
        if (spawn != null) world.setSpawnPoint(spawn);
    }

    @Override public String toString() {
        return (time == null ? "" : "time " + time + " ") + (thunder ? "thunder " : rain ? "rain " : "")
                + (difficulty == null ? "" : "difficulty " + difficulty + " ")
                + (spawn == null ? "" : "spawn " + spawn);
    }
}
