package worldline.b173;

import net.minecraft.client.Minecraft;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerSP;
import net.minecraft.src.MovementInput;
import net.minecraft.src.World;

/**
 * Records tick-by-tick player movement through the full mapped EntityPlayerSP update
 * (onUpdate -> onLivingUpdate -> moveEntityWithHeading) for a fixed scenario matrix.
 *
 * <p>Each tick records the exact IEEE-754 bits of position and motion plus onGround, so a
 * reimplementation can be compared bit for bit. The official-client twin lives in the
 * controlled-client-tick oracle sources and must produce the identical trace.
 */
public final class B173MovementTrace {
    private static final int X = 8, Y = 65, Z = 8;
    /** name, floor, body, fixture, dx, dy, yaw, strafe, forward, jump, sneak, ticks. */
    private static final String[] SCENARIOS = {
        "walk,1,0,flat,0.5,0,0,0,1,0,0,20", "jump,1,0,flat,0.5,0,0,0,1,1,0,20",
        "fall,1,0,flat,0.5,12,0,0,0,0,0,30", "ice,79,0,flat,0.5,0,0,0,1,0,0,20",
        "soulsand,88,0,flat,0.5,0,0,0,1,0,0,20", "web,1,30,flat,0.5,0,0,0,1,0,0,20",
        "water,1,9,deep,0.5,0,0,0,1,1,0,30", "lava,1,11,flat,0.5,0,0,0,1,0,0,20",
        "ladder,1,0,ladder,1.45,0,90,0,1,0,0,20", "step,1,0,slab,0.5,0,0,0,1,0,0,20",
        "sneakedge,1,0,edge,0.5,0,0,0,1,0,1,60", "strafe,1,0,flat,0.5,0,30,1,1,0,0,20",
        "wall,1,0,wall,0.5,0,0,0,1,0,0,20",
    };

    private B173MovementTrace() {}

    /** Runs every scenario and returns {@code name:tick;tick;...|name:...}. */
    public static String trace(B173Runtime runtime) {
        Minecraft client = runtime.backend().client();
        World world = client.theWorld;
        EntityPlayerSP player = client.thePlayer;
        MovementInput previous = player.movementInput;
        StringBuilder out = new StringBuilder();
        try {
            for (String row : SCENARIOS) {
                if (out.length() > 0) out.append('|');
                out.append(scenario(world, player, row.split(",")));
            }
        } finally {
            player.movementInput = previous;
        }
        return out.toString();
    }

    private static String scenario(World world, EntityPlayerSP player, String[] s) {
        build(world, Integer.parseInt(s[1]), Integer.parseInt(s[2]), s[3]);
        player.movementInput = new Scripted(Float.parseFloat(s[7]), Float.parseFloat(s[8]),
                "1".equals(s[9]), "1".equals(s[10]));
        reset(player, X + Double.parseDouble(s[4]), Y + Double.parseDouble(s[5]),
                Z + 0.5D, Float.parseFloat(s[6]));
        StringBuilder out = new StringBuilder(s[0]).append(':');
        int ticks = Integer.parseInt(s[11]);
        for (int tick = 0; tick < ticks; tick++) {
            player.onUpdate();
            if (tick > 0) out.append(';');
            out.append(bits(player.posX)).append(',').append(bits(player.posY)).append(',')
                    .append(bits(player.posZ)).append(',').append(bits(player.motionX))
                    .append(',').append(bits(player.motionY)).append(',')
                    .append(bits(player.motionZ)).append(',').append(player.onGround ? 1 : 0);
        }
        return out.toString();
    }

    private static void build(World world, int floor, int body, String fixture) {
        // Clear the whole volume first so no fluid from the previous scenario touches the new
        // fixture while it is written (lava beside leftover water would harden to obsidian).
        for (int x = X - 4; x <= X + 4; x++)
            for (int z = Z - 4; z <= Z + 24; z++)
                for (int y = Y + 16; y >= Y - 4; y--)
                    set(world, x, y, z, 0, 0);
        for (int x = X - 4; x <= X + 4; x++)
            for (int z = Z - 4; z <= Z + 24; z++)
                for (int y = Y - 6; y <= Y + 16; y++) {
                    int id = y < Y - 4 ? 1 : y == Y - 1 ? floorAt(fixture, floor, x, z) : 0;
                    if (y == Y && x == X || y == Y + 1 && x == X && "deep".equals(fixture))
                        id = body == 0 ? id : body;
                    set(world, x, y, z, id, 0);
                }
        if ("wall".equals(fixture)) {
            set(world, X, Y, Z + 3, 1, 0);
            set(world, X, Y + 1, Z + 3, 1, 0);
        }
        if ("slab".equals(fixture)) set(world, X, Y, Z + 3, 44, 0);
        if ("ladder".equals(fixture))
            for (int y = Y; y <= Y + 3; y++) {
                set(world, X, y, Z, 1, 0);
                if (y <= Y + 1) set(world, X + 1, y, Z, 65, 5);
            }
    }

    private static int floorAt(String fixture, int floor, int x, int z) {
        if ("edge".equals(fixture) && (z > Z + 2 || x != X)) return 0;
        return floor;
    }

    private static void set(World world, int x, int y, int z, int id, int meta) {
        boolean changed = meta == 0 ? world.setBlockWithNotify(x, y, z, id)
                : world.setBlockAndMetadataWithNotify(x, y, z, id, meta);
        if (!changed && world.getBlockId(x, y, z) != id)
            throw new IllegalStateException("movement fixture write failed at " + x + "," + y + "," + z);
    }

    private static void reset(EntityPlayerSP player, double x, double y, double z, float yaw) {
        player.setLocationAndAngles(x, y, z, yaw, 0F);
        player.motionX = 0D; player.motionY = 0D; player.motionZ = 0D;
        player.onGround = false; player.isCollidedHorizontally = false;
        player.isInWeb = false; player.fire = 0;
        B173Reflect.setFloat(Entity.class, "@f:net/minecraft/src/Entity:fallDistance", player, 0F);
    }

    private static String bits(double value) {
        return Long.toHexString(Double.doubleToRawLongBits(value));
    }

    /** Constant scripted movement keys for one scenario. */
    private static final class Scripted extends MovementInput {
        private final float strafe, forward;
        private final boolean jumping, sneaking;

        Scripted(float strafe, float forward, boolean jumping, boolean sneaking) {
            this.strafe = strafe; this.forward = forward;
            this.jumping = jumping; this.sneaking = sneaking;
        }

        @Override
        public void updatePlayerMoveState(EntityPlayer player) {
            moveStrafe = strafe; moveForward = forward; jump = jumping; sneak = sneaking;
            if (sneaking) {
                moveStrafe = (float) ((double) moveStrafe * 0.3D);
                moveForward = (float) ((double) moveForward * 0.3D);
            }
        }
    }
}
