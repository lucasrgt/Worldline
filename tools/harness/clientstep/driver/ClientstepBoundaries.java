package net.minecraft.src;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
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

  /** Minecraft without the applet frame; a crash report becomes a failed run. */
  static final class Client extends net.minecraft.client.Minecraft {
    Client() {
      super(null, null, null, 320, 240, false);
    }

    @Override
    public void displayUnexpectedThrowable(UnexpectedThrowable error) {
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
    private boolean frames;

    private View(net.minecraft.client.Minecraft mc, RenderEngine engine) {
      super(mc, engine);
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
  }

  /** Loading screens draw only. */
  static final class Loading extends LoadingScreenRenderer {
    Loading(net.minecraft.client.Minecraft mc) {
      super(mc);
    }

    @Override
    public void printText(String text) {
    }

    @Override
    public void func_594_b(String text) {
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

  /**
   * SoundManager that records the name of every sound the client asks to play and never opens an
   * audio device. Vanilla never loads the sound system here either (loadSoundSettings is not
   * called), so its play methods would return before touching any state.
   */
  static final class Sound extends SoundManager {
    final Map<String, Integer> events = new LinkedHashMap<>();

    @Override
    public void loadSoundSettings(GameSettings settings) {
    }

    @Override
    public void onSoundOptionsChanged() {
    }

    @Override
    public void closeMinecraft() {
    }

    @Override
    public void playRandomMusicIfReady() {
    }

    @Override
    public void func_338_a(EntityLiving listener, float partial) {
    }

    @Override
    public void playStreaming(String name, float x, float y, float z, float volume, float pitch) {
      if (name != null)
        count("stream:" + name);
    }

    @Override
    public void playSound(String name, float x, float y, float z, float volume, float pitch) {
      count(name);
    }

    @Override
    public void playSoundFX(String name, float volume, float pitch) {
      count("fx:" + name);
    }

    private void count(String name) {
      events.merge(name, 1, Integer::sum);
    }
  }

  /** StatFileWriter with vanilla in-memory counters and achievements but no files or syncher. */
  static final class Stats extends StatFileWriter {
    private Stats() {
      super(null, (File) null);
    }

    static Stats create() {
      Stats stats = ClientstepReflect.allocate(Stats.class);
      ClientstepReflect.set(stats, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:field_25101_b",
          new HashMap<Object, Object>());
      ClientstepReflect.set(stats, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:field_25102_a",
          new HashMap<Object, Object>());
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

  /** Records world-level particle requests and aux events (names and counts only). */
  static final class Recorder implements IWorldAccess {
    final Map<String, Integer> particles = new LinkedHashMap<>();
    final Map<String, Integer> aux = new LinkedHashMap<>();

    public void markBlockAndNeighborsNeedsUpdate(int x, int y, int z) {
    }

    public void markBlockRangeNeedsUpdate(int x0, int y0, int z0, int x1, int y1, int z1) {
    }

    public void playSound(String name, double x, double y, double z, float volume, float pitch) {
    }

    public void spawnParticle(String name, double x, double y, double z, double dx, double dy, double dz) {
      particles.merge(name, 1, Integer::sum);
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

  /**
   * Save handler for {@code world flat}: the vanilla on-disk SaveHandler, except that a surface
   * chunk missing from disk is built as a flat, already-populated chunk (bedrock 0, stone 1-59,
   * dirt 60-62, grass 63, sand at column 0,0 so the vanilla spawn search ends at once). Other
   * dimensions are generated normally.
   */
  static final class FlatSave implements ISaveHandler {
    private final ISaveHandler save;

    FlatSave(ISaveHandler save) {
      this.save = save;
    }

    public WorldInfo loadWorldInfo() {
      return save.loadWorldInfo();
    }

    public void func_22150_b() {
      save.func_22150_b();
    }

    public IChunkLoader getChunkLoader(WorldProvider provider) {
      IChunkLoader loader = save.getChunkLoader(provider);
      return provider.worldType == 0 ? new FlatLoader(loader) : loader;
    }

    @SuppressWarnings("rawtypes")
    public void saveWorldInfoAndPlayer(WorldInfo info, List players) {
      save.saveWorldInfoAndPlayer(info, players);
    }

    public void saveWorldInfo(WorldInfo info) {
      save.saveWorldInfo(info);
    }

    public File func_28113_a(String name) {
      return save.func_28113_a(name);
    }
  }

  static final class FlatLoader implements IChunkLoader {
    private final IChunkLoader loader;

    FlatLoader(IChunkLoader loader) {
      this.loader = loader;
    }

    public Chunk loadChunk(World world, int cx, int cz) throws IOException {
      Chunk chunk = loader.loadChunk(world, cx, cz);
      if (chunk != null)
        return chunk;
      byte[] blocks = new byte[32768];
      for (int x = 0; x < 16; x++)
        for (int z = 0; z < 16; z++)
          for (int y = 0; y <= 63; y++) {
            int id = y == 0 ? Block.bedrock.blockID : y < 60 ? Block.stone.blockID
                : y < 63 ? Block.dirt.blockID : cx == 0 && cz == 0 && x == 0 && z == 0
                ? Block.sand.blockID : Block.grass.blockID;
            blocks[x << 11 | z << 7 | y] = (byte) id;
          }
      chunk = new Chunk(world, blocks, cx, cz);
      chunk.isTerrainPopulated = true;
      chunk.func_1024_c();
      return chunk;
    }

    public void saveChunk(World world, Chunk chunk) throws IOException {
      loader.saveChunk(world, chunk);
    }

    public void saveExtraChunkData(World world, Chunk chunk) throws IOException {
      loader.saveExtraChunkData(world, chunk);
    }

    public void func_814_a() {
      loader.func_814_a();
    }

    public void saveExtraData() {
      loader.saveExtraData();
    }
  }
}
