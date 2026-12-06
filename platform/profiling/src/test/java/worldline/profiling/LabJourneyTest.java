package worldline.profiling;

import java.util.List;

/** The camera journey's poses, the journey frame analysis and the flame graph, on synthetic data. */
final class LabJourneyTest {
    private LabJourneyTest() {
    }

    static void run() {
        poses();
        script();
        frames();
        flame();
        System.out.println("LabJourneyTest passed");
    }

    private static void poses() {
        CameraJourney journey = CameraJourney.around(0.5D, 64D, 0.5D);
        require(journey.ticks() == 400 && journey.phaseAt(0) == 0 && journey.phaseAt(399) == 9
                && journey.phaseAt(40) == 1, "journey phase layout drifted");
        CameraJourney.Pose home = journey.pose(0);
        require(near(home.x, 0.5D) && near(home.z, -11.5D) && near(home.y, 68D) && near(home.yaw, 0D)
                && home.pitch > 0D && home.pitch < 45D, "the static pose must look down at the focus from -Z");
        require(near(journey.pose(60).yaw - home.yaw, 180D), "the yaw phase turns half way at its middle");
        require(near(journey.pose(80).pitch, -70D) && journey.pose(119).pitch > 60D, "the pitch phase sweeps");
        require(near(journey.pose(120).x, -11.5D) && near(journey.pose(140).x, 0.5D), "the strafe crosses");
        CameraJourney.Pose dollyFar = journey.pose(160), dollyNear = journey.pose(180);
        require(near(dollyFar.z, -23.5D) && dollyNear.z > -5D, "the dolly moves in and back out");
        CameraJourney.Pose orbitHalf = journey.pose(220);
        require(near(orbitHalf.z, 12.5D) && Math.abs(orbitHalf.yaw) > 179D, "the orbit faces the focus behind it");
        require(journey.pose(260).y > journey.pose(240).y + 10D, "the vertical scan rises");
        int[] wall = journey.occluder();
        CameraJourney.Pose behind = journey.pose(300);
        require(wall[0] <= behind.x && behind.x <= wall[3] && wall[2] > behind.z && wall[2] < 0.5D
                && wall[4] > behind.y + CameraJourney.EYE, "the occluder must stand between camera and focus");
        require(near(journey.pose(320).x, 256.5D) && near(journey.pose(336).z, 244.5D)
                && near(journey.pose(359).x, 0.5D), "chunk teleports hop away and return home");
        require(near(journey.pose(360).z, home.z) && near(journey.pose(360).yaw, home.yaw), "recovery starts home");
        require(journey.poseText().equals(CameraJourney.around(0.5D, 64D, 0.5D).poseText()), "poses must repeat");
        require(journey.poseText().startsWith("camera-journey 1\nphase-ticks 40\npose 0 static 0.500 68.000"),
                "pose text format drifted");
        rejects(() -> journey.phaseTicks(5));
        rejects(() -> journey.teleport(8));
        rejects(() -> journey.pose(400));
    }

    private static void script() {
        List<String> ops = CameraJourney.around(0, 0, 0).phaseTicks(10).scriptOps(5);
        require(ops.size() == 200 && ops.get(0).startsWith("@ 5 tp 0.000 4.000 -12.000")
                && ops.get(1).startsWith("@ 5 look 0.000 ") && ops.get(199).startsWith("@ 104 look"),
                "journey script lines drifted");
        String occluder = LabCommand.journey(new String[] {"occluder", "0", "64", "0", "radius=8"});
        require(occluder.equals("-2 64 -4 2 68 -4\n"), "occluder command drifted: " + occluder);
        rejects(() -> LabCommand.journey(new String[] {"poses", "0", "0", "0", "speed=2"}));
    }

    private static void frames() {
        StringBuilder text = new StringBuilder("journey-frames 1\nrender world chunk-rebuild\n");
        for (int run = 0; run < 2; run++) {
            text.append("f -1 90000000 1 1\n"); // warm-up: outside the journey
            for (int tick = 0; tick < 400; tick++) {
                long world = 8_000_000L, rebuild = 2_000_000L;
                if (tick == 320)
                    rebuild = 70_000_000L; // the first teleport hop rebuilds every chunk
                if (tick == 150)
                    world = 30_000_000L; // one hitch inside the strafe
                text.append("f ").append(tick).append(' ').append(world + rebuild).append(' ').append(world)
                        .append(' ').append(rebuild).append('\n');
            }
        }
        String json = JourneyFrames.parse(text.toString()).json(CameraJourney.around(0, 0, 0));
        require(json.startsWith("{\"phaseTicks\":40,\"window\":5,\"phases\":[{\"name\":\"static\",\"frames\":80,"
                + "\"meanMs\":10.0000,\"p50Ms\":10.0000,\"p99Ms\":10.0000"), "phase stats drifted: " + json);
        require(json.contains("{\"name\":\"strafe\",\"frames\":80,\"meanMs\":10.5500,\"p50Ms\":10.0000,"
                + "\"p99Ms\":32.0000,\"maxMs\":32.0000,\"hitches\":2"), "strafe hitch drifted");
        require(json.contains("{\"from\":\"occlusion\",\"to\":\"chunk-teleports\",\"tick\":320,"
                + "\"worstMs\":78.0000,\"steadyP50Ms\":10.0000,\"ratio\":7.8000,\"hitches\":2,"
                + "\"cause\":\"chunk-rebuild\",\"causeMs\":68.0000}"), "teleport transition drifted: " + json);
        require(json.contains("\"series\":[[0,10.0000],[1,10.0000]") && json.endsWith("[399,10.0000]]}"),
                "series drifted");
        rejects(() -> JourneyFrames.parse("journey-frames 2\n"));
        rejects(() -> JourneyFrames.parse("journey-frames 1\nrender a b\nf 1 2 3\n"));
    }

    private static void flame() {
        String folded = "minecraft:World.tick;slowmod:SlowTE.tick 60\nminecraft:World.tick;jdk:<b> 30\n"
                + "harness:Main.run 10\n";
        String svg = FlameGraph.svg(folded, "Build A");
        require(svg.startsWith("<svg") && svg.contains("Build A (100 samples)") && svg.contains("&lt;b&gt;")
                && svg.contains("fill=\"#8fb996\"") && svg.contains("fill=\"hsl(") && count(svg, "<rect") == 5
                && svg.contains("<title>slowmod:SlowTE.tick 60 (60.0%)</title>"), "flame graph drifted: " + svg);
        require(svg.equals(FlameGraph.svg(folded, "Build A")), "flame graphs must repeat");
        require(FlameGraph.colour("loader:modloader:ModLoader.tick").equals("#d9c27a")
                && FlameGraph.colour("mod-a:X.y").equals(FlameGraph.colour("mod-a:Z.w")), "owner colours drifted");
        require(FlameGraph.svg("", "empty").contains("(0 samples)"), "an empty profile still renders");
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1))
            count++;
        return count;
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    private static void rejects(Runnable action) {
        boolean rejected = false;
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            rejected = true;
        }
        require(rejected, "invalid lab input was accepted");
    }

    private static void require(boolean condition, String message) {
        if (!condition)
            throw new AssertionError(message);
    }
}
