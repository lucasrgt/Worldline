package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal headless boundary substitutions for Minecraft 1.2.5 client lockstep: crash reporting,
 * GL texture upload/skin downloads, RenderGlobal mode switching, loading screen, sound counting
 * (no OpenAL, no vanilla-only music countdown), in-memory stats (no sync threads), and world
 * observation hooks.
 */
final class ClientstepBoundaries {
  private ClientstepBoundaries() {
  }

  /**
   * Minecraft 1.2.5 without the applet frame; any crash report fails the run. The window is the
   * vanilla default, 854 x 480 (Minecraft.startMainThread sets the canvas preferred size and passes
   * the same size to the constructor), so the projection aspect, the frustum and the automatic GUI
   * scale (2, a 427 x 240 GUI) are those of a default client.
   */
  static final class Client extends net.minecraft.client.Minecraft {
    static final int WIDTH = 854, HEIGHT = 480;

    Client() {
      super(null, null, null, WIDTH, HEIGHT, false);
    }

    @Override
    public void displayUnexpectedThrowable(UnexpectedThrowable error) {
      if (ClientstepAwt.inCrashProbe()) {
        ClientstepAwt.recordCrashPanel(new PanelCrashReport(error));
        return;
      }
      throw new IllegalStateException(
          "1.2.5 client crashed: " + error.description, error.exception);
    }
  }

  /** RenderEngine keeping getTexture, getTextureContents, and TextureFX vanilla; no GL uploads. */
  static final class Textures extends RenderEngine {
    Textures(TexturePackList packs, GameSettings settings) {
      super(packs, settings);
    }

    @Override
    public int allocateAndSetupTexture(BufferedImage image) {
      return ClientstepLoaderHooks.isForge125() ? super.allocateAndSetupTexture(image) : 0;
    }

    @Override
    public void setupTexture(BufferedImage image, int id) {
      if (!ClientstepLoaderHooks.isForge125()) {
        return;
      }
      org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, id);
      ClientstepLoaderHooks.onSetupTexture(id, image, this);
    }

    @Override
    public void createTextureFromBytes(int[] data, int width, int height, int id) {
    }

    @Override
    public ThreadDownloadImageData obtainImageData(String url, ImageBuffer buffer) {
      return null;
    }

