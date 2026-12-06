package worldline.probe.ornithe;

import net.minecraft.unmapped.C_40996800; // PlayerEntity (em)
import net.minecraft.unmapped.C_49202226; // ServerPlayerEntity (dl)
import net.minecraft.unmapped.C_64041439; // World (dj)
import net.minecraft.unmapped.C_88708284; // ItemStack (fy)
import net.minecraft.unmapped.C_98888256; // Item (ej)

/** Probe item with deterministic right-click use on Calamus gen2. */
public final class ProbeItem extends C_98888256 {
    private int useCount;

    public ProbeItem(int shiftedItemId) {
        super(shiftedItemId - 256);
        m_30881980(1); // setMaxStackSize
        m_96083490("worldlineProbeItem"); // setKey
    }

    @Override
    public C_88708284 m_94551825(C_88708284 stack, C_64041439 world, C_40996800 player) { // startUsing
        useCount++;
        stack.m_88755881((stack.m_21098843() + 1) & 0x7FFF); // setDamage((getMetadata() + 1) & 0x7FFF)
        int bx = (int) Math.floor(player.f_78826675); // x
        int by = (int) Math.floor(player.f_31030949) - 1; // y
        int bz = (int) Math.floor(player.f_97691941); // z
        if (world.m_33234383(bx, by, bz) == WorldlineOrnitheProbe.PROBE_BLOCK_ID) { // getBlock
            world.m_26749924(bx, by, bz, WorldlineOrnitheProbe.PROBE_BLOCK_ID,
                    ProbeBlock.SCHEDULED_DELAY); // scheduleTick
        }
        if (player instanceof C_49202226 serverPlayer) {
            WorldlineOrnitheServerProbe.sendProbePacket(serverPlayer, useCount, "item_use");
        }
        return stack;
    }

    public int useCount() {
        return useCount;
    }
}
