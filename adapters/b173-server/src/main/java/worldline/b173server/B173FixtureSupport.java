package worldline.b173server;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.PlayerPose;
import worldline.api.RemoteWorldView;

/** Reusable packet-level fixture operations shared by official b1.7.3 smoke oracles. */
public final class B173FixtureSupport {
    private B173FixtureSupport() { }

    public static PlayerPose stepMove(B173WireClient actor, PlayerPose pose,
            double tx, double ty, double tz, int steps, int ticks) {
        PlayerPose here = pose;
        for (int left = steps; left >= 1; left--) {
            double dx = (tx - here.x()) / left, dy = (ty - here.y()) / left,
                    dz = (tz - here.z()) / left;
            here = actor.moveAndObserve(dx, dy, dz, left == 1 ? ticks : 1).resulting();
        }
        return here;
    }

    public static RemoteWorldView awaitBlockOrAge(B173WireClient session, BlockPosition position,
            BlockState expected) {
        if (expected.legacyId() != 81 || expected.metadata() != 0) {
            return session.awaitBlock(position, expected);
        }
        int cx = Math.floorDiv(position.x(), 16), cz = Math.floorDiv(position.z(), 16);
        RemoteWorldView world = session.awaitRemoteChunk(cx, cz);
        if (world.blockAt(position.x(), position.y(), position.z()).legacyId() == 81) return world;
        for (int tick = 0; tick < 100; tick++) {
            world = session.sustainTicks(1);
            if (world.blockAt(position.x(), position.y(), position.z()).legacyId() == 81) {
                return world;
            }
        }
        throw new IllegalStateException("cactus placement absent at " + position);
    }

    public static void awaitDimensionChange(B173WireClient actor, int expectedDimension,
            String message) {
        for (int extra = 0; extra < 120 && actor.dimension() != expectedDimension; extra++) {
            actor.sustainTicks(1);
        }
        if (actor.awaitDimension(expectedDimension) != expectedDimension) {
            throw new IllegalStateException(message);
        }
    }

    public static BlockPosition place(B173WireClient client, BlockPosition support,
            BlockFace face, int legacyId) throws Exception {
        return place(client, support, face, new BlockState(legacyId, 0));
    }

    public static BlockPosition place(B173WireClient client, BlockPosition support,
            BlockFace face, BlockState expected) throws Exception {
        BlockPosition target = face.adjacent(support);
        client.placeHeldBlock(support, face);
        client.awaitBlock(target, expected);
        return target;
    }

    public static void awaitPlayers(B173DedicatedServer server, int expected) throws Exception {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (server.players().size() == expected) return;
            Thread.sleep(100L);
        }
        throw new IllegalStateException("player count drift");
    }

    public static BlockPosition raiseColumn(B173WireClient client, BlockPosition support,
            int blocks) throws Exception {
        if (blocks < 0) throw new IllegalArgumentException("negative column height");
        BlockPosition top = support;
        for (int index = 0; index < blocks; index++) {
            top = place(client, top, BlockFace.UP, 1);
            client.moveAndObserve(0D, 1D, 0D, 1);
        }
        return top;
    }

    public static int local(int coordinate, int chunk) {
        return coordinate - chunk * 16;
    }

    public static boolean water(int legacyId) {
        return legacyId == 8 || legacyId == 9;
    }

    public static String sha(String value) throws Exception {
        byte[] bytes = MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder result = new StringBuilder();
        for (byte item : bytes) result.append(String.format("%02x", item & 255));
        return result.toString();
    }
}
