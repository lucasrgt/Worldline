package worldline.profiling;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * A deterministic camera journey around one focus point, driven by ticks rather than wall time, so every run of
 * every build sees the same poses on the same frames. Ten phases of equal length each stress one kind of
 * visibility change: a still view, a full yaw turn, a pitch sweep, a lateral strafe, a dolly in and out, an orbit,
 * a vertical scan, a pass behind an occluder, hops to distant chunks and a recovery sway at home. Frame costs that
 * appear only when the view changes show up at the phase transitions.
 *
 * <p>Poses are in the caller's coordinates. {@code y} is the feet; the eye is {@link #EYE} above it. Yaw follows
 * the game: 0 looks towards +Z, 90 towards -X; positive pitch looks down.
 */
public final class CameraJourney {
    public static final List<String> PHASES = Collections.unmodifiableList(java.util.Arrays.asList(
            "static", "yaw", "pitch", "strafe", "dolly", "orbit", "vertical-scan", "occlusion", "chunk-teleports",
            "recovery"));
    public static final double EYE = 1.62D;
    private static final int[][] HOPS = {{1, 0}, {1, 1}, {-1, 1}, {-1, -1}, {0, 0}};

    private final double fx, fy, fz, radius, height;
    private final int phaseTicks, teleport;

    private CameraJourney(double fx, double fy, double fz, double radius, double height, int phaseTicks,
            int teleport) {
        require(radius >= 2D && height >= 0D, "radius must be at least 2 and height not negative");
        require(phaseTicks >= HOPS.length * 2, "a phase needs at least " + HOPS.length * 2 + " ticks");
        require(teleport >= 16, "chunk teleports must leave the focus chunk (16 blocks or more)");
        this.fx = fx;
        this.fy = fy;
        this.fz = fz;
        this.radius = radius;
        this.height = height;
        this.phaseTicks = phaseTicks;
        this.teleport = teleport;
    }

    /** The default journey around (x, y, z): radius 12, eye 4 blocks above the focus, 40 ticks per phase. */
    public static CameraJourney around(double x, double y, double z) {
        return new CameraJourney(x, y, z, 12D, 4D, 40, 256);
    }

    public CameraJourney radius(double value) {
        return new CameraJourney(fx, fy, fz, value, height, phaseTicks, teleport);
    }

    public CameraJourney height(double value) {
        return new CameraJourney(fx, fy, fz, radius, value, phaseTicks, teleport);
    }

    public CameraJourney phaseTicks(int value) {
        return new CameraJourney(fx, fy, fz, radius, height, value, teleport);
    }

    public CameraJourney teleport(int value) {
        return new CameraJourney(fx, fy, fz, radius, height, phaseTicks, value);
    }

    public int phaseTicks() {
        return phaseTicks;
    }

    public int ticks() {
        return PHASES.size() * phaseTicks;
    }

    /** The phase index of journey tick TICK (0-based). */
    public int phaseAt(int tick) {
        require(tick >= 0 && tick < ticks(), "tick outside the journey: " + tick);
        return tick / phaseTicks;
    }

