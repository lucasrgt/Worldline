package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_42042215; // EntityMap (nl)
import net.minecraft.unmapped.C_42232651; // Entity (lq)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldline.probe.ornithe.ProbeWalkerEntity;

/** Registers tracking range and update interval for ProbeWalkerEntity. */
@Mixin(C_42042215.class)
public abstract class EntityMapMixin {
    @Shadow
    public abstract void m_97551589(C_42232651 entity, int range, int interval);

    @Inject(method = "m_49280525(Lnet/minecraft/unmapped/C_42232651;)V", at = @At("HEAD"), cancellable = true)
    private void worldline_trackWalker(C_42232651 entity, CallbackInfo ci) {
        if (entity instanceof ProbeWalkerEntity) {
            m_97551589(entity, 64, 5);
            ci.cancel();
        }
    }
}
