import java.awt.image.BufferedImage;
import java.io.File;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Headless boundary subclasses for the untouched official Beta 1.7.3 client JAR. Prevents any
 * window, display, OpenGL, cursor, or disk-stats initialization while keeping gameplay, world,
 * physics, inventory, and Protocol 14 networking 100% vanilla.
 */
final class OfficialClientStubs {
  private OfficialClientStubs() {
  }

  static HeadlessMinecraft createClient(String username) {
    System.setProperty("java.awt.headless", "true");
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display must never be created in headless mode");
    }
    Keyboard.worldlineReset();
    Mouse.worldlineReset();
    HeadlessMinecraft mc = new HeadlessMinecraft();
    mc.d = 854;
    mc.e = 480;
    mc.k = new gr(username, "offline");
    mc.z = new kv();
    mc.z.y = 1;
    mc.I = WireRandom.allocateWithoutConstructor(NoopStatWriter.class);
    mc.p = new NoopRenderEngine(mc.z);
    mc.q = WireRandom.allocateWithoutConstructor(NoopFontRenderer.class);
    mc.v = new uq(mc);
    mc.c = new ob(mc);
    mc.t = new px(mc);
    mc.g = WireRandom.allocateWithoutConstructor(NoopRenderGlobal.class);
    mc.j = new dn(null, mc.p);
    mc.s = new NoopLoadingScreen(mc);
    mc.C = WireRandom.allocateWithoutConstructor(NoopMouseHelper.class);
    mc.N = true;
    return mc;
  }

  static final class HeadlessMinecraft extends Minecraft {
    HeadlessMinecraft() {
      super(null, null, null, 854, 480, false);
    }

    @Override
    public void a(mh error) {
      throw new IllegalStateException("official client crashed", error.b);
    }
  }

  static final class NoopRenderEngine extends ji {
    NoopRenderEngine(kv settings) {
      super(null, settings);
    }

    @Override
    public int b(String name) {
      return 0;
    }

    @Override
    public int a(BufferedImage image) {
      return 0;
    }

    @Override
    public void a() {
    }
  }

  static final class NoopStatWriter extends xi {
    private NoopStatWriter() {
      super(null, (File) null);
    }

    @Override
    public void d() {
    }

    @Override
    public void c() {
    }

    @Override
    public void b() {
    }

    @Override
    public boolean a(ny achievement) {
      return true;
    }

    @Override
    public void a(vr stat, int amount) {
    }
  }

  static final class NoopLoadingScreen extends mk {
    NoopLoadingScreen(Minecraft mc) {
      super(mc);
    }

    @Override
    public void a(String text) {
    }

    @Override
    public void b(String text) {
    }

    @Override
    public void c(String text) {
    }

    @Override
    public void d(String text) {
    }

    @Override
    public void a(int progress) {
    }
  }

  static final class NoopFontRenderer extends sj {
    private NoopFontRenderer() {
      super(null, null, null);
    }

    @Override
    public int a(String text) {
      return text == null ? 0 : text.length() * 6;
    }
  }

  static final class NoopMouseHelper extends vy {
    private NoopMouseHelper() {
      super(null);
    }

    @Override
    public void a() {
    }

    @Override
    public void b() {
    }

    @Override
    public void c() {
    }
  }

  static final class NoopRenderGlobal extends n {
    private NoopRenderGlobal() {
      super(null, null);
    }

    @Override
    public void a(fd world) {
    }

    @Override
    public void d() {
    }

    @Override
    public void a(int x, int y, int z) {
    }

    @Override
    public void b(int x1, int y1, int z1, int x2, int y2, int z2) {
    }

    @Override
    public void e() {
    }

    @Override
    public void a(String name, double x, double y, double z, float vol, float pitch) {
    }

    @Override
    public void a(String name, double x, double y, double z, double mx, double my, double mz) {
    }

    @Override
    public void a(sn entity) {
    }

    @Override
    public void b(sn entity) {
    }

    @Override
    public void a(String name, int x, int y, int z) {
    }

    @Override
    public void a(int x, int y, int z, ow tile) {
    }

    @Override
    public void a(gs player, int type, int x, int y, int z, int data) {
    }
  }

  /**
   * Runs {@code hook} where PlayerControllerMP.updateController ({@code xk.c}) ends (its last call
   * is SoundManager.playRandomMusicIfReady, {@code yo.c}), the point where runTick then handles
   * screen, mouse and keyboard input; packets are processed later, in WorldClient.tick
   * ({@code mm.l}). The game's own SoundManager is copied field by field into the subclass, so no
   * game object is added.
   */
  static void hookUpdateController(HeadlessMinecraft mc, Runnable hook) throws Exception {
    InputPoint point = WireRandom.allocateWithoutConstructor(InputPoint.class);
    for (Class<?> type = yo.class; type != Object.class; type = type.getSuperclass()) {
      for (java.lang.reflect.Field field : type.getDeclaredFields()) {
        if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
          field.setAccessible(true);
          field.set(point, field.get(mc.B));
        }
      }
    }
    point.hook = hook;
    mc.B = point;
  }

  static final class InputPoint extends yo {
    private Runnable hook;

    @Override
    public void c() {
      super.c();
      hook.run();
    }
  }
}
