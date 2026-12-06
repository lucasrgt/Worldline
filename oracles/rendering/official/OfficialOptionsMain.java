import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import net.minecraft.client.Minecraft;

/** Drives real Beta 1.7.3 {@code GameSettings} ({@code kv}) save and reload on the official JAR. */
public final class OfficialOptionsMain {
  private static final int[] NEW_KEYS = {23, 36, 37, 38, 54, 29, 34, 15, 28, 47};
  private static final String[] OPT_NAMES = {
      "MUSIC", "SOUND", "INVERT_MOUSE", "SENSITIVITY", "RENDER_DISTANCE", "VIEW_BOBBING",
      "ANAGLYPH", "ADVANCED_OPENGL", "FRAMERATE_LIMIT", "DIFFICULTY", "GRAPHICS",
      "AMBIENT_OCCLUSION", "GUI_SCALE"
  };

  private OfficialOptionsMain() {
  }

  public static void runOptions(String mode, String runDirText, String outDirText)
      throws Exception {
    RenderClock.reset();
    RenderRandom.configure(new OfficialRenderGame());
    RenderNoWindow.Proof proof = RenderNoWindow.verify();
    Path runDir = Paths.get(runDirText);
    Path outDir = Paths.get(outDirText);
    Files.createDirectories(runDir);
    Files.createDirectories(outDir);
    File dir = runDir.toFile();
    Minecraft mc = bootMinimal(dir);
    try {
      kv s = mc.z;
      if ("save".equals(mode)) {
        mutateAll(s);
        s.b();
        Files.write(outDir.resolve("options.txt"), Files.readAllBytes(runDir.resolve("options.txt")));
        Files.write(outDir.resolve("state-save.txt"),
            dumpState(s, proof).getBytes(StandardCharsets.UTF_8));
      } else if ("reload".equals(mode)) {
        Files.write(outDir.resolve("state-reload.txt"),
            dumpState(s, proof).getBytes(StandardCharsets.UTF_8));
        s.b();
        Files.write(outDir.resolve("options-reloaded.txt"),
            Files.readAllBytes(runDir.resolve("options.txt")));
      } else {
        throw new IllegalArgumentException("unknown options mode: " + mode);
      }
      RenderNoWindow.verify();
    } finally {
      mc.J = false;
    }
  }

  private static Minecraft bootMinimal(File dir) {
    Minecraft mc = new Minecraft(null, null, null, RenderGame.WIDTH, RenderGame.HEIGHT, false) {
      @Override
      public void a(mh crash) {
        throw new IllegalStateException("Minecraft crash: " + crash.a, crash.b);
      }
    };
    RenderReflect.set(mc, Minecraft.class, "Z", dir);
    mc.k = new gr("Worldline", "");
    mc.B = OfficialRenderSupport.newSoundManager();
    mc.z = new kv(mc, dir);
    mc.D = new ik(mc, dir);
    mc.p = new ji(mc.D, mc.z);
    RenderReflect.set(mc, Minecraft.class, "S", new cx());
    mc.g = new n(mc, mc.p);
    return mc;
  }

  private static void mutateAll(kv s) {
    s.a(ht.a, 0.35F);
    s.a(ht.b, 0.65F);
    s.a(ht.d, 0.75F);
    s.a(ht.c, 1);
    s.a(ht.e, 2);
    s.a(ht.m, 3);
    s.a(ht.f, 1);
    s.a(ht.g, 1);
    s.a(ht.h, 1);
    s.a(ht.i, 1);
    s.a(ht.j, 1);
    s.a(ht.k, 1);
    s.a(ht.l, 1);
    s.l = ProceduralTexturePack.PACK_NAME;
    s.C = "play.example.invalid_25565";
    for (int i = 0; i < NEW_KEYS.length; i++) {
      s.a(i, NEW_KEYS[i]);
    }
  }

  private static String dumpState(kv s, RenderNoWindow.Proof proof) {
    StringBuilder out = new StringBuilder();
    out.append("no_window ").append(proof.summaryLine()).append('\n');
    out.append(String.format(Locale.ROOT, "music=%.6f%n", s.a));
    out.append(String.format(Locale.ROOT, "sound=%.6f%n", s.b));
    out.append("invertYMouse=").append(s.d).append('\n');
    out.append(String.format(Locale.ROOT, "mouseSensitivity=%.6f%n", s.c));
    out.append("viewDistance=").append(s.e).append('\n');
    out.append("guiScale=").append(s.I).append('\n');
    out.append("bobView=").append(s.f).append('\n');
    out.append("anaglyph3d=").append(s.g).append('\n');
    out.append("advancedOpengl=").append(s.h).append('\n');
    out.append("fpsLimit=").append(s.i).append('\n');
    out.append("difficulty=").append(s.y).append('\n');
    out.append("fancyGraphics=").append(s.j).append('\n');
    out.append("ao=").append(s.k).append('\n');
    out.append("skin=").append(s.l).append('\n');
    out.append("lastServer=").append(s.C).append('\n');
    ht[] opts = ht.values();
    for (int i = 0; i < opts.length; i++) {
      out.append("label.").append(OPT_NAMES[i]).append('=').append(s.c(opts[i])).append('\n');
    }
    for (int i = 0; i < s.w.length; i++) {
      out.append("key.").append(s.w[i].a).append('=').append(s.w[i].b).append('|')
          .append(s.a(i)).append('|').append(s.b(i)).append('\n');
    }
    return out.toString();
  }
}
