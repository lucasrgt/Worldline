package worldline.testkit;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import worldline.testapi.Scenarios;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;
import worldline.testmodel.ScenarioObservation;

/** The part of {@link PlaytestRunnerTest} for the observations of one tick and the error of a game. */
final class TickObservationCases {
    private static final String SERVER = "lockstep-trace 1\nspawn 60 64 66\nb 60 90 66 1 0\nsetup time=0\n"
            + "t 1 time=1\nb 61 101 66 55 0\np 0 alice play chp=20 pos=404ac00000000000,0 hp=20\n"
            + "p 1 bob play chp=20 hp=7\ne 6 Pig 404ec00000000000 0\nw -1\nb 61 101 66 87 0\ne 7 Pig 0 0\n"
            + "t 2 time=2\nb 61 101 66 55 15\ni spawn 61 102 66 Pig 0 1\nend 2\n";
    private static final String CLIENT = "client-trace 1\norigin 0 64 0 player=0\nsetup time=0\n"
            + "t 1 time=1\np 3fe0000000000000 4050 0 0 0 0 c3340000 0 g=0 hp=20\nb 3 64 0 55 14\n"
            + "s step.grass 2\nf smoke 1\n"
            + "t 2 time=2\n";

    private TickObservationCases() {
    }

    static void run() throws IOException {
        holds(SERVER, "block-at", "0", "0", "90", "0", "1", "0");
        holds(SERVER, "block-at", "1", "1", "101", "0", "55", "0");
        holds(SERVER, "block-at", "2", "1", "101", "0", "55");
        fails(SERVER, "it is 55:15 since tick 2", "block-at", "2", "1", "101", "0", "55", "14");
        fails(SERVER, "it is 55:0 since tick 1", "block-at", "1", "1", "101", "0", "5");
        fails(SERVER, "only the changes", "block-at", "2", "9", "101", "0", "55");
        fails(SERVER, "no tick 3", "block-at", "3", "1", "101", "0", "55");
        holds(SERVER, "player-at", "1", "alice", "hp=20", "pos=53.5,0");
        holds(SERVER, "player-at", "1", "1", "hp=7");
        fails(SERVER, "hp is 7", "player-at", "1", "bob", "hp=20");
        fails(SERVER, "no mana", "player-at", "1", "bob", "mana=1");
        fails(SERVER, "no such player", "player-at", "1", "carol", "hp=20");
        holds(SERVER, "entities-at", "1", "Pig", "1");
        fails(SERVER, "there are 0", "entities-at", "2", "Pig", "1");
        holds(SERVER, "line-at", "2", "i", "spawn", "*", "*", "*", "Pig");
        fails(SERVER, "no such line", "line-at", "1", "i", "spawn");
        holds(SERVER, "no-line", "e", "*", "Creeper");
        fails(SERVER, "broke at tick 1", "no-line", "e", "*", "Pig");
        holds(CLIENT, "block-at", "1", "3", "0", "0", "55", "14");
        holds(CLIENT, "player-at", "1", "player", "x=0.5", "yaw=-180", "hp=20");
        fails(CLIENT, "x is 0.5", "player-at", "1", "player", "x=1");
        holds(CLIENT, "sound-at", "1", "step.grass");
        holds(CLIENT, "particle-at", "1", "smoke", "1");
        fails(CLIENT, "there are only step.grass 2", "sound-at", "1", "step.grass", "1");
        fails(CLIENT, "there are none", "sound-at", "2", "step.grass");
        fails(SERVER, "only a client trace", "sound-at", "1", "step.grass");
        refused("write observe block-at", "block-at", "x", "1", "1", "1", "1");
        refused("each one a whole number", "block-at", "1", "1", "1", "1", "stone");
        refused("write observe block-at", "block-at", "1", "1");
        refused("unsupported observation kind", "block-on");
        api();
        log();
    }

    private static void api() {
        EvidenceScenario scenario = Scenarios.scenario("ticks").domain(EvidenceDomain.SERVER_SIMULATION)
                .observeBlockAt(2, 1, 101, 0, 55, 15).observePlayerAt(1, "alice", "hp=20")
                .observeEntitiesAt(1, "Pig", 1).observeLineAt(2, "i", "spawn").observeNoLine("e", "*", "Creeper")
                .build();
        require(Scenarios.scenario("sound").domain(EvidenceDomain.CLIENT_SIMULATION)
                .observeSoundAt(3, "step.grass").build().observations().get(0)
                .equals(ScenarioObservation.of("sound-at", List.of("3", "step.grass"))), "a sound in the API");
        List<String> failures = ObservationEvaluator.evaluate(scenario.observations(), SERVER, "", true);
        require(scenario.observations().size() == 5 && failures.isEmpty(), "the API: " + failures);
    }

    private static void log() throws IOException {
        Path log = Files.createTempFile("game", ".log");
        try {
            Files.writeString(log, "151 recipes\nException in thread \"main\" [Loaded A from x.jar]\nBoom\n"
                    + "\tat a.B.c(B.java:1)\nCaused by: Why\n");
            String message = GameLog.explain("twin failed (see " + log + ")");
            require(message.contains("Caused by: Why") && !message.contains("recipes")
                    && !message.contains("Loaded") && !message.contains("\tat "), "the cause: " + message);
            require(GameLog.explain("no log").equals("no log"), "a message without a log");
        } finally {
            Files.deleteIfExists(log);
        }
    }

    private static List<String> evaluate(String trace, String kind, String... args) {
        return ObservationEvaluator.evaluate(
                List.of(ScenarioObservation.of(kind, Arrays.asList(args))), trace, "", true);
    }

    private static void holds(String trace, String kind, String... args) {
        List<String> failures = evaluate(trace, kind, args);
        require(failures.isEmpty(), "should hold: " + failures);
    }

    private static void fails(String trace, String reason, String kind, String... args) {
        List<String> failures = evaluate(trace, kind, args);
        require(failures.size() == 1 && failures.get(0).contains(reason), reason + " not in " + failures);
    }

    private static void refused(String reason, String kind, String... args) {
        try {
            ObservationEvaluator.validate(List.of(ScenarioObservation.of(kind, Arrays.asList(args))));
        } catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains(reason), reason + " not in " + expected.getMessage());
            return;
        }
        throw new AssertionError("accepted " + kind + " " + Arrays.toString(args));
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
