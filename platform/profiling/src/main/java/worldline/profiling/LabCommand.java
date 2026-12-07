package worldline.profiling;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;

/**
 * The optimization lab's Java tools, for the Doctor and other callers that run them as a process:
 *
 * <pre>
 * journey poses|script|occluder FX FY FZ [radius=R] [height=H] [phase-ticks=N] [teleport=D] [first=T]
 * frames PHASE_TICKS FRAMES_FILE           the JourneyFrames analysis as JSON
 * flame FOLDED_FILE TITLE SVG_FILE         a flame graph
 * </pre>
 *
 * Output goes to standard output unless a file is named.
 */
public final class LabCommand {
    private LabCommand() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0)
            throw new IllegalArgumentException("usage: LabCommand journey|frames|flame ...");
        String command = args[0];
        if (command.equals("journey") && args.length >= 5) {
            System.out.print(journey(Arrays.copyOfRange(args, 1, args.length)));
        } else if (command.equals("frames") && args.length == 3) {
            CameraJourney journey = CameraJourney.around(0, 0, 0).phaseTicks(Integer.parseInt(args[1]));
            System.out.println(JourneyFrames.parse(read(args[2])).json(journey));
        } else if (command.equals("flame") && args.length == 4) {
            Files.write(Paths.get(args[3]), FlameGraph.svg(read(args[1]), args[2]).getBytes(StandardCharsets.UTF_8));
        } else {
            throw new IllegalArgumentException("unknown or incomplete command: " + String.join(" ", args));
        }
    }

    static String journey(String[] args) {
        CameraJourney journey = CameraJourney.around(Double.parseDouble(args[1]), Double.parseDouble(args[2]),
                Double.parseDouble(args[3]));
        int first = 1;
        for (String option : Arrays.copyOfRange(args, 4, args.length)) {
            String[] kv = option.split("=", 2);
            if (kv.length != 2)
                throw new IllegalArgumentException("expected key=value: " + option);
            if (kv[0].equals("radius"))
                journey = journey.radius(Double.parseDouble(kv[1]));
            else if (kv[0].equals("height"))
                journey = journey.height(Double.parseDouble(kv[1]));
            else if (kv[0].equals("phase-ticks"))
                journey = journey.phaseTicks(Integer.parseInt(kv[1]));
            else if (kv[0].equals("teleport"))
                journey = journey.teleport(Integer.parseInt(kv[1]));
            else if (kv[0].equals("first"))
                first = Integer.parseInt(kv[1]);
            else
                throw new IllegalArgumentException("unknown journey option: " + kv[0]);
        }
        if (args[0].equals("poses"))
            return journey.poseText();
        if (args[0].equals("script"))
            return String.join("\n", journey.scriptOps(first)) + "\n";
        if (args[0].equals("occluder")) {
            StringBuilder out = new StringBuilder();
            for (int value : journey.occluder())
                out.append(out.length() == 0 ? "" : " ").append(value);
            return out.append('\n').toString();
        }
        throw new IllegalArgumentException("journey poses, script or occluder: " + args[0]);
    }

    private static String read(String path) throws IOException {
        Path file = Paths.get(path);
        return new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
    }
}
