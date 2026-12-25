package worldline.b173;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.src.AxisAlignedBB;
import net.minecraft.src.Block;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MathHelper;
import net.minecraft.src.MovingObjectPosition;
import net.minecraft.src.NextTickListEntry;
import net.minecraft.src.TileEntity;
import net.minecraft.src.TileEntityPiston;
import net.minecraft.src.Vec3D;
import net.minecraft.src.World;
import worldline.api.BlockFace;
import worldline.api.BlockPosition;

/** What a player or the game does to one block: a right click, a tick or redstone power. */
final class B173Actions {
    private static final String TICK_ORDER = "@f:net/minecraft/src/World:scheduledTickTreeSet";
    private static final String TICK_SET = "@f:net/minecraft/src/World:scheduledTickSet";
    private static final int TORCH = 76, LEVER = 69, POWERED = 8, TOP = 1;

    private B173Actions() {}

    /** The right click of Minecraft.clickMouse, with the head turned to the block while it lasts. */
    static void use(Minecraft client, BlockPosition at, BlockFace face) {
        World world = client.theWorld;
        EntityPlayer player = client.thePlayer;
        float yaw = player.rotationYaw, pitch = player.rotationPitch;
        float lastYaw = player.prevRotationYaw, lastPitch = player.prevRotationPitch;
        int side = face == null ? side(world, player, at) : face.ordinal();
        look(player, middle(world, at));
        try {
            ItemStack held = player.inventory.getCurrentItem();
            boolean used = client.playerController.sendPlaceBlock(player, world, held, at.x(), at.y(), at.z(), side);
            if (used) player.swingItem();
            if (held == null) return;
            if (held.stackSize == 0) player.inventory.mainInventory[player.inventory.currentItem] = null;
            held = player.inventory.getCurrentItem();
            if (!used && held != null) client.playerController.sendUseItem(player, world, held);
        } finally {
            player.rotationYaw = yaw; player.rotationPitch = pitch;
            player.prevRotationYaw = lastYaw; player.prevRotationPitch = lastPitch;
        }
    }

    static boolean randomTick(World world, BlockPosition at) {
        int id = world.getBlockId(at.x(), at.y(), at.z());
        if (id == 0 || !Block.tickOnLoad[id]) return false;
        Block.blocksList[id].updateTick(world, at.x(), at.y(), at.z(), world.rand);
        return true;
    }

    static boolean scheduledTick(World world, BlockPosition at) {
        for (NextTickListEntry entry : pending(world)) {
            if (entry.xCoord != at.x() || entry.yCoord != at.y() || entry.zCoord != at.z()) continue;
            ((Collection<?>) B173Reflect.get(World.class, TICK_ORDER, world)).remove(entry);
            ((Collection<?>) B173Reflect.get(World.class, TICK_SET, world)).remove(entry);
            Block.blocksList[entry.blockID].updateTick(world, at.x(), at.y(), at.z(), world.rand);
            return true;
        }
        return false;
    }

    static List<BlockPosition> moving(World world) {
        List<BlockPosition> result = new ArrayList<>();
        for (NextTickListEntry entry : pending(world))
            result.add(new BlockPosition(entry.xCoord, entry.yCoord, entry.zCoord));
        for (Object value : world.loadedTileEntityList) if (value instanceof TileEntityPiston) {
            TileEntity piston = (TileEntity) value;
            result.add(new BlockPosition(piston.xCoord, piston.yCoord, piston.zCoord));
        }
        return Collections.unmodifiableList(result);
    }

    static BlockPosition power(World world, BlockPosition at) {
        int id = world.getBlockId(at.x(), at.y(), at.z());
        if (id == 0) return torch(world, at);
        return world.isBlockNormalCube(at.x(), at.y(), at.z()) ? lever(world, at) : null;
    }

    /** In the order the game runs them, without those whose block is gone. */
    private static List<NextTickListEntry> pending(World world) {
        List<NextTickListEntry> result = new ArrayList<>();
        for (Object value : (Collection<?>) B173Reflect.get(World.class, TICK_ORDER, world)) {
            NextTickListEntry entry = (NextTickListEntry) value;
            if (entry.blockID > 0 && world.getBlockId(entry.xCoord, entry.yCoord, entry.zCoord) == entry.blockID)
                result.add(entry);
        }
        return result;
    }

    /** On the floor, or on the first wall: a torch does not power the block that holds it. */
    private static BlockPosition torch(World world, BlockPosition at) {
        int x = at.x(), y = at.y(), z = at.z();
        int metadata = world.isBlockNormalCube(x, y - 1, z) ? 5 : world.isBlockNormalCube(x - 1, y, z) ? 1
                : world.isBlockNormalCube(x + 1, y, z) ? 2 : world.isBlockNormalCube(x, y, z - 1) ? 3
                : world.isBlockNormalCube(x, y, z + 1) ? 4 : 0;
        return metadata != 0 && world.setBlockAndMetadataWithNotify(x, y, z, TORCH, metadata) ? at : null;
    }

    private static BlockPosition lever(World world, BlockPosition at) {
        int[][] walls = {{1, 0, 0, 1}, {-1, 0, 0, 2}, {0, 0, 1, 3}, {0, 0, -1, 4}, {0, 1, 0, 5}};
        for (int[] wall : walls) {
            int x = at.x() + wall[0], y = at.y() + wall[1], z = at.z() + wall[2];
            if (world.getBlockId(x, y, z) != 0) continue;
            world.setBlockAndMetadataWithNotify(x, y, z, LEVER, wall[3] | POWERED);
            world.notifyBlocksOfNeighborChange(at.x(), at.y(), at.z(), LEVER);
            return new BlockPosition(x, y, z);
        }
        return null;
    }

    private static int side(World world, EntityPlayer player, BlockPosition at) {
        Block block = Block.blocksList[world.getBlockId(at.x(), at.y(), at.z())];
        MovingObjectPosition hit = block == null ? null : block.collisionRayTrace(world, at.x(), at.y(), at.z(),
                Vec3D.createVector(player.posX, player.posY, player.posZ), middle(world, at));
        return hit == null ? TOP : hit.sideHit;
    }

    /** The middle of the block's outline, which for a lever or a slab is not that of the whole cube. */
    private static Vec3D middle(World world, BlockPosition at) {
        Block block = Block.blocksList[world.getBlockId(at.x(), at.y(), at.z())];
        if (block == null) return Vec3D.createVector(at.x() + 0.5D, at.y() + 0.5D, at.z() + 0.5D);
        block.setBlockBoundsBasedOnState(world, at.x(), at.y(), at.z());
        AxisAlignedBB box = block.getSelectedBoundingBoxFromPool(world, at.x(), at.y(), at.z());
        return Vec3D.createVector((box.minX + box.maxX) / 2, (box.minY + box.maxY) / 2, (box.minZ + box.maxZ) / 2);
    }

    private static void look(EntityPlayer player, Vec3D target) {
        double x = target.xCoord - player.posX, y = target.yCoord - player.posY, z = target.zCoord - player.posZ;
        player.rotationYaw = player.prevRotationYaw = (float) Math.toDegrees(Math.atan2(-x, z));
        player.rotationPitch = player.prevRotationPitch =
                (float) -Math.toDegrees(Math.atan2(y, MathHelper.sqrt_double(x * x + z * z)));
    }
}
