import java.lang.reflect.Field;
import java.util.Locale;

/**
 * Probe ops that set client state the way the vanilla tick or run loop would leave it: a named
 * field of the player, settings, controller or HUD, the converged vignette, and the per-frame
 * {@code PlayerController.setPartialTime} call {@code Minecraft.run} makes before each frame.
 */
final class RenderProbeState {
  private static final String MC = RenderProbe.MC;
  private final RenderProbe probe;
  private boolean partialTime;

  RenderProbeState(RenderProbe probe) {
    this.probe = probe;
  }

  boolean apply(String[] op) throws Exception {
    switch (op[0]) {
      case "set": set(op[1], op[2], op[3]); break;
      case "get": set(op[1], op[2], null); break;
      case "vignette": vignette(Integer.parseInt(op[1])); break;
      case "partial-time": partialTime = true; break;
      case "sound-boundary": soundBoundary(); break;
      case "mouse-delta":
        org.lwjgl.input.Mouse.worldlineDelta(Integer.parseInt(op[1]), Integer.parseInt(op[2]));
        probe.lines.add("state mouse-delta " + op[1] + " " + op[2]);
        break;
      case "mouse":
        mouse(Integer.parseInt(op[1]), Integer.parseInt(op[2]), Integer.parseInt(op[3]) != 0);
        break;
      case "chat-age": chatAge(Integer.parseInt(op[1])); break;
      case "fish":
        fish(Double.parseDouble(op[1]), Double.parseDouble(op[2]), Double.parseDouble(op[3]));
        break;
      default:
        return false;
    }
    return true;
  }

  /** {@code Minecraft.run} calls {@code playerController.setPartialTime} before every frame. */
  void beforeFrame(float partial) {
    if (partialTime) {
      Object controller = probe.names.get(probe.mc, MC, "playerController");
      probe.names.call(controller, "net/minecraft/src/PlayerController", "setPartialTime",
          "(F)V", partial);
    }
  }

  /**
   * {@code SoundManager.loadSoundSettings} as {@code Minecraft.startGame} calls it (streaming
   * names keep their digits from then on). Volume sliders reach {@code onSoundOptionsChanged},
   * which would start the paulscode sound system, so the manager is then marked loaded with a
   * {@link SilentSoundSystem}: the slider, label and {@code options.txt} paths run unchanged.
   */
  private void soundBoundary() {
    String owner = "net/minecraft/src/SoundManager";
    Object sound = probe.names.get(probe.mc, MC, "sndManager");
    Object settings = probe.names.get(probe.mc, MC, "gameSettings");
    if ((Float) probe.names.get(settings, "net/minecraft/src/GameSettings", "soundVolume") != 0.0F
        || (Float) probe.names.get(settings, "net/minecraft/src/GameSettings", "musicVolume")
            != 0.0F) {
      throw new IllegalStateException("sound-boundary needs both volumes at 0");
    }
    // Minecraft.startGame order; with both volumes 0 it does not load the sound library.
    probe.names.call(sound, owner, "loadSoundSettings", "(Lnet/minecraft/src/GameSettings;)V",
        settings);
    probe.names.set(null, owner, "loaded", Boolean.TRUE);
    probe.names.set(null, owner, "sndSystem", RenderReflect.allocate(SilentSoundSystem.class));
  }

  /** Never constructed (no command thread); every call the volume path makes is a no-op. */
  static final class SilentSoundSystem extends paulscode.sound.SoundSystem {
    private SilentSoundSystem() {
    }

    @Override
    public void stop(String source) {
    }

    @Override
    public void setVolume(String source, float value) {
    }
  }

  /**
   * The cursor at GUI coordinates {@code gx gy} with button 0 held or released: every following
   * frame's {@code updateCameraAndRender} reads them for {@code drawScreen}, and the screens
   * that poll {@code Mouse.isButtonDown} ({@code GuiSlot}, {@code GuiAchievements}) see the button.
   */
  private void mouse(int gx, int gy, boolean down) throws Exception {
    Object settings = probe.names.get(probe.mc, MC, "gameSettings");
    int width = (Integer) probe.names.get(probe.mc, MC, "displayWidth");
    int height = (Integer) probe.names.get(probe.mc, MC, "displayHeight");
    Object resolution = probe.names.cls("net/minecraft/src/ScaledResolution")
        .getConstructor(probe.names.cls("net/minecraft/src/GameSettings"), int.class, int.class)
        .newInstance(settings, width, height);
    int sw = (Integer) probe.names.call(resolution, "net/minecraft/src/ScaledResolution",
        "getScaledWidth", "()I");
    int sh = (Integer) probe.names.call(resolution, "net/minecraft/src/ScaledResolution",
        "getScaledHeight", "()I");
    org.lwjgl.input.Mouse.setCursorPosition(gx * width / sw, (sh - 1 - gy) * height / sh);
    org.lwjgl.input.Mouse.worldlineButton(0, down);
    probe.lines.add("state mouse " + gx + " " + gy + " button=" + (down ? 1 : 0));
  }

