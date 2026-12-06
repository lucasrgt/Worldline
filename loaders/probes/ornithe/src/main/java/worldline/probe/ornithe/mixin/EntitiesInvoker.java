package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_72103717; // Entities (ga)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoker for Entities.register (ga.a). */
@Mixin(C_72103717.class)
public interface EntitiesInvoker {
    @Invoker("m_31406157")
    static void worldline_register(Class<?> type, String name, int id) {
        throw new AssertionError();
    }
}
