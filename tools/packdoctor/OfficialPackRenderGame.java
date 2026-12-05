import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;

/** Official Beta 1.7.3 RenderGame wrapper that initializes ModLoader and pack mods in headless EGL. */
final class OfficialPackRenderGame implements RenderGame {
  private final OfficialRenderGame delegate = new OfficialRenderGame();

  @Override
  public Map<String, String> randomRoles() { return delegate.randomRoles(); }

  @Override
  public Object client() { return delegate.client(); }

  @Override
  public int entityId(Object entity) { return delegate.entityId(entity); }

  @Override
  public int blockId(Object block) { return delegate.blockId(block); }

  @Override
  public void boot(Path runDir, RenderScene scene) throws Exception {
    delegate.boot(runDir, scene);
    initModLoader(delegate.mc);
  }

  private static void initModLoader(Minecraft mc) throws Exception {
    ClassLoader cl = mc.getClass().getClassLoader();
    try {
      Class<?> ml = Class.forName("ModLoader", true, cl);
      try {
        ml.getMethod("OnTick", Minecraft.class).invoke(null, mc);
      } catch (InvocationTargetException err) {
        Throwable cause = err.getCause();
        if (cause instanceof Exception) throw (Exception) cause;
        if (cause instanceof Error) throw (Error) cause;
        throw new IllegalStateException(cause);
      }
      try {
        Class<?> mp = Class.forName("ModLoaderMp", true, cl);
        mp.getMethod("Init").invoke(null);
      } catch (ClassNotFoundException ignored) {
        // Plain ModLoader without ModLoaderMP.
      } catch (InvocationTargetException err) {
        Throwable cause = err.getCause();
        if (cause instanceof Exception) throw (Exception) cause;
        if (cause instanceof Error) throw (Error) cause;
        throw new IllegalStateException(cause);
      }
      @SuppressWarnings("unchecked")
      List<?> loaded = (List<?>) ml.getMethod("getLoadedMods").invoke(null);
      System.out.println("PACKDOCTOR_CLIENT_MODS " + loaded.size());
    } catch (ClassNotFoundException absent) {
      System.out.println("PACKDOCTOR_CLIENT_MODS 0");
    }
  }

  @Override
  public void loadWorld(Path runDir, RenderScene scene) { delegate.loadWorld(runDir, scene); }

  @Override
  public void applyWorldEdits(RenderScene scene) { delegate.applyWorldEdits(scene); }

  @Override
  public void applyTimeAndWeather(RenderScene scene) { delegate.applyTimeAndWeather(scene); }

  @Override
  public void setupPlayer(RenderScene scene) { delegate.setupPlayer(scene); }

  @Override
  public void spawnEntities(RenderScene scene) { delegate.spawnEntities(scene); }

  @Override
  public void openScreen(RenderScene scene) { delegate.openScreen(scene); }

  @Override
  public void renderFrame(RenderScene scene) { delegate.renderFrame(scene); }

  @Override
  public void settle(RenderScene scene) { delegate.settle(scene); }

  @Override
  public void prepareRender(RenderScene scene) { delegate.prepareRender(scene); }

  @Override
  public void applyEvent(RenderScene scene, RenderScene.EventOp event) throws Exception {
    delegate.applyEvent(scene, event);
  }

  @Override
  public void advanceTick(RenderScene scene) { delegate.advanceTick(scene); }

  @Override
  public void renderPartial(float partialTicks) { delegate.renderPartial(partialTicks); }

  @Override
  public void shutdown() { delegate.shutdown(); }
}
