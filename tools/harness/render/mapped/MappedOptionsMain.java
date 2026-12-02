import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.src.EnumOptions;
import net.minecraft.src.GameSettings;
import net.minecraft.src.OpenGlCapsChecker;
import net.minecraft.src.RenderEngine;
import net.minecraft.src.RenderGlobal;
import net.minecraft.src.Session;
import net.minecraft.src.TexturePackList;
import net.minecraft.src.UnexpectedThrowable;

/** Drives real Beta 1.7.3 {@link GameSettings} save and cold-JVM reload on the mapped twin. */
public final class MappedOptionsMain {
  private static final int[] NEW_KEYS = {23, 36, 37, 38, 54, 29, 34, 15, 28, 47};

  private MappedOptionsMain() {
  }

  public static void runOptions(String mode, String runDirText, String outDirText)
      throws Exception {
    RenderClock.reset();
    RenderRandom.configure(new MappedRenderGame());
    RenderNoWindow.Proof proof = RenderNoWindow.verify();
    Path runDir = Paths.get(runDirText);
    Path outDir = Paths.get(outDirText);
    Files.createDirectories(runDir);
    Files.createDirectories(outDir);
    File dir = runDir.toFile();
    Minecraft mc = bootMinimal(dir);
    try {
      GameSettings s = mc.gameSettings;
      if ("save".equals(mode)) {
        mutateAll(s);
        s.saveOptions();
        Files.write(outDir.resolve("options.txt"), Files.readAllBytes(runDir.resolve("options.txt")));
        Files.write(outDir.resolve("state-save.txt"),
            dumpState(s, proof).getBytes(StandardCharsets.UTF_8));
      } else if ("reload".equals(mode)) {
        Files.write(outDir.resolve("state-reload.txt"),
            dumpState(s, proof).getBytes(StandardCharsets.UTF_8));
        s.saveOptions();
        Files.write(outDir.resolve("options-reloaded.txt"),
            Files.readAllBytes(runDir.resolve("options.txt")));
      } else {
        throw new IllegalArgumentException("unknown options mode: " + mode);
      }
      RenderNoWindow.verify();
    } finally {
      mc.running = false;
    }
  }

  private static Minecraft bootMinimal(File dir) {
    Minecraft mc = new Minecraft(null, null, null, RenderGame.WIDTH, RenderGame.HEIGHT, false) {
      @Override
      public void displayUnexpectedThrowable(UnexpectedThrowable crash) {
        throw new IllegalStateException("Minecraft crash: " + crash.description, crash.exception);
      }
    };
    RenderReflect.set(mc, Minecraft.class, "mcDataDir", dir);
    mc.session = new Session("Worldline", "");
    mc.sndManager = MappedRenderSupport.newSoundManager();
    mc.gameSettings = new GameSettings(mc, dir);
    mc.texturePackList = new TexturePackList(mc, dir);
    mc.renderEngine = new RenderEngine(mc.texturePackList, mc.gameSettings);
    RenderReflect.set(mc, Minecraft.class, "glCapabilities", new OpenGlCapsChecker());
    mc.renderGlobal = new RenderGlobal(mc, mc.renderEngine);
    return mc;
  }

  private static void mutateAll(GameSettings s) {
    s.setOptionFloatValue(EnumOptions.MUSIC, 0.35F);
    s.setOptionFloatValue(EnumOptions.SOUND, 0.65F);
    s.setOptionFloatValue(EnumOptions.SENSITIVITY, 0.75F);
    s.setOptionValue(EnumOptions.INVERT_MOUSE, 1);
    s.setOptionValue(EnumOptions.RENDER_DISTANCE, 2);
    s.setOptionValue(EnumOptions.GUI_SCALE, 3);
    s.setOptionValue(EnumOptions.VIEW_BOBBING, 1);
    s.setOptionValue(EnumOptions.ANAGLYPH, 1);
    s.setOptionValue(EnumOptions.ADVANCED_OPENGL, 1);
    s.setOptionValue(EnumOptions.FRAMERATE_LIMIT, 1);
    s.setOptionValue(EnumOptions.DIFFICULTY, 1);
    s.setOptionValue(EnumOptions.GRAPHICS, 1);
    s.setOptionValue(EnumOptions.AMBIENT_OCCLUSION, 1);
    s.skin = ProceduralTexturePack.PACK_NAME;
    s.lastServer = "play.example.invalid_25565";
    for (int i = 0; i < NEW_KEYS.length; i++) {
      s.setKeyBinding(i, NEW_KEYS[i]);
    }
  }

  private static String dumpState(GameSettings s, RenderNoWindow.Proof proof) {
    StringBuilder out = new StringBuilder();
    out.append("no_window ").append(proof.summaryLine()).append('\n');
    out.append(String.format(Locale.ROOT, "music=%.6f%n", s.musicVolume));
    out.append(String.format(Locale.ROOT, "sound=%.6f%n", s.soundVolume));
    out.append("invertYMouse=").append(s.invertMouse).append('\n');
    out.append(String.format(Locale.ROOT, "mouseSensitivity=%.6f%n", s.mouseSensitivity));
    out.append("viewDistance=").append(s.renderDistance).append('\n');
    out.append("guiScale=").append(s.guiScale).append('\n');
    out.append("bobView=").append(s.viewBobbing).append('\n');
    out.append("anaglyph3d=").append(s.anaglyph).append('\n');
    out.append("advancedOpengl=").append(s.advancedOpengl).append('\n');
    out.append("fpsLimit=").append(s.limitFramerate).append('\n');
    out.append("difficulty=").append(s.difficulty).append('\n');
    out.append("fancyGraphics=").append(s.fancyGraphics).append('\n');
    out.append("ao=").append(s.ambientOcclusion).append('\n');
    out.append("skin=").append(s.skin).append('\n');
    out.append("lastServer=").append(s.lastServer).append('\n');
    for (EnumOptions opt : EnumOptions.values()) {
      out.append("label.").append(opt.name()).append('=').append(s.getKeyBinding(opt)).append('\n');
    }
    for (int i = 0; i < s.keyBindings.length; i++) {
      out.append("key.").append(s.keyBindings[i].keyDescription).append('=')
          .append(s.keyBindings[i].keyCode).append('|')
          .append(s.getKeyBindingDescription(i)).append('|')
          .append(s.getOptionDisplayString(i)).append('\n');
    }
    return out.toString();
  }
}
