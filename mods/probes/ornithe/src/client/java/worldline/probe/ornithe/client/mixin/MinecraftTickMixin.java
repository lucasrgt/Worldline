package worldline.probe.ornithe.client.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldline.probe.ornithe.client.WorldlineOrnitheClientInit;

/** Injects deterministic per-tick client probe callback at the end of Minecraft.runTick. */
@Mixin(Minecraft.class)
public abstract class MinecraftTickMixin {
    @Inject(method = "m_67975642()V", at = @At("RETURN"))
    private void worldline_onClientTick(CallbackInfo ci) {
        WorldlineOrnitheClientInit.onClientTick((Minecraft) (Object) this);
    }
}
