package org.lwjgl;

/** Offscreen replacement for LWJGL Sys. */
public final class Sys {
  private Sys() {
  }

  public static String getVersion() {
    return "2.9.4-worldline-offscreen";
  }

  public static boolean openURL(String url) {
    return false;
  }
}
