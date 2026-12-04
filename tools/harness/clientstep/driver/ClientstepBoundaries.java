package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The only substitutions the client lockstep makes for vanilla client objects. Each one stands at
 * a render, audio, file-statistics or crash-report boundary; everything a tick computes from
 * world state (RenderGlobal's sound, particle and aux-event logic, texture animation onTick,
 * achievements, chat) still runs the vanilla code.
 */
final class ClientstepBoundaries {
  private ClientstepBoundaries() {
  }

  /**
   * Minecraft without the applet frame; a crash report becomes a failed run. The window is the
   * vanilla default, 854 x 480 (Minecraft.startMainThread and the launcher frame), so the
   * projection aspect, the frustum and the automatic GUI scale (2) are those of a default client.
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
      throw new IllegalStateException("client crashed: " + error.description, error.exception);
    }
  }

  /** RenderEngine whose texture uploads are no-ops; animation onTick and their RNG draws run. */
  static final class Textures extends RenderEngine {
    Textures(TexturePackList packs, GameSettings settings) {
      super(packs, settings);
    }

    @Override
    public int getTexture(String name) {
      return 0;
    }

    @Override
    public int allocateAndSetupTexture(BufferedImage image) {
      return 0;
    }

    /** Skin and cloak downloads (ThreadDownloadImage, a network thread) never start. */
    @Override
    public ThreadDownloadImageData obtainImageData(String url, ImageBuffer buffer) {
      return null;
    }

    @Override
    public void releaseImageData(String url) {
    }
  }

  /**
   * RenderGlobal in one of two modes. With {@code render frames} it is the vanilla object, built by
   * its own constructor (display lists and occlusion queries go to the GL stand-in), so block
   * changes mark WorldRenderers dirty and the frame path rebuilds them through ChunkCache exactly
   * as a rendering client does. With {@code render none} it is allocated without its constructor
   * and the re-render marks are no-ops. In both modes the IWorldAccess methods that decide sounds,
   * particles and aux events are vanilla, and the observation recorder follows it from world to
   * world.
   */
  static final class View extends RenderGlobal {
    private Recorder recorder;
    private ClientstepFeel.Effects effects;
    private boolean frames;

    private View(net.minecraft.client.Minecraft mc, RenderEngine engine) {
      super(mc, engine);
    }

    void bind(ClientstepFeel.Effects value) {
      effects = value;
    }

