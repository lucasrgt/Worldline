package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_44627882; // ChunkSource (bl)
import net.minecraft.unmapped.C_49004282; // OverworldChunkGenerator (pk)
import net.minecraft.unmapped.C_64041439; // World (dj)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import worldline.probe.ornithe.WorldlineOrnitheProbe;

/** Injects deterministic single-block probe placement at the end of overworld chunk decoration. */
@Mixin(C_49004282.class)
public abstract class ChunkGeneratorMixin {
    @Shadow
    private C_64041439 f_17282142; // world (pk.p)

    @Inject(method = "m_31974134(Lnet/minecraft/unmapped/C_44627882;II)V", at = @At("RETURN"))
    private void worldline_decorateChunk(C_44627882 source, int chunkX, int chunkZ, CallbackInfo ci) {
        WorldlineOrnitheProbe.decorateChunk(this.f_17282142, chunkX, chunkZ);
    }
}
