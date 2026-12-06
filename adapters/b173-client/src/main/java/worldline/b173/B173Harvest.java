package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.src.Block;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.ItemStack;
import net.minecraft.src.World;
import worldline.api.BlockPosition;
import worldline.api.RemoteItemStack;

/** Breaking a block as the local player, and spawning and reading item entities. */
final class B173Harvest {
    private B173Harvest() {}

    static boolean breakBlock(World world, EntityPlayer player, BlockPosition position, int toolItemId) {
        if (position == null) throw new NullPointerException("position");
        int x = position.x(), y = position.y(), z = position.z();
        int id = world.getBlockId(x, y, z), metadata = world.getBlockMetadata(x, y, z);
        Block block = id == 0 ? null : Block.blocksList[id];
        if (block == null) return false;
        int slot = player.inventory.currentItem;
        ItemStack held = player.inventory.mainInventory[slot];
        player.inventory.mainInventory[slot] = toolItemId == 0 ? null : new ItemStack(toolItemId, 1, 0);
        try {
            boolean removed = world.setBlockWithNotify(x, y, z, 0);
            if (removed) block.onBlockDestroyedByPlayer(world, x, y, z, metadata);
            if (removed && player.canHarvestBlock(block)) block.harvestBlock(world, player, x, y, z, metadata);
            return removed;
        } finally {
            player.inventory.mainInventory[slot] = held;
        }
    }

    static EntityItem spawn(World world, RemoteItemStack stack, worldline.api.GamePosition position) {
        if (stack == null || position == null) throw new NullPointerException("item spawn");
        EntityItem entity = new EntityItem(world, position.x(), position.y(), position.z(),
                new ItemStack(stack.legacyId(), stack.count(), stack.damage()));
        if (!world.entityJoinedWorld(entity)) throw new IllegalStateException("world rejected the item entity");
        return entity;
    }

    static List<RemoteItemStack> dropped(World world) {
        List<RemoteItemStack> stacks = new ArrayList<>();
        for (Object value : world.loadedEntityList) {
            if (!(value instanceof EntityItem)) continue;
            ItemStack stack = ((EntityItem) value).item;
            stacks.add(new RemoteItemStack(stack.itemID, stack.stackSize, stack.getItemDamage()));
        }
        return Collections.unmodifiableList(stacks);
    }
}
