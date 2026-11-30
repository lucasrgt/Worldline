package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_03562565; // Packet (gt)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoker for Packet.register (gt.a). */
@Mixin(C_03562565.class)
public interface PacketInvoker {
    @Invoker("m_06518219")
    static void worldline_register(int id, boolean clientBound, boolean serverBound, Class<?> type) {
        throw new AssertionError();
    }
}
