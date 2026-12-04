package net.minecraft.src;

import java.io.File;
import java.util.List;
import paulscode.sound.HeadlessAudio;
import paulscode.sound.SoundSystem;

/**
 * Shared sound-seam and AWT-seam script ops and helpers for b1.7.3 and 1.2.5 lockstep drivers.
 * Only executes when enabled by opt-in script headers ({@code sound-seam}, {@code awt-seam}).
 */
final class ClientstepSeamOps {
  private static final String[] SOUND_ENTRIES = {
      "ambient/cave/cave1.ogg",
      "fire/fire.ogg", "fire/ignite.ogg",
      "liquid/water.ogg",
      "mob/chicken2.ogg", "mob/cow1.ogg", "mob/pig1.ogg", "mob/pigdeath.ogg",
      "mob/sheep1.ogg", "mob/zombie1.ogg",
      "note/bassattack.ogg", "note/bd.ogg", "note/harp.ogg", "note/hat.ogg", "note/snare.ogg",
      "portal/portal.ogg", "portal/trigger.ogg",
      "random/bow.ogg", "random/click.ogg", "random/door_close.ogg", "random/door_open.ogg",
      "random/explode.ogg", "random/fuse.ogg", "random/glass1.ogg", "random/hurt.ogg",
      "random/pop.ogg", "random/splash.ogg",
      "step/cloth1.ogg", "step/grass1.ogg", "step/grass2.ogg", "step/gravel1.ogg",
      "step/sand1.ogg", "step/stone1.ogg", "step/stone2.ogg", "step/wood1.ogg"};
  private static final String[] STREAMING_ENTRIES = {"13.ogg", "cat.ogg"};
  private static final String[] MUSIC_ENTRIES = {"calm1.ogg", "calm2.ogg", "calm3.ogg"};

  private ClientstepSeamOps() {
  }

  /** Registers deterministic virtual SoundPool entries when {@code sound-seam} enables paulscode. */
  static void installSoundPools(SoundManager manager) {
    for (int index = 0; index < SOUND_ENTRIES.length; index++) {
      String rel = SOUND_ENTRIES[index];
      manager.addSound(rel, new File("/sound-seam/sound/" + rel));
    }
    for (int index = 0; index < STREAMING_ENTRIES.length; index++) {
      String rel = STREAMING_ENTRIES[index];
      manager.addStreaming(rel, new File("/sound-seam/streaming/" + rel));
    }
    for (int index = 0; index < MUSIC_ENTRIES.length; index++) {
      String rel = MUSIC_ENTRIES[index];
      manager.addMusic(rel, new File("/sound-seam/music/" + rel));
    }
  }

  /** Emits per-tick or setup seam observations in deterministic order. */
  static List<String> collect(List<String> above, boolean emitAbove, boolean emitBelow, boolean emitAwt) {
    List<String> out = new java.util.ArrayList<String>();
    if (emitAbove && !above.isEmpty()) {
      out.addAll(above);
      above.clear();
    }
    if (emitBelow) {
      out.addAll(HeadlessAudio.drain());
    }
    if (emitAwt) {
      out.addAll(ClientstepAwt.drain());
    }
    return out;
  }