    @Override
    public void releaseImageData(String url) {
    }
  }

  /** RenderGlobal in either real frame-update mode or constructor-free logic-only mode. */
  static final class View extends RenderGlobal {
    private Recorder recorder;
    private boolean frames;

    private View(net.minecraft.client.Minecraft mc, RenderEngine engine) {
      super(mc, engine);
    }

    static View create(net.minecraft.client.Minecraft mc, RenderEngine engine,
        Recorder recorder, boolean frames) {
      View view = frames ? new View(mc, engine) : allocateLogic(mc, engine);
      view.recorder = recorder;
      view.frames = frames;
      return view;
    }

    private static View allocateLogic(net.minecraft.client.Minecraft mc, RenderEngine engine) {
      View view = ClientstepReflect.allocate(View.class);
      ClientstepReflect.set(view, RenderGlobal.class,
          "@f:net/minecraft/src/RenderGlobal:mc", mc);
      ClientstepReflect.set(view, RenderGlobal.class,
          "@f:net/minecraft/src/RenderGlobal:renderEngine", engine);
      view.tileEntities = new java.util.ArrayList<Object>();
      return view;
    }

    @Override
    public void changeWorld(World world) {
      World previous = (World) ClientstepReflect.get(
          this, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:worldObj");
      if (previous != null) {
        previous.removeWorldAccess(recorder);
      }
      if (frames) {
        super.changeWorld(world);
      } else {
        if (previous != null) {
          previous.removeWorldAccess(this);
        }
        ClientstepReflect.set(this, RenderGlobal.class,
            "@f:net/minecraft/src/RenderGlobal:worldObj", world);
        if (world != null) {
          world.addWorldAccess(this);
          net.minecraft.client.Minecraft mc = (net.minecraft.client.Minecraft) ClientstepReflect
              .get(this, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:mc");
          Block.leaves.setGraphicsLevel(mc.gameSettings.fancyGraphics);
        }
      }
      if (world != null) {
        world.addWorldAccess(recorder);
      }
    }

    @Override
    public void markBlockNeedsUpdate(int x, int y, int z) {
      if (frames) {
        super.markBlockNeedsUpdate(x, y, z);
      }
    }

    @Override
    public void markBlockNeedsUpdate2(int x, int y, int z) {
      if (frames) {
        super.markBlockNeedsUpdate2(x, y, z);
      }
    }

    @Override
    public void markBlockRangeNeedsUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {
      if (frames) {
        super.markBlockRangeNeedsUpdate(x0, y0, z0, x1, y1, z1);
      }
    }
  }

  /** No-op loading screen renderer. */
  static final class Loading extends LoadingScreenRenderer {
    Loading(net.minecraft.client.Minecraft mc) {
      super(mc);
    }

    @Override
    public void printText(String text) {
    }

    @Override
    public void displaySavingString(String text) {
    }

    @Override
    public void func_597_c(String text) {
    }

    @Override
    public void displayLoadingString(String text) {
    }

    @Override
    public void setLoadingProgress(int progress) {
    }
  }

  /** Headless sound boundary: counts sound names only unless params or seams opt in. */
  static final class Sound extends SoundManager {
    final Map<String, Integer> events = new LinkedHashMap<String, Integer>();
    final List<String> detailed = new ArrayList<String>();
    final List<String> above = new ArrayList<String>();
    boolean observeParams;
    boolean seamAbove;
    boolean seamBelow;
    private GameSettings settings;

    void enableSeams(boolean aboveEvents, boolean belowEvents, GameSettings options) {
      seamAbove = aboveEvents;
      seamBelow = belowEvents;
      settings = options;
    }

    @Override
    public void loadSoundSettings(GameSettings settings) {
      if (seamBelow) {
        super.loadSoundSettings(settings);
      }
    }

    @Override
    public void onSoundOptionsChanged() {
      if (seamBelow) {
        super.onSoundOptionsChanged();
      }
    }

    @Override
    public void closeMinecraft() {
      if (seamBelow) {
        super.closeMinecraft();
      }
    }

    @Override
    public void playRandomMusicIfReady() {
      if (!seamBelow) {
        return;
      }
      int before = ClientstepSeamOps.ticksBeforeMusic(this);
      super.playRandomMusicIfReady();
      if (seamAbove && before == 0 && ClientstepSeamOps.ticksBeforeMusic(this) >= 12000) {
        ClientstepSeamOps.recordAboveRel(above, "music", "music:random", settings.musicVolume, 1.0F);
      }
    }

    @Override
    public void setListener(EntityLiving listener, float partial) {
      if (seamBelow) {
        super.setListener(listener, partial);
      }
    }

    @Override
    public void playStreaming(String name, float x, float y, float z, float volume, float pitch) {
      if (seamAbove) {
        ClientstepSeamOps.recordAbovePos(above, "stream", name, x, y, z, volume, pitch);
      }
      if (name != null) {
        count("stream:" + name);
        record("stream:" + name, x, y, z, volume, pitch);
      }
      if (seamBelow) {
        super.playStreaming(name, x, y, z, volume, pitch);
      }
    }

    @Override
    public void playSound(String name, float x, float y, float z, float volume, float pitch) {
      if (seamAbove) {
        ClientstepSeamOps.recordAbovePos(above, "sound", name, x, y, z, volume, pitch);
      }
      count(name);
      record(name, x, y, z, volume, pitch);
      if (seamBelow) {
        super.playSound(name, x, y, z, volume, pitch);
      }
    }

    @Override
    public void playSoundFX(String name, float volume, float pitch) {
      if (seamAbove) {
        ClientstepSeamOps.recordAboveRel(above, "fx", name, volume, pitch);
      }
      count("fx:" + name);
      record("fx:" + name, 0.0F, 0.0F, 0.0F, volume, pitch);
      if (seamBelow) {
        super.playSoundFX(name, volume, pitch);
      }
    }

    private void record(String name, float x, float y, float z, float volume, float pitch) {
      if (observeParams && name != null) {
        detailed.add(name + " " + ClientstepObserver.bits(x) + " " + ClientstepObserver.bits(y)
            + " " + ClientstepObserver.bits(z) + " " + ClientstepObserver.bits(volume) + " "
            + ClientstepObserver.bits(pitch));
      }
    }

    private void count(String name) {
      Integer prev = events.get(name);
      events.put(name, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
    }
  }

  /** In-memory StatFileWriter without StatsSyncher threads or disk I/O (unused by 1.2.5 mods). */
  static final class Stats extends StatFileWriter {
    private Stats() {
      super(null, (File) null);
    }

    static Stats create() {
      Stats stats = ClientstepReflect.allocate(Stats.class);
      ClientstepReflect.set(stats, StatFileWriter.class,
          "@f:net/minecraft/src/StatFileWriter:field_25101_b", new HashMap<Object, Object>());
      ClientstepReflect.set(stats, StatFileWriter.class,
          "@f:net/minecraft/src/StatFileWriter:field_25102_a", new HashMap<Object, Object>());
      return stats;
    }

    @Override
    public void func_27175_b() {
    }

    @Override
    public void syncStats() {
    }

    @Override
    public void func_27178_d() {
    }
  }

  /** Records world particle and aux SFX event counts per tick without mutating state. */
  static final class Recorder implements IWorldAccess {
    final Map<String, Integer> particles = new LinkedHashMap<String, Integer>();
    final Map<String, Integer> aux = new LinkedHashMap<String, Integer>();

    public void markBlockNeedsUpdate(int x, int y, int z) {
    }

    public void markBlockNeedsUpdate2(int x, int y, int z) {
    }

    public void markBlockRangeNeedsUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {
    }

    public void playSound(String name, double x, double y, double z, float volume, float pitch) {
    }

    public void spawnParticle(String name, double x, double y, double z,
        double dx, double dy, double dz) {
      increment(particles, name);
    }

    public void obtainEntitySkin(Entity entity) {
    }

    public void releaseEntitySkin(Entity entity) {
    }

    public void playRecord(String name, int x, int y, int z) {
    }

    public void doNothingWithTileEntity(int x, int y, int z, TileEntity tile) {
    }

    public void playAuxSFX(EntityPlayer player, int id, int x, int y, int z, int data) {
      increment(aux, Integer.toString(id));
    }

    private static void increment(Map<String, Integer> map, String key) {
      Integer prev = map.get(key);
      map.put(key, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
    }
  }
}