  /** Every HUD chat line as if {@code GuiIngame.updateTick} had aged it {@code ticks} times. */
  private void chatAge(int ticks) {
    Object ingame = probe.names.get(probe.mc, MC, "ingameGUI");
    for (Object line : (java.util.List<?>) probe.names.get(ingame, "net/minecraft/src/GuiIngame",
        "chatMessageList")) {
      probe.names.set(line, "net/minecraft/src/ChatLine", "updateCounter", ticks);
    }
    probe.lines.add("state chat-age " + ticks);
  }

  /** {@code new EntityFish(world, player)} moved to x y z: the bobber and the player's line. */
  private void fish(double x, double y, double z) throws Exception {
    String entity = "net/minecraft/src/Entity";
    Object player = probe.names.get(probe.mc, MC, "thePlayer");
    Object world = probe.names.get(probe.mc, MC, "theWorld");
    Object fish = probe.names.cls("net/minecraft/src/EntityFish")
        .getConstructor(probe.names.cls("net/minecraft/src/World"),
            probe.names.cls("net/minecraft/src/EntityPlayer"))
        .newInstance(world, player);
    probe.names.call(fish, entity, "setPosition", "(DDD)V", x, y, z);
    for (String prev : new String[] {"prevPosX", "lastTickPosX"}) {
      probe.names.set(fish, entity, prev, x);
    }
    for (String prev : new String[] {"prevPosY", "lastTickPosY"}) {
      probe.names.set(fish, entity, prev, y);
    }
    for (String prev : new String[] {"prevPosZ", "lastTickPosZ"}) {
      probe.names.set(fish, entity, prev, z);
    }
    Object joined = probe.names.call(world, "net/minecraft/src/World", "entityJoinedWorld",
        "(Lnet/minecraft/src/Entity;)Z", fish);
    probe.lines.add("state fish joined=" + joined + " angler="
        + (probe.names.get(player, "net/minecraft/src/EntityPlayer", "fishEntity") == fish));
  }

  /** {@code set TARGET Owner.field VALUE}: one field, parsed by its declared type; no value reads. */
  private void set(String target, String member, String value) throws Exception {
    int dot = member.indexOf('.');
    String simple = member.substring(0, dot);
    String owner = "Minecraft".equals(simple) ? MC : "net/minecraft/src/" + simple;
    Object object = target(target);
    Field field = probe.names.field(owner, member.substring(dot + 1));
    Class<?> type = field.getType();
    if (value == null) {
      probe.lines.add("state " + target + " " + member + "=" + field.get(object));
      return;
    } else if (type == float.class) {
      field.setFloat(object, Float.parseFloat(value));
    } else if (type == double.class) {
      field.setDouble(object, Double.parseDouble(value));
    } else if (type == int.class) {
      field.setInt(object, Integer.parseInt(value));
    } else if (type == boolean.class) {
      field.setBoolean(object, Boolean.parseBoolean(value));
    } else if (type == String.class) {
      field.set(object, value);
    } else {
      throw new IllegalArgumentException("probe set cannot write " + member + " of " + type);
    }
    probe.lines.add("state " + target + " " + member + "=" + field.get(object));
  }

  private Object target(String name) {
    switch (name) {
      case "mc": return probe.mc;
      case "player": return probe.names.get(probe.mc, MC, "thePlayer");
      case "settings": return probe.names.get(probe.mc, MC, "gameSettings");
      case "controller": return probe.names.get(probe.mc, MC, "playerController");
      case "ingame": return probe.names.get(probe.mc, MC, "ingameGUI");
      case "renderer": return probe.names.get(probe.mc, MC, "entityRenderer");
      case "global": return probe.names.get(probe.mc, MC, "renderGlobal");
      case "mouse": return probe.names.get(probe.mc, MC, "mouseHelper");
      default: throw new IllegalArgumentException("unknown probe target: " + name);
    }
  }

  /**
   * {@code GuiIngame.renderVignette} with the player's brightness, {@code count} times: each call
   * moves {@code prevVignetteBrightness} 1% of the way, as one rendered frame does.
   */
  private void vignette(int count) {
    Object player = probe.names.get(probe.mc, MC, "thePlayer");
    Object ingame = probe.names.get(probe.mc, MC, "ingameGUI");
    float brightness = (Float) probe.names.call(player, "net/minecraft/src/Entity",
        "getEntityBrightness", "(F)F", 0.0F);
    for (int i = 0; i < count; i++) {
      probe.names.call(ingame, "net/minecraft/src/GuiIngame", "renderVignette", "(FII)V",
          brightness, 427, 240);
    }
    Object settled = probe.names.get(ingame, "net/minecraft/src/GuiIngame",
        "prevVignetteBrightness");
    probe.lines.add(String.format(Locale.ROOT, "state vignette calls=%d brightness=%s prev=%s",
        count, brightness, settled));
  }
}