  static int ticksBeforeMusic(SoundManager manager) {
    return ((Integer) ClientstepReflect.get(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic")).intValue();
  }

  static void setTicksBeforeMusic(SoundManager manager, int value) {
    ClientstepReflect.set(manager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:ticksBeforeMusic", Integer.valueOf(value));
  }

  static boolean playMusic(SoundManager manager, Runnable vanilla) {
    int before = ticksBeforeMusic(manager);
    vanilla.run();
    return before == 0 && ticksBeforeMusic(manager) >= 12000;
  }

  static void recordAbovePos(List<String> above, String kind, String name,
      float x, float y, float z, float volume, float pitch) {
    above.add("sa " + kind + " " + clean(name) + " " + bits(x) + " " + bits(y)
        + " " + bits(z) + " " + bits(volume) + " " + bits(pitch));
  }

  static void recordAboveRel(List<String> above, String kind, String name, float volume, float pitch) {
    above.add("sa " + kind + " " + clean(name) + " - - - " + bits(volume) + " " + bits(pitch));
  }

  static boolean handles(String cmd) {
    return "sound-opts".equals(cmd) || "paulscode".equals(cmd) || "awt".equals(cmd) || "music".equals(cmd);
  }

  private static String clean(String value) {
    return value == null || value.isEmpty() ? "-" : value.replace(' ', '_');
  }

  private static String bits(float value) {
    return Integer.toHexString(Float.floatToRawIntBits(value));
  }

  /** Applies opt-in seam probe ops; returns null if {@code op[0]} is not a seam op. */
  static String apply(net.minecraft.client.Minecraft mc, ClientstepScript script,
      String[] op, String echo) {
    String cmd = op[0];
    if ("music".equals(cmd)) {
      ClientstepScript.require(op.length == 2, "music needs TICKS");
      setTicksBeforeMusic(mc.sndManager, Integer.parseInt(op[1]));
      return echo;
    }
    if ("sound-opts".equals(cmd)) {
      ClientstepScript.require(op.length == 3, "sound-opts needs SOUND MUSIC");
      mc.gameSettings.soundVolume = Float.parseFloat(op[1]);
      mc.gameSettings.musicVolume = Float.parseFloat(op[2]);
      mc.sndManager.onSoundOptionsChanged();
      return echo;
    }
    if ("paulscode".equals(cmd)) {
      return applyPaulscode(mc, script, op, echo);
    }
    if ("awt".equals(cmd)) {
      return applyAwt(mc, script, op, echo);
    }
    return null;
  }

  private static String applyPaulscode(net.minecraft.client.Minecraft mc, ClientstepScript script,
      String[] op, String echo) {
    ClientstepScript.require(script.soundBelow(), "paulscode op needs sound-seam below or both");
    ClientstepScript.require(op.length >= 2, "paulscode op needs a subcommand");
    SoundSystem sys = (SoundSystem) ClientstepReflect.get(mc.sndManager, SoundManager.class,
        "@f:net/minecraft/src/SoundManager:sndSystem");
    ClientstepScript.require(sys != null, "SoundSystem is not loaded");
    String sub = op[1];
    if ("quickplay".equals(sub)) {
      ClientstepScript.require(op.length == 9,
          "paulscode quickplay needs ID LOOP X Y Z ATT DIST");
      String id = op[2];
      boolean loop = "1".equals(op[3]) || "true".equals(op[3]);
      float x = Float.parseFloat(op[4]), y = Float.parseFloat(op[5]), z = Float.parseFloat(op[6]);
      int att = Integer.parseInt(op[7]);
      float dist = Float.parseFloat(op[8]);
      String source = sys.quickPlay(false, id, loop, x, y, z, att, dist);
      return echo + " " + source;
    }
    if ("move".equals(sub)) {
      ClientstepScript.require(op.length == 6, "paulscode move needs SOURCE X Y Z");
      sys.setPosition(op[2], Float.parseFloat(op[3]), Float.parseFloat(op[4]),
          Float.parseFloat(op[5]));
      return echo;
    }
    if ("att".equals(sub)) {
      ClientstepScript.require(op.length == 5, "paulscode att needs SOURCE ATT DIST");
      sys.setAttenuation(op[2], Integer.parseInt(op[3]));
      sys.setDistOrRoll(op[2], Float.parseFloat(op[4]));
      return echo;
    }
    if ("stop".equals(sub)) {
      ClientstepScript.require(op.length == 3, "paulscode stop needs SOURCE");
      sys.stop(op[2]);
      return echo;
    }
    throw new IllegalArgumentException("unknown paulscode op: " + sub);
  }

  private static String applyAwt(net.minecraft.client.Minecraft mc, ClientstepScript script,
      String[] op, String echo) {
    ClientstepScript.require(script.awtSeam, "awt op needs awt-seam on");
    ClientstepScript.require(op.length >= 2, "awt op needs a subcommand");
    String sub = op[1];
    if ("missing-tex".equals(sub)) {
      ClientstepScript.require(op.length == 3, "awt missing-tex needs PATH");
      int id = new RenderEngine(mc.texturePackList, mc.gameSettings).getTexture(op[2]);
      ClientstepAwt.recordMissingTexture(op[2], id);
      return echo + " id=" + id;
    }
    if ("crash".equals(sub)) {
      ClientstepScript.require(op.length >= 4, "awt crash needs general|driver MESSAGE...");
      String kind = op[2];
      StringBuilder reason = new StringBuilder();
      for (int index = 3; index < op.length; index++) {
        if (index > 3) {
          reason.append(' ');
        }
        reason.append(op[index]);
      }
      String msg = reason.toString();
      Throwable ex = "driver".equals(kind)
          ? new RuntimeException("Pixel format not accelerated: " + msg)
          : new RuntimeException(msg);
      ex.setStackTrace(new StackTraceElement[] {
          new StackTraceElement("Minecraft", "run", "Minecraft.java", 1)});
      ClientstepAwt.enterCrashProbe();
      try {
        mc.displayUnexpectedThrowable(new UnexpectedThrowable(msg, ex));
      } finally {
        ClientstepAwt.exitCrashProbe();
      }
      return echo;
    }
    throw new IllegalArgumentException("unknown awt op: " + sub);
  }
}
