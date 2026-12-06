package worldline.probe.ornithe.client.mixin;

import net.minecraft.unmapped.C_44627882; // ChunkSource (cl)
import net.minecraft.unmapped.C_49004282; // OverworldChunkGenerator (yf)
import net.minecraft.unmapped.C_64041439; // World (fd)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldline.probe.ornithe.client.WorldlineOrnitheClientProbe;

/** Injects deterministic single-block probe placement at the end of overworld chunk decoration. */
@Mixin(C_49004282.class)
public abstract class ChunkGeneratorMixin {
    @Shadow
    private C_64041439 f_17282142; // world

    @Inject(method = "m_31974134(Lnet/minecraft/unmapped/C_44627882;II)V", at = @At("RETURN"))
    private void worldline_decorateChunk(C_44627882 source, int chunkX, int chunkZ, CallbackInfo ci) {
        WorldlineOrnitheClientProbe.decorateChunk(this.f_17282142, chunkX, chunkZ);
    }
}
