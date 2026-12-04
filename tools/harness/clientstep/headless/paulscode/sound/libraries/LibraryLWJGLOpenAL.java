package paulscode.sound.libraries;

import paulscode.sound.Library;
import paulscode.sound.SoundSystemException;

/** Headless OpenAL null library matching {@code paulscode.sound.libraries.LibraryLWJGLOpenAL}. */
public class LibraryLWJGLOpenAL extends Library {
  @Override
  public void init() throws SoundSystemException {
    super.init();
  }

  public static boolean libraryCompatible() {
    return true;
  }

  public static boolean alPitchSupported() {
    return true;
  }

  public static String getTitle() {
    return "LWJGL OpenAL (headless null)";
  }

  public static String getDescription() {
    return "Deterministic headless null OpenAL sound device";
  }
}
