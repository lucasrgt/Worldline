package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_29639016; // PlayerManager (fc)
import net.minecraft.unmapped.C_49202226; // ServerPlayerEntity (dl)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldline.probe.ornithe.WorldlineOrnitheServerProbe;

/** Emits the 0xE7 login probe packet after a player joins the server. */
@Mixin(C_29639016.class)
public abstract class PlayerManagerMixin {
    @Inject(method = "m_43884899(Lnet/minecraft/unmapped/C_49202226;)V", at = @At("RETURN"))
    private void worldline_onPlayerLogin(C_49202226 player, CallbackInfo ci) {
        WorldlineOrnitheServerProbe.onPlayerLogin(player);
    }
}
