import java.util.HashMap;
import net.minecraft.src.MouseHelper;
import net.minecraft.src.SoundManager;
import net.minecraft.src.StatFileWriter;

/** No-op offscreen subclasses preventing AWT cursor grabs and background sync/audio threads. */
final class MappedRenderSupport {
  private MappedRenderSupport() {
  }

  static StatFileWriter newStatWriter() {
    NoopStats stats = RenderReflect.allocate(NoopStats.class);
    RenderReflect.set(stats, StatFileWriter.class, "field_25102_a", new HashMap<Object, Object>());
    RenderReflect.set(stats, StatFileWriter.class, "field_25101_b", new HashMap<Object, Object>());
    return stats;
  }

  static MouseHelper newMouseHelper() {
    return RenderReflect.allocate(NoopMouse.class);
  }

  static SoundManager newSoundManager() {
    return RenderReflect.allocate(NoopSound.class);
  }

  static final class NoopSound extends SoundManager {
    private NoopSound() {
    }

    @Override
    public void onSoundOptionsChanged() {
    }
  }

  static final class NoopStats extends StatFileWriter {
    private NoopStats() {
      super(null, null);
    }

    @Override
    public void syncStats() {
    }

    @Override
    public void func_27178_d() {
    }
  }

  static final class NoopMouse extends MouseHelper {
    private NoopMouse() {
      super(null);
    }

    @Override
    public void grabMouseCursor() {
      this.deltaX = 0;
      this.deltaY = 0;
    }

    @Override
    public void ungrabMouseCursor() {
    }

    @Override
    public void mouseXYChange() { // vanilla body: the stand-in Mouse reports probe deltas only
      this.deltaX = org.lwjgl.input.Mouse.getDX();
      this.deltaY = org.lwjgl.input.Mouse.getDY();
    }
  }
}