    /** The camera pose at journey tick TICK (0-based). */
    public Pose pose(int tick) {
        int phase = phaseAt(tick);
        int local = tick - phase * phaseTicks;
        double t = local / (double) phaseTicks;
        double y = fy + height;
        double homeZ = fz - radius;
        switch (phase) {
            case 0:
                return facing(fx, y, homeZ);
            case 1:
                Pose home = facing(fx, y, homeZ);
                return new Pose(fx, y, homeZ, home.yaw + 360D * t, home.pitch);
            case 2:
                return new Pose(fx, y, homeZ, facing(fx, y, homeZ).yaw, -70D + 140D * t);
            case 3:
                return new Pose(fx - radius + 2D * radius * t, y, homeZ, 0D, facing(fx, y, homeZ).pitch);
            case 4:
                return facing(fx, y, fz - radius * (2D - 1.6D * triangle(t)));
            case 5:
                double angle = 2D * Math.PI * t;
                return facing(fx + radius * Math.sin(angle), y, fz - radius * Math.cos(angle));
            case 6:
                return facing(fx, fy + 3D * Math.max(height, 4D) * triangle(t), homeZ);
            case 7:
                return facing(fx - radius + 2D * radius * t, fy, homeZ);
            case 8:
                int[] hop = HOPS[Math.min(HOPS.length - 1, local * HOPS.length / phaseTicks)];
                Pose base = facing(fx, y, homeZ);
                return new Pose(fx + hop[0] * teleport, y, homeZ + hop[1] * teleport, base.yaw, base.pitch);
            default:
                double sway = Math.sin(2D * Math.PI * t);
                Pose rest = facing(fx, y, homeZ);
                return new Pose(fx, y, homeZ + Math.sin(4D * Math.PI * t) * radius / 4D, rest.yaw + 25D * sway,
                        rest.pitch);
        }
    }

    /**
     * The wall the occlusion phase passes behind, as {x1, y1, z1, x2, y2, z2} block corners: halfway between the
     * camera's line and the focus, as wide as half the radius and taller than the eye. A scene builds it so the
     * focus leaves and re-enters the view mid-phase.
     */
    public int[] occluder() {
        int z = (int) Math.floor(fz - radius / 2D);
        int half = (int) Math.max(1D, Math.floor(radius / 4D));
        int x = (int) Math.floor(fx);
        int y = (int) Math.floor(fy);
        return new int[] {x - half, y, z, x + half, y + (int) Math.ceil(EYE + 2D), z};
    }

    /** Client-script lines from FIRST: a teleport and a look on every tick, so no frame depends on physics. */
    public List<String> scriptOps(int first) {
        List<String> out = new ArrayList<String>();
        for (int tick = 0; tick < ticks(); tick++) {
            Pose p = pose(tick);
            out.add("@ " + (first + tick) + " tp " + num(p.x) + " " + num(p.y) + " " + num(p.z));
            out.add("@ " + (first + tick) + " look " + num(p.yaw) + " " + num(p.pitch));
        }
        return out;
    }

    /** `camera-journey 1` text: one `pose TICK PHASE X Y Z YAW PITCH` line per tick. */
    public String poseText() {
        StringBuilder out = new StringBuilder("camera-journey 1\n");
        out.append("phase-ticks ").append(phaseTicks).append('\n');
        for (int tick = 0; tick < ticks(); tick++) {
            Pose p = pose(tick);
            out.append("pose ").append(tick).append(' ').append(PHASES.get(phaseAt(tick))).append(' ').append(num(p.x))
                    .append(' ').append(num(p.y)).append(' ').append(num(p.z)).append(' ').append(num(p.yaw))
                    .append(' ').append(num(p.pitch)).append('\n');
        }
        return out.toString();
    }

    private Pose facing(double x, double y, double z) {
        double dx = fx - x, dz = fz - z, dy = fy - (y + EYE);
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        double pitch = -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        return new Pose(x, y, z, yaw, pitch);
    }

    /** Three decimals, never a negative zero, so equal poses always print the same text. */
    static String num(double value) {
        return String.format(Locale.ROOT, "%.3f", Math.round(value * 1000D) / 1000D + 0D);
    }

    private static double triangle(double t) {
        return t < 0.5D ? t * 2D : (1D - t) * 2D;
    }

    private static void require(boolean condition, String message) {
        if (!condition)
            throw new IllegalArgumentException(message);
    }

    /** One camera pose; pitch is clamped to the game's range. */
    public static final class Pose {
        public final double x, y, z, yaw, pitch;

        Pose(double x, double y, double z, double yaw, double pitch) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = Math.max(-89D, Math.min(89D, pitch));
        }
    }
}
