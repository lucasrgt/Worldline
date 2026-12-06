import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

/** Fixture Mixin overwriting the stand-in class's method. */
@Mixin(xq.class)
public class PdMixinA {
    @Overwrite
    public int value() {
        return 3;
    }
}
