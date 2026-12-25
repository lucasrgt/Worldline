package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.IntSupplier;
import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.IWorldAccess;
import net.minecraft.src.Item;
import net.minecraft.src.ItemRecord;
import net.minecraft.src.TileEntity;
import net.minecraft.src.World;
import worldline.api.GamePosition;
import worldline.api.WorldEffect;

/**
 * Listens to the world as the renderer does and keeps the sounds and particles it is asked for. The
 * renderer turns numbered events, such as 1003 for a door, into sounds; in the controlled client,
 * which has no renderer in its world, this class does it.
 */
final class B173Effects implements IWorldAccess {
    private static final int LIMIT = 200_000;
    private static final int BREAK = 2001;
    private final List<WorldEffect> sounds = new ArrayList<>();
    private final List<WorldEffect> particles = new ArrayList<>();
    private final IntSupplier tick;
    private final Random doors;
    private World world;
    private boolean rendered;

    B173Effects(IntSupplier tick, long seed) { this.tick = tick; doors = new Random(seed); }

    /** Listens to a world; {@code rendered} when the renderer of the client listens to it too. */
    void listen(World value, boolean rendered) {
        world = value; this.rendered = rendered;
        world.addWorldAccess(this);
    }

    List<WorldEffect> sounds() { return Collections.unmodifiableList(new ArrayList<>(sounds)); }

    List<WorldEffect> particles() { return Collections.unmodifiableList(new ArrayList<>(particles)); }

    @Override public void playSound(String name, double x, double y, double z, float volume, float pitch) {
        add(sounds, name, x, y, z, volume, pitch);
    }

    @Override public void spawnParticle(String name, double x, double y, double z, double vx, double vy, double vz) {
        add(particles, name, x, y, z, 0F, 0F);
    }

    /** A record plays under its own name; the game stops one with no name. */
    @Override public void playRecord(String name, int x, int y, int z) {
        if (name != null) add(sounds, name, x, y, z, 1F, 1F);
    }

    @Override public void func_28136_a(EntityPlayer player, int event, int x, int y, int z, int data) {
        double mx = x + 0.5D, my = y + 0.5D, mz = z + 0.5D;
        if (event == BREAK) {
            Block block = Block.blocksList[data & 255];
            if (block != null) playSound(block.stepSound.stepSoundDir(), mx, my, mz,
                    (block.stepSound.getVolume() + 1F) / 2F, block.stepSound.getPitch() * 0.8F);
        } else if (!rendered) {
            if (event == 1000) playSound("random.click", x, y, z, 1F, 1F);
            else if (event == 1001) playSound("random.click", x, y, z, 1F, 1.2F);
            else if (event == 1002) playSound("random.bow", x, y, z, 1F, 1.2F);
            else if (event == 1003) playSound(doors.nextBoolean() ? "random.door_open" : "random.door_close",
                    mx, my, mz, 1F, world.rand.nextFloat() * 0.1F + 0.9F);
            else if (event == 1004) playSound("random.fizz", x + 0.5F, y + 0.5F, z + 0.5F, 0.5F,
                    2.6F + (world.rand.nextFloat() - world.rand.nextFloat()) * 0.8F);
            else if (event == 1005) playRecord(Item.itemsList[data] instanceof ItemRecord
                    ? ((ItemRecord) Item.itemsList[data]).recordName : null, x, y, z);
        }
    }

    private void add(List<WorldEffect> list, String name, double x, double y, double z, float volume, float pitch) {
        if (list.size() == LIMIT) throw new IllegalStateException("a test may hear or see " + LIMIT + " effects");
        list.add(new WorldEffect(name, new GamePosition(x, y, z), volume, pitch, tick.getAsInt()));
    }

    @Override public void markBlockAndNeighborsNeedsUpdate(int x, int y, int z) {}
    @Override public void markBlockRangeNeedsUpdate(int x1, int y1, int z1, int x2, int y2, int z2) {}
    @Override public void obtainEntitySkin(Entity entity) {}
    @Override public void releaseEntitySkin(Entity entity) {}
    @Override public void updateAllRenderers() {}
    @Override public void doNothingWithTileEntity(int x, int y, int z, TileEntity entity) {}
}
