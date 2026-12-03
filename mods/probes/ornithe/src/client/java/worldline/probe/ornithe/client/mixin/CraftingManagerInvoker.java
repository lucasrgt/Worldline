package worldline.probe.ornithe.client.mixin;

import net.minecraft.unmapped.C_70737137; // CraftingManager (hk)
import net.minecraft.unmapped.C_88708284; // ItemStack (iz)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoker for CraftingManager.registerShaped on Calamus gen2 client. */
@Mixin(C_70737137.class)
public interface CraftingManagerInvoker {
    @Invoker("m_71559598")
    void worldline_registerShaped(C_88708284 result, Object... ingredients);
}
