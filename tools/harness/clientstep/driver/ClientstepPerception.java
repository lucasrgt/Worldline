package net.minecraft.src;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code client-trace 4} perception events, in call order: every sound the client asks
 * {@code SoundManager} to play ({@code s}), every particle request that reaches
 * {@code RenderGlobal.spawnParticle} and every {@code EntityFX} added to {@code EffectRenderer}
 * ({@code x}), and every note-block note ({@code n}). Sources are read from the call stack, which
 * is the same in both twins because the markers below are remapped with the driver; nothing here
 * changes game state.
 */
final class ClientstepPerception {
  private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
  private static final String[] AT_ENTITY = member(
      "@m:net/minecraft/src/World:playSoundAtEntity:(Lnet/minecraft/src/Entity;Ljava/lang/String;FF)V");
  private static final String[] NOTE = member(
      "@m:net/minecraft/src/BlockNote:playBlock:(Lnet/minecraft/src/World;IIIII)V");
  private final List<String> lines = new ArrayList<>();
  private int tick;
  private String request;
  private String lastWorldSound = "-";

  void tick(int value) {
    tick = value;
  }

  /** A positional SoundManager.playSound or playStreaming call; World.playSoundAtEntity is "entity". */
  void positional(String name, float x, float y, float z, float volume, float pitch) {
    String source = called(World.class, AT_ENTITY) ? "entity" : "world";
    lines.add("s " + tick + " " + source + " " + name + " " + bits(x) + " " + bits(y) + " " + bits(z) + " "
        + bits(volume) + " " + bits(pitch));
  }

  /** A listener-relative sound: "ui" for SoundManager.playSoundFX, "music" for a music selection. */
  void relative(String source, String name, float volume, float pitch) {
    lines.add("s " + tick + " " + source + " " + name + " - - - " + bits(volume) + " " + bits(pitch));
  }

  /** RenderGlobal.spawnParticle was entered; {@link #requestDone} closes it. */
  void request(String name, double x, double y, double z, double dx, double dy, double dz) {
    request = "x " + tick + " " + name + " - " + bits(x) + " " + bits(y) + " " + bits(z) + " " + bits(dx) + " "
        + bits(dy) + " " + bits(dz);
  }

  /** An EntityFX joined EffectRenderer; name is the spawnParticle name, or null for a direct addEffect. */
  void added(String name, EntityFX fx) {
    request = null;
    lines.add("x " + tick + " " + (name == null ? "-" : name) + " " + ClientstepFeel.fxType(fx) + " "
        + bits(fx.posX) + " " + bits(fx.posY) + " " + bits(fx.posZ) + " " + bits(fx.motionX) + " "
        + bits(fx.motionY) + " " + bits(fx.motionZ));
  }

  /** A request that created no EntityFX (beyond 16 blocks of the camera, or an unknown name). */
  void requestDone() {
    if (request != null)
      lines.add(request);
    request = null;
  }

  /** IWorldAccess.playSound as World dispatches it, before RenderGlobal's distance cull. */
  void worldSound(String name) {
    lastWorldSound = name;
  }

  /**
   * IWorldAccess.spawnParticle as World dispatches it. BlockNote.playBlock plays "note.NAME" and
   * then spawns "note" one block up with motionX = pitch / 24, so both values come from vanilla.
   */
  void worldParticle(String name, double x, double y, double z, double dx) {
    if (!name.equals("note") || !called(BlockNote.class, NOTE))
      return;
    String instrument = lastWorldSound.startsWith("note.") ? lastWorldSound.substring(5) : "?";
    lines.add("n " + tick + " " + (int) Math.floor(x) + " " + ((int) Math.floor(y) - 1) + " "
        + (int) Math.floor(z) + " " + instrument + " " + Math.round(dx * 24.0D));
  }

  void observe(ClientstepObserver out) throws IOException {
    for (String line : lines)
      out.line(line);
    lines.clear();
  }

  private static boolean called(Class<?> owner, String[] member) {
    return WALKER.walk(frames -> frames.anyMatch(frame -> frame.getDeclaringClass() == owner
        && frame.getMethodName().equals(member[0]) && frame.getDescriptor().equals(member[1])));
  }

  /** NAME and DESC of an {@code @m:OWNER:NAME:DESC} marker. */
  private static String[] member(String marker) {
    String[] part = marker.split(":");
    return new String[] {part[2], part[3]};
  }

  private static String bits(double value) {
    return ClientstepObserver.bits(value);
  }

  private static String bits(float value) {
    return ClientstepObserver.bits(value);
  }
}
