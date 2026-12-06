package paulscode.sound;

import java.util.ArrayList;
import java.util.List;

/**
 * Deterministic event recorder for the headless null audio device below {@code paulscode}.
 * Disabled by default so existing headless traces and hashes never execute or emit seam events.
 */
public final class HeadlessAudio {
  private static final List<String> EVENTS = new ArrayList<String>();
  private static boolean enabled;
  private static String lastListenerPos;
  private static String lastListenerOri;

  private HeadlessAudio() {
  }

  public static void reset(boolean enable) {
    EVENTS.clear();
    enabled = enable;
    lastListenerPos = null;
    lastListenerOri = null;
  }

  public static boolean isEnabled() {
    return enabled;
  }

  public static List<String> drain() {
    if (EVENTS.isEmpty()) {
      return new ArrayList<String>(0);
    }
    List<String> copy = new ArrayList<String>(EVENTS);
    EVENTS.clear();
    return copy;
  }

  static void recordSource(String op, boolean priority, String source, String id,
      boolean loop, float x, float y, float z, int attModel, float distOrRoll) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb " + op + " " + safe(source) + " id=" + safe(id)
        + " prio=" + (priority ? "1" : "0") + " loop=" + (loop ? "1" : "0")
        + " x=" + bits(x) + " y=" + bits(y) + " z=" + bits(z)
        + " att=" + attModel + " dist=" + bits(distOrRoll));
  }

  static void recordAction(String op, String source) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb " + op + " " + safe(source));
  }

  static void recordPosition(String source, float x, float y, float z) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb setPosition " + safe(source) + " " + bits(x) + " " + bits(y) + " " + bits(z));
  }

  static void recordFloat(String op, String source, float value) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb " + op + " " + safe(source) + " " + bits(value));
  }

  static void recordInt(String op, String source, int value) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb " + op + " " + safe(source) + " " + value);
  }

  static void recordFlag(String op, String source, boolean value) {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb " + op + " " + safe(source) + " " + (value ? "1" : "0"));
  }

  static void recordListenerPosition(float x, float y, float z) {
    if (!enabled) {
      return;
    }
    String next = "sb setListenerPosition " + bits(x) + " " + bits(y) + " " + bits(z);
    if (!next.equals(lastListenerPos)) {
      lastListenerPos = next;
      EVENTS.add(next);
    }
  }

  static void recordListenerOrientation(float lx, float ly, float lz,
      float ux, float uy, float uz) {
    if (!enabled) {
      return;
    }
    String next = "sb setListenerOrientation " + bits(lx) + " " + bits(ly) + " " + bits(lz)
        + " " + bits(ux) + " " + bits(uy) + " " + bits(uz);
    if (!next.equals(lastListenerOri)) {
      lastListenerOri = next;
      EVENTS.add(next);
    }
  }

  static void recordCleanup() {
    if (!enabled) {
      return;
    }
    EVENTS.add("sb cleanup");
  }

  private static String safe(String value) {
    if (value == null || value.isEmpty()) {
      return "-";
    }
    return value.replace(' ', '_');
  }

  private static String bits(float value) {
    return Integer.toHexString(Float.floatToRawIntBits(value));
  }
}
