package net.minecraft.src;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import paulscode.sound.SoundSystem;

/**
 * {@code @ TICK fault part NAME} for the game's sound code without a sound card. {@code sound-engine}: every
 * way through the vanilla SoundManager, with the engine off and on and each volume off and on, over an engine that
 * writes down its calls. {@code sound-files}: the pools and the decoder of the encoded music files.
 */
final class ClientstepPartSound {
  private ClientstepPartSound() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String name) throws IOException {
    switch (name) {
      case "sound-engine":
        return engine(mc, runDir);
      case "sound-files":
        return files(runDir);
      default:
        return null;
    }
  }

  private static Object get(String field) {
    return ClientstepReflect.get(null, SoundManager.class, field);
  }

  private static void set(SoundManager manager, String field, Object value) {
    ClientstepReflect.set(manager, SoundManager.class, field, value);
  }

  /** The engine's calls as a hash and a count; {@code on} holds the sources that play. */
  private static final class Engine extends SoundSystem {
    private final Set<String> on = new HashSet<>();
    private int hash = 1, calls;

    private void log(Object... values) {
      calls++;
      for (Object value : values)
        hash = 31 * hash + value.hashCode();
    }

    @Override public boolean playing(String source) { return on.contains(source); }
    @Override public void play(String source) { log("play", source); }
    @Override public void stop(String source) { log("stop", source); on.remove(source); }
    @Override public void setVolume(String source, float value) { log("volume", source, value); }
    @Override public void setPitch(String source, float value) { log("pitch", source, value); }
    @Override public void cleanup() { log("cleanup"); }
    @Override public void setListenerPosition(float x, float y, float z) { log("at", x, y, z); }

    @Override
    public void setListenerOrientation(float lx, float ly, float lz, float ux, float uy, float uz) {
      log("facing", lx, ly, lz, ux, uy, uz);
    }

    @Override
    public void backgroundMusic(String source, URL url, String file, boolean loop) {
      log("music", source, file, loop);
    }

    @Override
    public void newSource(boolean priority, String source, URL url, String file, boolean loop, float x, float y,
        float z, int model, float roll) {
      log("source", priority, source, file, loop, x, y, z, model, roll);
    }

    @Override
    public void newStreamingSource(boolean priority, String source, URL url, String file, boolean loop, float x,
        float y, float z, int model, float roll) {
      log("stream", priority, source, file, loop, x, y, z, model, roll);
    }
  }

  private static String engine(net.minecraft.client.Minecraft mc, File runDir) {
    Object loaded = get("@f:net/minecraft/src/SoundManager:loaded");
    Object system = get("@f:net/minecraft/src/SoundManager:sndSystem");
    GameSettings options = mc.gameSettings;
    float sound = options.soundVolume, music = options.musicVolume;
    try {
      String started = start(options);
      Engine engine = new Engine();
      set(null, "@f:net/minecraft/src/SoundManager:sndSystem", engine);
      SoundManager manager = new SoundManager();
      manager.loadSoundSettings(options); // the engine runs already
      manager.playRandomMusicIfReady(); // no file yet
      set(manager, "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", Integer.valueOf(0));
      options.musicVolume = 1F;
      manager.playRandomMusicIfReady();
      manager.addMusic("part/calm1.ogg", new File(runDir, "calm1.ogg"));
      manager.addSound("part/step1.ogg", new File(runDir, "step1.ogg"));
      manager.addStreaming("part/13.mus", new File(runDir, "13.mus"));
      StringBuilder out = new StringBuilder(started);
      for (int state = 0; state < 8; state++) {
        set(null, "@f:net/minecraft/src/SoundManager:loaded", Boolean.valueOf((state & 1) != 0));
        set(null, "@f:net/minecraft/src/SoundManager:sndSystem", engine);
        options.soundVolume = (state & 2) != 0 ? 0.5F : 0F;
        options.musicVolume = (state & 4) != 0 ? 0.25F : 0F;
        play(mc, manager, engine);
        out.append(' ').append(engine.calls);
      }
      return out + " " + Integer.toHexString(engine.hash);
    } finally {
      options.soundVolume = sound;
      options.musicVolume = music;
      set(null, "@f:net/minecraft/src/SoundManager:loaded", loaded);
      set(null, "@f:net/minecraft/src/SoundManager:sndSystem", system);
    }
  }

  /** The engine starts with the first volume that is not 0, at the start of the game or in the options. */
  private static String start(GameSettings options) {
    StringBuilder out = new StringBuilder("starts=");
    for (int volumes = 0; volumes < 5; volumes++) {
      options.soundVolume = volumes == 1 || volumes == 3 ? 1F : 0F;
      options.musicVolume = volumes >= 2 ? 1F : 0F;
      for (int late = 0; late < 2; late++) {
        set(null, "@f:net/minecraft/src/SoundManager:loaded", Boolean.valueOf(late == 1));
        SoundManager manager = new SoundManager();
        manager.loadSoundSettings(volumes == 4 ? null : options); // without options it cannot start
        boolean first = (Boolean) get("@f:net/minecraft/src/SoundManager:loaded");
        if (late == 0 && volumes < 4) {
          set(null, "@f:net/minecraft/src/SoundManager:loaded", Boolean.FALSE);
          manager.onSoundOptionsChanged();
          first &= (Boolean) get("@f:net/minecraft/src/SoundManager:loaded");
        }
        out.append(first ? 1 : 0);
      }
    }
    return out.toString();
  }

  private static void play(net.minecraft.client.Minecraft mc, SoundManager manager, Engine engine) {
    for (String playing : new String[] {"BgMusic", "streaming", "-"}) {
      for (int turn = 0; turn < 2; turn++) { // the second time the music has just been chosen
        engine.on.clear();
        engine.on.add(playing);
        manager.playRandomMusicIfReady();
      }
      for (String name : new String[] {null, "part.none", "part.13"})
        for (float volume : new float[] {0F, 1F}) {
          engine.on.add(playing);
          manager.playStreaming(name, 1F, 2F, 3F, volume, 1F);
        }
    }
    manager.func_338_a(null, 0.5F);
    manager.func_338_a(mc.thePlayer, 0.5F);
    for (String name : new String[] {"part.none", "part.step"})
      for (float volume : new float[] {0F, 0.5F, 2F}) {
        manager.playSound(name, 1F, 2F, 3F, volume, 1F);
        manager.playSoundFX(name, volume, 1F);
      }
    manager.closeMinecraft();
    manager.onSoundOptionsChanged(); // starts another engine when none runs
    set(manager, "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", Integer.valueOf(0));
  }

  private static String files(File runDir) throws IOException {
    SoundPool pool = new SoundPool();
    StringBuilder out = new StringBuilder(pool.getRandomSound() == null ? "none" : "some");
    pool.addSound("part/step1.ogg", new File(runDir, "step1.ogg"));
    out.append(pool.getRandomSound() == null ? " none" : " some");
    out.append(pool.getRandomSoundFromSoundPool("part.none") == null ? " none" : " some");
    byte[] bytes = new byte[64];
    new Random(5L).nextBytes(bytes);
    MusInputStream in = new MusInputStream(new CodecMus(), new URL("file:/part/13.mus"),
        new ByteArrayInputStream(bytes));
    int hash = in.read();
    byte[] read = new byte[100];
    for (int count = in.read(read, 1, 50); count > 0; count = in.read(read, 1, 50))
      hash = 31 * hash + count + java.util.Arrays.hashCode(read);
    return out + " " + Integer.toHexString(hash) + " end=" + in.read();
  }
}
