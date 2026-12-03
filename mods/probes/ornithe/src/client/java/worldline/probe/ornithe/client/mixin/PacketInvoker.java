package worldline.probe.ornithe.client.mixin;

import net.minecraft.unmapped.C_03562565; // Packet (ki)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoker for Packet.register on Calamus gen2 client. */
@Mixin(C_03562565.class)
public interface PacketInvoker {
    @Invoker("m_06518219")
    static void worldline_register(int id, boolean clientBound, boolean serverBound, Class<?> type) {
        throw new AssertionError();
    }
}
