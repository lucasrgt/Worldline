package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.src.EntityPlayerSP;
import net.minecraft.src.ItemStack;
import worldline.api.GamePlayer;
import worldline.api.ItemCensus;
import worldline.api.RemoteItemStack;

/** Neutral live player handle over the controlled local player. */
final class B173Player extends B173Entity implements GamePlayer {
    private final B173ClientBackend owner;
    private final EntityPlayerSP player;

    B173Player(B173ClientBackend owner, EntityPlayerSP player) {
        super(owner, player); this.owner = owner; this.player = player;
    }

    @Override public String username() { return value().username; }

    @Override public int health() { return value().health; }

    @Override public double eyeHeight() { return value().yOffset; }

    @Override public int selectedHotbarSlot() { return value().inventory.currentItem; }

    @Override public void selectHotbarSlot(int slot) {
        if (slot < 0 || slot > 8) throw new IllegalArgumentException("hotbar slot must be 0..8");
        value().inventory.currentItem = slot;
    }

    @Override public void look(float yaw, float pitch) {
        if (!(Math.abs(yaw) <= 360000.0F) || !(Math.abs(pitch) <= 90.0F))
            throw new IllegalArgumentException("pitch must be -90..90 and yaw a finite angle");
        EntityPlayerSP value = value();
        value.rotationYaw = value.prevRotationYaw = yaw;
        value.rotationPitch = value.prevRotationPitch = pitch;
    }
    @Override public float yaw() { return value().rotationYaw; }
    @Override public float pitch() { return value().rotationPitch; }

    @Override public RemoteItemStack heldItem() {
        ItemStack stack = value().inventory.getCurrentItem();
        return stack == null ? null : new RemoteItemStack(stack.itemID, stack.stackSize, stack.getItemDamage());
    }

    @Override public void give(int itemId, int count) {
        if (itemId < 0 || count < 1 || count > 64 * 36) {
            throw new IllegalArgumentException("invalid give request");
        }
        int remaining = count;
        while (remaining > 0) {
            int chunk = Math.min(remaining, value().inventory.getInventoryStackLimit());
            ItemStack stack = new ItemStack(itemId, chunk, 0);
            value().inventory.addItemStackToInventory(stack);
            int added = chunk - stack.stackSize;
            if (added == 0) throw new IllegalStateException("inventory is full");
            remaining -= added;
        }
        value().inventory.onInventoryChanged();
    }

    @Override public ItemCensus items() {
        ItemCensus census = B173Items.add(ItemCensus.empty(), value().inventory.mainInventory);
        census = B173Items.add(census, value().inventory.armorInventory);
        return B173Items.add(census, value().inventory.getItemStack());
    }

    @Override public List<RemoteItemStack> slots() {
        List<RemoteItemStack> result = new ArrayList<>();
        for (int slot = 0; slot < value().inventory.getSizeInventory(); slot++) {
            ItemStack stack = value().inventory.getStackInSlot(slot);
            result.add(stack == null ? null
                    : new RemoteItemStack(stack.itemID, stack.stackSize, stack.getItemDamage()));
        }
        return Collections.unmodifiableList(result);
    }

    @Override public void setSlot(int slot, RemoteItemStack stack) {
        if (slot < 0 || slot >= value().inventory.getSizeInventory())
            throw new IllegalArgumentException("no inventory slot " + slot);
        value().inventory.setInventorySlotContents(slot, stack == null ? null
                : new ItemStack(stack.legacyId(), stack.count(), stack.damage()));
        value().inventory.onInventoryChanged();
    }

    @Override public worldline.api.WearCensus wear() {
        return B173Items.wear(value().inventory.mainInventory)
                .plus(B173Items.wear(value().inventory.armorInventory))
                .plus(B173Items.wear(value().inventory.getItemStack()));
    }

    private EntityPlayerSP value() { owner.client(); return player; }
}