    static View create(net.minecraft.client.Minecraft mc, RenderEngine engine, Recorder recorder, boolean frames) {
      View view;
      if (frames) {
        view = new View(mc, engine);
      } else {
        view = ClientstepReflect.allocate(View.class);
        ClientstepReflect.set(view, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:mc", mc);
        ClientstepReflect.set(view, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:renderEngine", engine);
      }
      view.recorder = recorder;
      view.frames = frames;
      return view;
    }

    @Override
    public void changeWorld(World world) {
      World previous = (World) ClientstepReflect.get(this, RenderGlobal.class,
          "@f:net/minecraft/src/RenderGlobal:worldObj");
      if (previous != null)
        previous.removeWorldAccess(recorder);
      if (frames) {
        super.changeWorld(world);
      } else { // RenderGlobal.changeWorld without RenderManager, RenderBlocks and loadRenderers
        if (previous != null)
          previous.removeWorldAccess(this);
        ClientstepReflect.set(this, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:worldObj", world);
        if (world != null) {
          world.addWorldAccess(this);
          net.minecraft.client.Minecraft mc = (net.minecraft.client.Minecraft) ClientstepReflect.get(
              this, RenderGlobal.class, "@f:net/minecraft/src/RenderGlobal:mc");
          Block.leaves.setGraphicsLevel(mc.gameSettings.fancyGraphics); // loadRenderers' first line
        }
      }
      if (world != null)
        world.addWorldAccess(recorder); // observation only; it changes no state
    }

    @Override
    public void markBlockAndNeighborsNeedsUpdate(int x, int y, int z) {
      if (frames)
        super.markBlockAndNeighborsNeedsUpdate(x, y, z);
    }

    @Override
    public void markBlockRangeNeedsUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {
      if (frames)
        super.markBlockRangeNeedsUpdate(x0, y0, z0, x1, y1, z1);
    }

    @Override
    public void updateAllRenderers() {
      if (frames)
        super.updateAllRenderers();
    }

    @Override
    public void func_28137_f() {
      if (frames)
        super.func_28137_f();
    }

    @Override
    public void spawnParticle(String name, double x, double y, double z, double dx, double dy, double dz) {
      if (effects == null || !effects.feel) {
        super.spawnParticle(name, x, y, z, dx, dy, dz);
        return;
      }
      if (effects.perception != null)
        effects.perception.request(name, x, y, z, dx, dy, dz);
      effects.spawnTag = name;
      try {
        super.spawnParticle(name, x, y, z, dx, dy, dz);
      } finally {
        effects.spawnTag = null;
        if (effects.perception != null)
          effects.perception.requestDone();
      }
    }
  }

  /** Loading screens draw only. */
  static final class Loading extends LoadingScreenRenderer {
    Loading(net.minecraft.client.Minecraft mc) {
      super(mc);
    }

    @Override public void printText(String text) {}
    @Override public void func_594_b(String text) {}
    @Override public void func_597_c(String text) {}
    @Override public void displayLoadingString(String text) {}
    @Override public void setLoadingProgress(int progress) {}
  }

  /**
   * SoundManager that records the name of every sound the client asks to play and never opens an
   * audio device. Vanilla never loads the sound system here either (loadSoundSettings is not
   * called), so its play methods would return before touching any state. In the real-window driver
   * ({@code window} set) every method runs the vanilla body after the same recording, and the
   * music countdown is the vanilla one.
   */
  static final class Sound extends SoundManager {
    final Map<String, Integer> events = new LinkedHashMap<>();
    final List<String> detailed = new ArrayList<>();
    final List<String> above = new ArrayList<>();
    private boolean feel;
    boolean seamAbove;
    boolean seamBelow;
    private GameSettings settings;
    ClientstepPerception perception;
    ClientstepWindowAudio window;

    void enableFeel(GameSettings options) {
      feel = true;
      settings = options;
    }

    void enableSeams(boolean aboveEvents, boolean belowEvents, GameSettings options) {
      seamAbove = aboveEvents;
      seamBelow = belowEvents;
      settings = options;
    }

    @Override public void loadSoundSettings(GameSettings settings) {
      if (window != null || seamBelow) super.loadSoundSettings(settings);
    }

    @Override public void onSoundOptionsChanged() {
      if (window != null || seamBelow) super.onSoundOptionsChanged();
    }

    @Override public void closeMinecraft() {
      if (window != null || seamBelow) super.closeMinecraft();
    }

    @Override public void playRandomMusicIfReady() {
      boolean chosen = window != null ? window.music(() -> super.playRandomMusicIfReady())
          : seamBelow ? ClientstepSeamOps.playMusic(this, () -> super.playRandomMusicIfReady())
          : feel && ClientstepFeel.tickMusic(this, settings);
      if (!chosen) return;
      if (seamAbove) ClientstepSeamOps.recordAboveRel(above, "music", "music:random", settings.musicVolume, 1.0F);
      if (!feel) return;
      if (perception != null) perception.relative("music", "music:random", settings.musicVolume, 1.0F);
      else detailed.add(ClientstepFeel.soundEvent("music:random", 0F, 0F, 0F, settings.musicVolume, 1.0F));
    }

    @Override public void func_338_a(EntityLiving listener, float partial) {
      if (window != null || seamBelow) super.func_338_a(listener, partial);
    }

    @Override
    public void playStreaming(String name, float x, float y, float z, float volume, float pitch) {
      if (seamAbove) ClientstepSeamOps.recordAbovePos(above, "stream", name, x, y, z, volume, pitch);
      if (perception != null)
        perception.positional("stream:" + (name == null ? "-" : name), x, y, z, volume, pitch);
      if (name != null) {
        count("stream:" + name);
        if (feel && perception == null)
          detailed.add(ClientstepFeel.soundEvent("stream:" + name, x, y, z, volume, pitch));
      }
      if ((window != null && window.sound("stream", name, volume > 0.0F)) || seamBelow)
        super.playStreaming(name, x, y, z, volume, pitch);
    }

    @Override
    public void playSound(String name, float x, float y, float z, float volume, float pitch) {
      if (seamAbove) ClientstepSeamOps.recordAbovePos(above, "sound", name, x, y, z, volume, pitch);
      count(name);
      if (perception != null)
        perception.positional(name, x, y, z, volume, pitch);
      else if (feel)
        detailed.add(ClientstepFeel.soundEvent(name, x, y, z, volume, pitch));
      if ((window != null && window.sound("sound", name, volume > 0.0F)) || seamBelow)
        super.playSound(name, x, y, z, volume, pitch);
    }

    @Override
    public void playSoundFX(String name, float volume, float pitch) {
      if (seamAbove) ClientstepSeamOps.recordAboveRel(above, "fx", name, volume, pitch);
      count("fx:" + name);
      if (perception != null)
        perception.relative("ui", name, volume, pitch);
      else if (feel)
        detailed.add(ClientstepFeel.soundEvent("fx:" + name, 0F, 0F, 0F, volume, pitch));
      if ((window != null && window.sound("fx", name, true)) || seamBelow)
        super.playSoundFX(name, volume, pitch);
    }

    private void count(String name) {
      events.merge(name, 1, Integer::sum);
    }
  }

  /**
   * StatFileWriter with vanilla in-memory counters and achievements. Below {@code trace 5} it has no
   * files and no syncher; with {@code trace 5} ClientstepStatsFile gives it the vanilla StatsSyncher
   * and every counter change and locked achievement answer is reported to ClientstepStats.
   */
  static final class Stats extends StatFileWriter {
    private ClientstepStats observer;

    private Stats() {
      super(null, (File) null);
    }

    static Stats create(ClientstepStats observer, Session session) {
      Stats stats = ClientstepReflect.allocate(Stats.class);
      ClientstepReflect.set(stats, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:field_25101_b",
          new HashMap<Object, Object>());
      ClientstepReflect.set(stats, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:field_25102_a",
          new HashMap<Object, Object>());
      if (observer != null)
        observer.file.attach(stats, session);
      stats.observer = observer;
      return stats;
    }

    @Override
    public void readStat(StatBase stat, int amount) {
      if (observer == null) {
        super.readStat(stat, amount);
        return;
      }
      int old = writeStat(stat);
      super.readStat(stat, amount);
      observer.changed(stat, old, writeStat(stat));
    }

    @Override
    public boolean hasAchievementUnlocked(Achievement achievement) {
      boolean unlocked = super.hasAchievementUnlocked(achievement);
      if (observer != null)
        observer.queried(achievement, unlocked);
      return unlocked;
    }

    @Override
    public void func_27175_b() {
    }

    @Override
    public void syncStats() {
      if (observer != null)
        super.syncStats();
    }

    @Override
    public void func_27178_d() {
      if (observer != null)
        observer.file.periodic(this);
    }
  }

  /** Records world-level particle requests and aux events (names and counts only). */
  static final class Recorder implements IWorldAccess {
    final Map<String, Integer> particles = new LinkedHashMap<>();
    final Map<String, Integer> aux = new LinkedHashMap<>();
    ClientstepPerception perception;

    public void markBlockAndNeighborsNeedsUpdate(int x, int y, int z) {}
    public void markBlockRangeNeedsUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {}

    public void playSound(String name, double x, double y, double z, float volume, float pitch) {
      if (perception != null)
        perception.worldSound(name);
    }

    public void spawnParticle(String name, double x, double y, double z, double dx, double dy, double dz) {
      particles.merge(name, 1, Integer::sum);
      if (perception != null)
        perception.worldParticle(name, x, y, z, dx);
    }

    public void obtainEntitySkin(Entity entity) {
    }

    public void releaseEntitySkin(Entity entity) {
    }

    public void updateAllRenderers() {
    }

    public void playRecord(String name, int x, int y, int z) {
    }

    public void doNothingWithTileEntity(int x, int y, int z, TileEntity tile) {
    }

    public void func_28136_a(EntityPlayer player, int id, int x, int y, int z, int data) {
      aux.merge(Integer.toString(id), 1, Integer::sum);
    }
  }
}
