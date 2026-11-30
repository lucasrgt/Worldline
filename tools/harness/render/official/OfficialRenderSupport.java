import java.util.HashMap;

/** No-op offscreen subclasses for official JAR StatFileWriter (xi) and MouseHelper (vy). */
final class OfficialRenderSupport {
  private OfficialRenderSupport() {
  }

  static xi newStatWriter() {
    NoopStats stats = RenderReflect.allocate(NoopStats.class);
    RenderReflect.set(stats, xi.class, "a", new HashMap<Object, Object>());
    RenderReflect.set(stats, xi.class, "b", new HashMap<Object, Object>());
    return stats;
  }

  static vy newMouseHelper() {
    return RenderReflect.allocate(NoopMouse.class);
  }

  static yo newSoundManager() {
    return RenderReflect.allocate(NoopSound.class);
  }

  static final class NoopSound extends yo {
    private NoopSound() {
    }

    @Override
    public void a() {
    }
  }

  static final class NoopStats extends xi {
    private NoopStats() {
      super(null, null);
    }

    @Override
    public void c() {
    }

    @Override
    public void d() {
    }
  }

  static final class NoopMouse extends vy {
    private NoopMouse() {
      super(null);
    }

    @Override
    public void a() {
    }

    @Override
    public void b() {
    }

    @Override
    public void c() { // mouseXYChange, vanilla body: the stand-in Mouse reports probe deltas only
      this.a = org.lwjgl.input.Mouse.getDX();
      this.b = org.lwjgl.input.Mouse.getDY();
    }
  }
}
