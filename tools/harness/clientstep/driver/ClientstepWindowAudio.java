package net.minecraft.src;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Real sound observation for the real-window driver. The vanilla SoundManager plays through the
 * real paulscode SoundSystem and OpenAL; before each vanilla call this class reads, without
 * drawing, which file the vanilla pool generator is about to pick (a copy of SoundPool.rand), so
 * the trace names the file variant and the music track. Each file's decoded PCM is hashed once
 * with the vanilla CodecJOrbis. drain() waits, at a frame boundary, until the SoundSystem command
 * thread has run every queued command, so SoundSystem.playing (which holds the music countdown)
 * reads the same at the same tick in every run.
 */
final class ClientstepWindowAudio {
  private static final String SOUNDS = "@f:net/minecraft/src/SoundManager:soundPoolSounds";
  private static final String STREAMING = "@f:net/minecraft/src/SoundManager:soundPoolStreaming";
  private static final String MUSIC = "@f:net/minecraft/src/SoundManager:soundPoolMusic";
  private final SoundManager manager;
  private final List<String[]> pending = new ArrayList<>();
  private final Map<String, String> pcm = new HashMap<>();
  private net.minecraft.client.Minecraft mc;
  private ClientstepObserver observer;
  private int musicBefore;
  private Random musicDraw;
  private String playing = "music=0 stream=0";

  ClientstepWindowAudio(SoundManager manager) {
    this.manager = manager;
  }

  void bind(net.minecraft.client.Minecraft value, ClientstepObserver out) {
    mc = value;
    observer = out;
  }

  /** The OpenAL device and the installed pools, in the order the resource thread added them. */
  String header() {
    drain();
    StringBuilder order = new StringBuilder();
    int[] sizes = new int[3];
    String[] pools = {SOUNDS, STREAMING, MUSIC};
    for (int index = 0; index < 3; index++)
      for (Object entry : (List<?>) ClientstepReflect.get(pool(pools[index]), SoundPool.class,
          "@f:net/minecraft/src/SoundPool:allSoundPoolEntries")) {
        order.append(index).append(((SoundPoolEntry) entry).soundName).append('\n');
        sizes[index]++;
      }
    return "al=" + loaded() + " sounds=" + sizes[0] + " streaming=" + sizes[1] + " music=" + sizes[2]
        + " pools=" + ClientstepObserver.sha(order.toString()).substring(0, 16);
  }

  /** Before a vanilla playSound, playSoundFX or playStreaming: the file the pool will pick; always true. */
  boolean sound(String kind, String name, boolean audible) {
    if (loaded() && mc.gameSettings.soundVolume != 0.0F && name != null) // playStreaming(null) only stops the record
      pick(kind, name, audible);
    return true;
  }

  private void pick(String kind, String name, boolean audible) {
    List<?> list = (List<?>) ((Map<?, ?>) ClientstepReflect.get(pool(kind.equals("stream") ? STREAMING : SOUNDS),
        SoundPool.class, "@f:net/minecraft/src/SoundPool:nameToSoundPoolEntriesMapping")).get(name);
    if (list == null) {
      pending.add(new String[] {"ws", kind + " " + name + " none"});
      return;
    }
    Random generator = draw(kind.equals("stream") ? STREAMING : SOUNDS);
    SoundPoolEntry entry = (SoundPoolEntry) list.get(generator.nextInt(list.size()));
    pending.add(new String[] {"ws", kind + " " + name + " " + entry.soundName + " of=" + list.size() + " play="
        + (audible ? 1 : 0) + " pcm=" + pcm(entry)});
  }

  /** Runs the vanilla playRandomMusicIfReady; true when it chose a track this tick. */
  boolean music(Runnable vanilla) {
    musicBefore();
    vanilla.run();
    return musicAfter();
  }

  private void musicBefore() {
    musicBefore = (Integer) ClientstepReflect.get(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class);
    musicDraw = draw(MUSIC);
  }

