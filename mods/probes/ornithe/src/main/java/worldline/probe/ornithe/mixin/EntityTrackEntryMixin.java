package worldline.probe.ornithe.mixin;

import net.minecraft.unmapped.C_03408293; // AddEntityPacket (ls)
import net.minecraft.unmapped.C_03562565; // Packet (gt)
import net.minecraft.unmapped.C_42232651; // Entity (lq)
import net.minecraft.unmapped.C_77505663; // EntityTrackerEntry (ff)
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import worldline.probe.ornithe.ProbeWalkerEntity;
import worldline.probe.ornithe.WorldlineOrnitheProbe;

/** Emits a deterministic AddEntityPacket for tracked ProbeWalkerEntity instances. */
@Mixin(C_77505663.class)
public abstract class EntityTrackEntryMixin {
    @Shadow
    public C_42232651 f_73571998; // entity (ff.a)

    @Inject(method = "m_34009689()Lnet/minecraft/unmapped/C_03562565;", at = @At("HEAD"), cancellable = true)
    private void worldline_walkerSpawnPacket(CallbackInfoReturnable<C_03562565> cir) {
        if (this.f_73571998 instanceof ProbeWalkerEntity) {
            cir.setReturnValue(new C_03408293(this.f_73571998, WorldlineOrnitheProbe.PROBE_ENTITY_ID));
        }
    }
}
