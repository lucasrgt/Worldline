package net.minecraft.src;

import java.awt.MouseInfo;
import java.awt.Point;
import java.awt.Robot;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Script keyboard and mouse input for the real-window driver: every event is a real X input event
 * made through XTest (java.awt.Robot) on the private display, so the real LWJGL reads it from the
 * X server exactly as it reads a player's. Robot synchronises with the server after each event;
 * after the frame's Display.update, verify() fails the run unless every key and button state and
 * the grabbed mouse motion of this poll arrived. Pointer coordinates are LWJGL window pixels.
 */
final class ClientstepWindowInput implements ClientstepInputs.Sink {
  private static final String TOP = "QWERTYUIOP", HOME = "ASDFGHJKL", BOTTOM = "ZXCVBNM";
  private final net.minecraft.client.Minecraft mc;
  private final Robot robot;
  private final Map<Integer, Boolean> keys = new LinkedHashMap<>(), buttons = new LinkedHashMap<>();
  private int motionX, motionY, leftX, leftY;

  ClientstepWindowInput(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
    try {
      robot = new Robot();
    } catch (java.awt.AWTException error) {
      throw new IllegalStateException("XTest is unavailable on the private display", error);
    }
    robot.setAutoDelay(0);
    robot.setAutoWaitForIdle(false);
  }

  /** Waits until the window has the keyboard focus, which the vanilla grab and isActive need. */
  void focus() {
    mc.mcCanvas.requestFocus();
    long deadline = System.nanoTime() + 10000000000L;
    while (!Display.isActive()) {
      ClientstepScript.require(System.nanoTime() < deadline, "the window never became active");
      pump();
      sleep();
    }
  }

  void beforePoll() {
    keys.clear();
    buttons.clear();
    motionX = motionY = 0;
    leftX = field("dx");
    leftY = field("dy");
  }

  /** After Display.update: the polled state must be what this poll's events left. */
  void verify() {
    for (Map.Entry<Integer, Boolean> key : keys.entrySet())
      ClientstepScript.require(Keyboard.isKeyDown(key.getKey()) == key.getValue(),
          "key " + key.getKey() + " did not reach the poll");
    for (Map.Entry<Integer, Boolean> button : buttons.entrySet())
      ClientstepScript.require(Mouse.isButtonDown(button.getKey()) == button.getValue(),
          "mouse button " + button.getKey() + " did not reach the poll");
    if (grabbed() && (motionX != 0 || motionY != 0))
      ClientstepScript.require(field("dx") == leftX + motionX && field("dy") == leftY + motionY,
          "mouse motion " + motionX + "," + motionY + " polled as " + (field("dx") - leftX) + ","
              + (field("dy") - leftY));
  }

  public void key(int key, boolean pressed) {
    int code = awt(key);
    if (pressed)
      robot.keyPress(code);
    else
      robot.keyRelease(code);
    keys.put(key, pressed);
  }

  public void button(int button, boolean pressed, int x, int y) {
    if (!grabbed())
      point(x, y);
    buttonAtPointer(button, pressed);
  }

  void buttonAtPointer(int button, boolean pressed) {
    int mask = button == 0 ? InputEvent.BUTTON1_DOWN_MASK : button == 1 ? InputEvent.BUTTON3_DOWN_MASK
        : InputEvent.BUTTON2_DOWN_MASK;
    ClientstepScript.require(button >= 0 && button <= 2, "mouse button is 0, 1 or 2");
    if (pressed)
      robot.mousePress(mask);
    else
      robot.mouseRelease(mask);
    buttons.put(button, pressed);
  }

  public void wheel(int amount, int x, int y) {
    ClientstepScript.require(amount != 0 && amount % 120 == 0, "a real wheel moves in steps of 120");
    if (!grabbed())
      point(x, y);
    robot.mouseWheel(-amount / 120); // X button 4 (Robot -1) is LWJGL +120
  }

  /**
   * Mouse motion (LWJGL axes, y up). Grabbed, LWJGL counts each motion event's distance and warps
   * the pointer back to the centre once it nears the window edge, so the motion goes out in steps
   * that stay inside the window, each pumped before the next. Ungrabbed (a screen is open), the
   * pointer moves until the window edge stops it.
   */
  public void move(int dx, int dy) {
    int restX = dx, restY = dy;
    while (restX != 0 || restY != 0) {
      Point at = MouseInfo.getPointerInfo().getLocation(), origin = mc.mcCanvas.getLocationOnScreen();
      int x = at.x - origin.x, y = at.y - origin.y;
      int stepX = Math.max(-x, Math.min(mc.displayWidth - 1 - x, restX));
      int stepY = Math.max(-(mc.displayHeight - 1 - y), Math.min(y, restY));
      if (stepX == 0 && stepY == 0) {
        if (!grabbed())
          break; // an ungrabbed pointer stops at the window edge, as a player's does
        pump();
        continue;
      }
      robot.mouseMove(at.x + stepX, at.y - stepY);
      pump();
      restX -= stepX;
      restY -= stepY;
    }
    motionX += dx;
    motionY += dy;
  }

  /** Moves the pointer to LWJGL window pixel (x, y), whose origin is the bottom left. */
  void pointAt(int x, int y) {
    point(x, y);
  }

  private void point(int x, int y) {
    Point origin = mc.mcCanvas.getLocationOnScreen();
    robot.mouseMove(origin.x + x, origin.y + mc.displayHeight - 1 - y);
    pump();
  }

  private static int awt(int key) {
    if (key == 1)
      return KeyEvent.VK_ESCAPE;
    if (key >= 2 && key <= 10)
      return KeyEvent.VK_1 + key - 2;
    if (key == 11)
      return KeyEvent.VK_0;
    if (key >= 16 && key < 16 + TOP.length())
      return TOP.charAt(key - 16);
    if (key >= 30 && key < 30 + HOME.length())
      return HOME.charAt(key - 30);
    if (key >= 44 && key < 44 + BOTTOM.length())
      return BOTTOM.charAt(key - 44);
    if (key >= 59 && key <= 68)
      return KeyEvent.VK_F1 + key - 59;
    switch (key) {
      case 14: return KeyEvent.VK_BACK_SPACE;
      case 15: return KeyEvent.VK_TAB;
      case 28: return KeyEvent.VK_ENTER;
      case 29: return KeyEvent.VK_CONTROL;
      case 42: case 54: return KeyEvent.VK_SHIFT;
      case 57: return KeyEvent.VK_SPACE;
      case 87: return KeyEvent.VK_F11;
      case 88: return KeyEvent.VK_F12;
      default: throw new IllegalArgumentException("no XTest key for LWJGL key " + key);
    }
  }

  /** Display.processMessages: hands pending X events to LWJGL's buffers; the game sees them only at the poll. */
  private static void pump() {
    try {
      Method method = Display.class.getMethod("processMessages");
      method.invoke(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Display.processMessages is unreachable", error);
    }
  }

  private static boolean grabbed() {
    try {
      return (Boolean) Mouse.class.getMethod("isGrabbed").invoke(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Mouse.isGrabbed is unreachable", error);
    }
  }

  /** LWJGL's polled, not yet consumed motion (Mouse.dx and dy). */
  private static int field(String name) {
    try {
      Field field = Mouse.class.getDeclaredField(name);
      field.setAccessible(true);
      return field.getInt(null);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("Mouse." + name + " is unreadable", error);
    }
  }

  /** 10 ms; the driver classes live in the game's class loader, without the harness BoundedSleep. */
  private static void sleep() {
    java.util.concurrent.locks.LockSupport.parkNanos(10000000L);
  }
}