  private boolean musicAfter() {
    int after = (Integer) ClientstepReflect.get(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", int.class);
    if (musicBefore != 0 || after < 12000)
      return false;
    List<?> all = (List<?>) ClientstepReflect.get(pool(MUSIC), SoundPool.class,
        "@f:net/minecraft/src/SoundPool:allSoundPoolEntries");
    SoundPoolEntry entry = (SoundPoolEntry) all.get(musicDraw.nextInt(all.size()));
    pending.add(new String[] {"wm", entry.soundName + " of=" + all.size() + " next=" + after + " pcm=" + pcm(entry)});
    return true;
  }

  /** Waits until the SoundSystem command thread has executed every queued command. */
  void drain() {
    if (!loaded())
      return;
    try {
      Object system = ClientstepReflect.get(null, SoundManager.class, "@f:net/minecraft/src/SoundManager:sndSystem");
      Class<?> config = Class.forName("paulscode.sound.SoundSystemConfig");
      Object lock = config.getField("THREAD_SYNC").get(null);
      Field queue = Class.forName("paulscode.sound.SoundSystem").getDeclaredField("commandQueue");
      queue.setAccessible(true);
      long deadline = System.nanoTime() + 5000000000L;
      while (true) {
        synchronized (lock) {
          List<?> commands = (List<?>) queue.get(system);
          if (commands == null || commands.isEmpty())
            break;
        }
        ClientstepScript.require(System.nanoTime() < deadline, "the sound command thread did not drain");
        java.util.concurrent.locks.LockSupport.parkNanos(1000000L);
      }
      java.lang.reflect.Method state = system.getClass().getMethod("playing", String.class);
      String now = "music=" + ((Boolean) state.invoke(system, "BgMusic") ? 1 : 0) + " stream="
          + ((Boolean) state.invoke(system, "streaming") ? 1 : 0);
      if (!now.equals(playing))
        pending.add(new String[] {"wp", playing = now});
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("the paulscode SoundSystem is unreachable", error);
    }
  }

  void flush(int tick) throws java.io.IOException {
    for (String[] line : pending)
      observer.line(line[0] + " " + tick + " " + line[1]);
    pending.clear();
  }

  private boolean loaded() {
    return (Boolean) ClientstepReflect.get(null, SoundManager.class, "@f:net/minecraft/src/SoundManager:loaded");
  }

  private SoundPool pool(String marker) {
    return (SoundPool) ClientstepReflect.get(manager, SoundManager.class, marker, SoundPool.class);
  }

  /** A copy of the pool's generator: the next draw it would make, without making it. */
  private Random draw(String marker) {
    Random copy = new Random(0L);
    long state = ClientstepReflect.state((Random) ClientstepReflect.get(pool(marker), SoundPool.class,
        "@f:net/minecraft/src/SoundPool:rand"));
    copy.setSeed(state ^ 0x5DEECE66DL); // setSeed scrambles with the multiplier; this restores the state
    return copy;
  }

  /** SHA-256 prefix of the file's PCM as the vanilla CodecJOrbis decodes it, once per file. */
  private String pcm(SoundPoolEntry entry) {
    return pcm.computeIfAbsent(entry.soundName, name -> {
      if (!name.endsWith(".ogg"))
        return "-";
      try {
        Class<?> codec = Class.forName("paulscode.sound.codecs.CodecJOrbis");
        Object decoder = codec.getConstructor().newInstance();
        if (!(Boolean) codec.getMethod("initialize", java.net.URL.class).invoke(decoder, entry.soundUrl))
          return "unreadable";
        Object buffer = codec.getMethod("readAll").invoke(decoder);
        byte[] data = (byte[]) buffer.getClass().getField("audioData").get(buffer);
        codec.getMethod("cleanup").invoke(decoder);
        return ClientstepObserver.sha(data).substring(0, 16) + ":" + data.length;
      } catch (ReflectiveOperationException error) {
        throw new IllegalStateException("CodecJOrbis failed on " + name, error);
      }
    });
  }
}
