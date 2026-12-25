package worldline.b173;

import java.util.Map;
import net.minecraft.src.IInventory;
import net.minecraft.src.ItemStack;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.TileEntity;
import net.minecraft.src.World;
import worldline.api.BlockPosition;
import worldline.api.RemoteItemStack;

/** Block entity id and container slot reads and writes at one position. */
final class B173Containers {
    private B173Containers() {}

    static int size(World world, BlockPosition position) {
        IInventory inventory = inventory(world, position);
        return inventory == null ? -1 : inventory.getSizeInventory();
    }

    static RemoteItemStack slot(World world, BlockPosition position, int slot) {
        ItemStack stack = require(world, position, slot).getStackInSlot(slot);
        return stack == null ? null : new RemoteItemStack(stack.itemID, stack.stackSize, stack.getItemDamage());
    }

    static void set(World world, BlockPosition position, int slot, RemoteItemStack stack) {
        IInventory inventory = require(world, position, slot);
        inventory.setInventorySlotContents(slot, stack == null ? null
                : new ItemStack(stack.legacyId(), stack.count(), stack.damage()));
        inventory.onInventoryChanged();
    }

    static String tileEntityId(World world, BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
        NBTTagCompound tag = tag(world, position);
        return tag == null ? null : tag.getString("id");
    }

    static Map<String, Object> savedData(World world, BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
        NBTTagCompound tag = tag(world, position);
        return tag == null ? null : B173SavedData.of(tag);
    }

    static boolean setSavedData(World world, BlockPosition position, Map<String, Object> data) {
        if (data == null) throw new NullPointerException("data");
        NBTTagCompound tag = tag(world, position);
        if (tag == null) return false;
        B173TagWriter.merge(tag, data);
        TileEntity entity = world.getBlockTileEntity(position.x(), position.y(), position.z());
        entity.readFromNBT(tag);
        entity.onInventoryChanged();
        return true;
    }

    private static NBTTagCompound tag(World world, BlockPosition position) {
        TileEntity entity = world.getBlockTileEntity(position.x(), position.y(), position.z());
        if (entity == null) return null;
        NBTTagCompound tag = new NBTTagCompound();
        entity.writeToNBT(tag);
        return tag;
    }

    private static IInventory require(World world, BlockPosition position, int slot) {
        IInventory inventory = inventory(world, position);
        if (inventory == null) throw new IllegalStateException("no container at " + position);
        if (slot < 0 || slot >= inventory.getSizeInventory())
            throw new IllegalArgumentException("container slot out of range: " + slot);
        return inventory;
    }

    private static IInventory inventory(World world, BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
        Object value = world.getBlockTileEntity(position.x(), position.y(), position.z());
        return value instanceof IInventory ? (IInventory) value : null;
    }
}
