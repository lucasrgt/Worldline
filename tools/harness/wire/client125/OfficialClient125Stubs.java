import java.awt.image.BufferedImage;
import java.io.File;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Pure-Java headless boundary subclasses for the untouched official Minecraft 1.2.5 client JAR.
 * Prevents any OS window, display, OpenGL context, or disk-stats initialization while keeping
 * gameplay, physics, inventory, enchanting, potions, hunger, XP, and Protocol 29 vanilla.
 */
final class OfficialClient125Stubs {
  private OfficialClient125Stubs() {
  }

  static HeadlessMinecraft createClient(String username) {
    System.setProperty("java.awt.headless", "true");
    if (Display.isCreated()) {
      throw new IllegalStateException("LWJGL display must never be created in headless mode");
    }
    Keyboard.worldlineReset();
    Mouse.worldlineReset();
    es.a();
    HeadlessMinecraft mc = new HeadlessMinecraft();
    mc.d = 854;
    mc.e = 480;
    mc.k = new fc(username, "offline");
    mc.A = new hu();
    mc.A.C = 1;
    mc.K = WireRandom.allocateWithoutConstructor(NoopStatWriter.class);
    try {
      java.lang.reflect.Field saveField = Minecraft.class.getDeclaredField("ad");
      saveField.setAccessible(true);
      saveField.set(mc, new NoopSaveFormat());
    } catch (ReflectiveOperationException e) {
      throw new IllegalStateException(e);
    }
    mc.p = new NoopRenderEngine(mc.A);
    mc.q = WireRandom.allocateWithoutConstructor(NoopFontRenderer.class);
    mc.r = mc.q;
    mc.v = new qd(mc);
    mc.w = new aiy(mc);
    mc.c = new aes(mc);
    mc.u = new lr(mc);
    mc.g = WireRandom.allocateWithoutConstructor(NoopRenderGlobal.class);
    mc.j = new cw(null, mc.p);
    mc.t = new NoopLoadingScreen(mc);
    mc.D = WireRandom.allocateWithoutConstructor(NoopMouseHelper.class);
    mc.R = true;
    return mc;
  }

  static final class HeadlessMinecraft extends Minecraft {
    HeadlessMinecraft() {
      super(null, null, null, 854, 480, false);
    }

    @Override
    public void a(ja error) {
      throw new IllegalStateException("official 1.2.5 client crashed: " + error.a, error.b);
    }
  }

  static final class NoopRenderEngine extends aaw {
    NoopRenderEngine(hu settings) {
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

  static final class NoopStatWriter extends alf {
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
    public boolean a(aeb achievement) {
      return true;
    }

    @Override
    public void a(ajw stat, int amount) {
    }
  }

  private static final class NoopSaveFormat implements kb {
    @Override public String a() { return "Anvil"; }
    @Override public akp a(String name, boolean create) { return null; }
    @Override @SuppressWarnings("rawtypes")
    public java.util.List b() { return java.util.Collections.emptyList(); }
    @Override public void d() {}
    @Override public wq b(String name) { return null; }
    @Override public void c(String name) {}
    @Override public void a(String name, String displayName) {}
    @Override public boolean a(String name) { return false; }
    @Override public boolean a(String name, rw progress) { return false; }
  }

  static final class NoopLoadingScreen extends jc {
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

  static final class NoopFontRenderer extends nl {
    private NoopFontRenderer() {
      super(null, null, null, false);
    }

    @Override
    public int a(String text) {
      return text == null ? 0 : text.length() * 6;
    }

    @Override
    public int a(char ch) {
      return 6;
    }

    @Override
    public java.util.List<String> c(String text, int width) {
      return java.util.Collections.singletonList(text == null ? "" : text);
    }
  }

  static final class NoopMouseHelper extends aka {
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

  static final class NoopRenderGlobal extends l {
    private NoopRenderGlobal() {
      super(null, null);
    }

    @Override
    public void a(xd world) {
    }

    @Override
    public void d() {
    }

    @Override
    public void a(int x, int y, int z) {
    }

    @Override
    public void b(int x, int y, int z) {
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
    public void a(nn entity) {
    }

    @Override
    public void b(nn entity) {
    }

    @Override
    public void a(String name, int x, int y, int z) {
    }

    @Override
    public void a(int x, int y, int z, kw tile) {
    }

    @Override
    public void a(yw player, int type, int x, int y, int z, int data) {
    }
  }

  /**
   * Runs {@code hook} where PlayerControllerMP.updateController ends (its last call is
   * SoundManager.playRandomMusicIfReady), the point where runTick then handles input; packets are
   * processed later, in WorldClient.tick. The game's own SoundManager is copied field by field into
   * the subclass, so no game object is added.
   */
  static void hookUpdateController(HeadlessMinecraft mc, Runnable hook) throws Exception {
    InputPoint point = WireRandom.allocateWithoutConstructor(InputPoint.class);
    for (Class<?> type = sd.class; type != Object.class; type = type.getSuperclass()) {
      for (java.lang.reflect.Field field : type.getDeclaredFields()) {
        if (!java.lang.reflect.Modifier.isStatic(field.getModifiers())) {
          field.setAccessible(true);
          field.set(point, field.get(mc.C));
        }
      }
    }
    point.hook = hook;
    mc.C = point;
  }

  static final class InputPoint extends sd {
    private Runnable hook;

    @Override
    public void c() {
      super.c();
      hook.run();
    }
  }
}
