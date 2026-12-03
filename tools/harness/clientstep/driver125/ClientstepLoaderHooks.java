package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

/**
 * Loader lifecycle hooks for 1.2.5 client lockstep variants. Reads {@code clientstep.policy} from
 * the run directory; vanilla runs have no policy file, so every hook is a no-op.
 */
final class ClientstepLoaderHooks {
  private static boolean knot;
  private static Long modSeed;

  static {
    Path policy = Paths.get("clientstep.policy");
    try {
      if (Files.isRegularFile(policy)) {
        List<String> lines = Files.readAllLines(policy, StandardCharsets.UTF_8);
        for (int i = 0; i < lines.size(); i++) {
          String[] part = lines.get(i).split(" ", 4);
          if (part[0].equals("remapped")) {
            knot = true;
          } else if (part[0].equals("mod-seed")) {
            modSeed = Long.valueOf(part[1]);
          }
        }
      }
    } catch (IOException error) {
      throw new ExceptionInInitializerError(error);
    }
  }

  private ClientstepLoaderHooks() {
  }

  static void beforeClient(File directory) {
    if (!knot) {
      return;
    }
    try {
      Class<?> launcher = Class.forName(
          "net.fabricmc.loader.impl.game.minecraft.applet.AppletLauncher",
          true, ClientstepLoaderHooks.class.getClassLoader());
      Field field = launcher.getField("gameDir");
      field.set(null, directory);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to set AppletLauncher.gameDir", error);
    }
  }

  static Long modSeed() {
    return modSeed;
  }
}
