package worldline.probe.stationapi;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.modificationstation.stationapi.api.template.item.TemplateItem;
import net.modificationstation.stationapi.api.util.Identifier;

/** Probe item with deterministic right-click use for StationAPI. */
public final class ProbeItem extends TemplateItem {
    private int useCount;

    public ProbeItem(Identifier identifier) {
        super(identifier);
        setMaxCount(1);
        setTranslationKey(identifier);
    }

    @Override
    public ItemStack use(ItemStack stack, World world, PlayerEntity player) {
        useCount++;
        stack.setDamage((stack.getDamage() + 1) & 0x7FFF);
        int bx = (int) Math.floor(player.x);
        int by = (int) Math.floor(player.y) - 1;
        int bz = (int) Math.floor(player.z);
        if (WorldlineProbeMod.probeBlock != null
                && world.getBlockId(bx, by, bz) == WorldlineProbeMod.probeBlock.id) {
            world.scheduleBlockUpdate(bx, by, bz,
                    WorldlineProbeMod.probeBlock.id, ProbeBlock.SCHEDULED_DELAY);
        }
        if (!world.isRemote) {
            WorldlineProbeMod.sendProbeMessage(player, useCount, "item_use");
        }
        return stack;
    }

    public int useCount() {
        return useCount;
    }
}
