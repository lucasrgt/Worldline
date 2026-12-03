package worldline.probe.ornithe.client.mixin;

import net.minecraft.unmapped.C_40735137; // BlockEntity (ow)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoker for BlockEntity.register on Calamus gen2 client. */
@Mixin(C_40735137.class)
public interface BlockEntityInvoker {
    @Invoker("m_65032370")
    static void worldline_register(Class<?> type, String id) {
        throw new AssertionError();
    }
}
