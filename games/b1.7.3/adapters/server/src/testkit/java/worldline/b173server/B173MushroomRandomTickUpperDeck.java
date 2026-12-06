package worldline.b173server;

import java.util.function.DoubleConsumer;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;

/** Adds three closed 1-block-tall upper random-tick decks above the lower arena roof. */
final class B173MushroomRandomTickUpperDeck {
    private B173MushroomRandomTickUpperDeck() {
    }

    static void build(B173WireClient client, int[] used, DoubleConsumer stationY)
            throws Exception {
        for (int floorDy : new int[] {4, 6, 8}) {
            stationY.accept(71.0D + floorDy + 3.0D);
            walls(client, used, floorDy + 1);
            roof(client, used, floorDy + 2);
        }
    }

    static void reloadHotbar(B173WireClient client, int source, int emptied) throws Exception {
        for (int tick = 0; tick < 40 && !client.inventory().slot(emptied).empty(); tick++) {
            client.sustainTicks(1);
        }
        client.clickPersonalSlot(source);
        client.sustainTicks(1);
        client.clickPersonalSlot(36);
        client.sustainTicks(1);
    }

    private static void walls(B173WireClient client, int[] used, int level) throws Exception {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) == 3) {
                B173MushroomRandomTickStructure.stone(client, used,
                        B173MushroomRandomTickStructure.at(dx, level - 1, dz),
                        BlockFace.UP);
            }
        }
    }

    private static void roof(B173WireClient client, int[] used, int dy) throws Exception {
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (Math.max(Math.abs(dx), Math.abs(dz)) == 3) {
                B173MushroomRandomTickStructure.stone(client, used,
                        B173MushroomRandomTickStructure.at(dx, dy - 1, dz), BlockFace.UP);
            }
        }
        for (int radius = 2; radius >= 0; radius--) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == radius) {
                        roofCell(client, used, dx, dz, dy, radius);
                    }
                }
            }
        }
    }

    private static void roofCell(B173WireClient client, int[] used, int dx, int dz, int dy,
            int radius) throws Exception {
        BlockPosition support;
        BlockFace face;
        if (Math.abs(dx) == radius) {
            support = B173MushroomRandomTickStructure.at(
                    dx + (dx >= 0 ? 1 : -1), dy, dz);
            face = dx >= 0 ? BlockFace.WEST : BlockFace.EAST;
        } else {
            support = B173MushroomRandomTickStructure.at(
                    dx, dy, dz + (dz >= 0 ? 1 : -1));
            face = dz >= 0 ? BlockFace.NORTH : BlockFace.SOUTH;
        }
        B173MushroomRandomTickStructure.stone(client, used, support, face);
    }
}
