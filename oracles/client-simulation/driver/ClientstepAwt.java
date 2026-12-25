package net.minecraft.src;

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Panel;
import java.util.ArrayList;
import java.util.List;

/**
 * Opt-in AWT boundary seam capture ({@code awt-seam on}). Disabled by default so existing traces
 * never change; when enabled, records {@code Graphics.drawString} calls, missing-texture fallback
 * renders, and deterministic {@link PanelCrashReport} widget/text lines without bypassing headless mode.
 */
public final class ClientstepAwt {
  private static final List<String> EVENTS = new ArrayList<String>();
  private static boolean enabled;
  private static boolean inCrashProbe;

  private ClientstepAwt() {
  }

  public static void reset(boolean enable) {
    EVENTS.clear();
    enabled = enable;
    inCrashProbe = false;
  }

  public static boolean enabled() {
    return enabled;
  }

  public static boolean inCrashProbe() {
    return inCrashProbe;
  }

  public static void enterCrashProbe() {
    inCrashProbe = true;
  }

  public static void exitCrashProbe() {
    inCrashProbe = false;
  }

  public static List<String> drain() {
    if (EVENTS.isEmpty()) {
      return new ArrayList<String>(0);
    }
    List<String> copy = new ArrayList<String>(EVENTS);
    EVENTS.clear();
    return copy;
  }

  public static void drawString(Graphics g, String text, int x, int y) {
    if (g != null) {
      g.drawString(text, x, y);
    }
    if (enabled) {
      EVENTS.add("awt drawstring " + x + " " + y + " " + cleanLine(text));
    }
  }

  public static void drawStringF(Graphics2D g, String text, float x, float y) {
    if (g != null) {
      g.drawString(text, x, y);
    }
    if (enabled) {
      EVENTS.add("awt drawstringf " + bits(x) + " " + bits(y) + " " + cleanLine(text));
    }
  }

  /** The host's clipboard, or the one a part holds in its place. */
  static java.awt.datatransfer.Clipboard clipboard;

  public static java.awt.datatransfer.Clipboard getSystemClipboard(java.awt.Toolkit toolkit) {
    return clipboard == null ? toolkit.getSystemClipboard() : clipboard;
  }

  public static String lwjglVersion() {
    return "headless";
  }

  public static void textArea(String text, int rows, int cols, int bars) {
    if (!enabled) {
      return;
    }
    if (text == null) {
      EVENTS.add("awt crash-line -");
      return;
    }
    String[] rawLines = text.split("\n", -1);
    for (int index = 0; index < rawLines.length; index++) {
      String line = rawLines[index].trim();
      if (line.isEmpty()) {
        continue;
      }
      EVENTS.add("awt crash-line " + sanitizeCrashLine(line));
    }
  }

  public static void recordMissingTexture(String path, int id) {
    if (!enabled) {
      return;
    }
    EVENTS.add("awt missing-tex " + safeToken(path) + " id=" + id);
  }

  static final class CrashProbe {
    static void record(UnexpectedThrowable error) {
      recordCrashPanel(new PanelCrashReport(error));
    }
  }

  public static void recordCrashPanel(Panel panel) {
    if (!enabled || panel == null) {
      return;
    }
    java.awt.Component[] parts = panel.getComponents();
    java.awt.image.BufferedImage canvas = new java.awt.image.BufferedImage(100, 100, 2);
    Graphics g = canvas.getGraphics();
    try {
      for (int index = 0; index < parts.length; index++) {
        if (parts[index] instanceof java.awt.Canvas) {
          parts[index].setSize(100, 100);
          parts[index].paint(g);
        }
      }
    } finally {
      g.dispose();
    }
    EVENTS.add("awt crash-panel widgets=" + parts.length);
  }

  private static String sanitizeCrashLine(String line) {
    if (line.startsWith("Generated ")) {
      return "Generated @" + ClientstepClock.millis();
    }
    if (line.startsWith("OS: ")) {
      return "OS: <normalized>";
    }
    if (line.startsWith("Java: ")) {
      return "Java: <normalized>";
    }
    if (line.startsWith("VM: ")) {
      return "VM: <normalized>";
    }
    if (line.startsWith("--- BEGIN ERROR REPORT ")) {
      return "--- BEGIN ERROR REPORT <hash> --------";
    }
    if (line.startsWith("--- END ERROR REPORT ")) {
      return "--- END ERROR REPORT <hash> ----------";
    }
    if (line.startsWith("at ")) {
      return "at <frame>";
    }
    return cleanLine(line);
  }

  private static String cleanLine(String text) {
    if (text == null || text.isEmpty()) {
      return "-";
    }
    return text.replace('\r', ' ').replace('\n', ' ').trim();
  }

  private static String safeToken(String text) {
    if (text == null || text.isEmpty()) {
      return "-";
    }
    return text.replace(' ', '_');
  }

  private static String bits(float value) {
    return Integer.toHexString(Float.floatToRawIntBits(value));
  }
}
