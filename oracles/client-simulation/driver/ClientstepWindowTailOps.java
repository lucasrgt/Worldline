package net.minecraft.src;

import java.applet.AppletContext;
import java.applet.AppletStub;
import java.awt.BorderLayout;
import java.awt.Canvas;
import java.awt.Dimension;
import java.awt.EventQueue;
import java.awt.Frame;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.MalformedURLException;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.SocketAddress;
import java.net.URI;
import java.net.URL;
import java.util.Collections;
import java.util.List;
import net.minecraft.client.MinecraftApplet;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;

/**
 * Real-window startup, applet, crash-report, and shutdown tail probes for paths requiring a live
 * AWT toolkit and LWJGL display ({@code MinecraftApplet}, {@code PanelCrashReport},
 * {@code CanvasMojangLogo}, {@code Minecraft.run}, {@code shutdownMinecraftApplet}).
 */
final class ClientstepWindowTailOps {
  private ClientstepWindowTailOps() {
  }

  static String apply(net.minecraft.client.Minecraft mc, String[] op) {
    Object prevTheMc = ClientstepReflect.get(null, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:theMinecraft");
    Frame crashFrame = new Frame("Minecraft Crash");
    try {
      MinecraftImpl mcImpl = new MinecraftImpl(crashFrame, new Canvas(), null, 854, 480, false, crashFrame);
      UnexpectedThrowable ut = new UnexpectedThrowable("Worldline crash check", new RuntimeException("forced"));
      mcImpl.onMinecraftCrash(ut);
      CanvasMojangLogo logo = new CanvasMojangLogo();
      BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
      Graphics2D g = img.createGraphics();
      try {
        logo.paint(g);
      } finally {
        g.dispose();
      }
      int closedPort = closedLoopbackPort();
      MinecraftApplet applet = new MinecraftApplet();
      applet.setStub(new LocalStub(closedPort));
      applet.setSize(854, 480);
      applet.init();
      Object appletMc = ClientstepReflect.get(applet, MinecraftApplet.class,
          "@f:net/minecraft/client/MinecraftApplet:mc");
      applet.start();
      applet.stop();
      applet.destroy();
      applet.clearApplet();
      return "window-tail panel=1 applet=" + (appletMc != null ? 1 : 0);
    } finally {
      ClientstepReflect.set(null, net.minecraft.client.Minecraft.class,
          "@f:net/minecraft/client/Minecraft:theMinecraft", prevTheMc);
      crashFrame.dispose();
    }
  }

  static void finishAppletRun(net.minecraft.client.Minecraft mc) throws Exception {
    File runDir = (File) ClientstepReflect.get(mc, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:mcDataDir");
    mc.func_28002_e();
    Mouse.destroy();
    Keyboard.destroy();
    Display.destroy();

    ProxySelector prevProxy = ProxySelector.getDefault();
    final InetSocketAddress closedProxy = new InetSocketAddress("127.0.0.1", 9);
    ProxySelector.setDefault(new ProxySelector() {
      @Override
      public List<Proxy> select(URI uri) {
        return Collections.singletonList(new Proxy(Proxy.Type.HTTP, closedProxy));
      }

      @Override
      public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
      }
    });
    ClientstepReflect.set(null, net.minecraft.client.Minecraft.class,
        "@f:net/minecraft/client/Minecraft:minecraftDir", runDir);
    try {
      runAppletAndShutdown(runDir);
    } finally {
      ProxySelector.setDefault(prevProxy);
    }
  }

  private static void runAppletAndShutdown(File runDir) throws Exception {
    int closedPort = closedLoopbackPort();
    Frame frame = new Frame("Minecraft Applet");
    MinecraftApplet applet = new MinecraftApplet();
    applet.setPreferredSize(new Dimension(854, 480));
    applet.setSize(854, 480);
    applet.setStub(new LocalStub(closedPort));
    frame.setLayout(new BorderLayout());
    frame.add(applet, "Center");
    frame.pack();
    frame.setVisible(true);
    try {
      applet.init();
      net.minecraft.client.Minecraft mc2 = (net.minecraft.client.Minecraft) ClientstepReflect.get(
          applet, MinecraftApplet.class, "@f:net/minecraft/client/MinecraftApplet:mc");
      applet.startMainThread();
      awaitGuiReady(mc2);
      Thread dl = (Thread) ClientstepReflect.get(mc2, net.minecraft.client.Minecraft.class,
          "@f:net/minecraft/client/Minecraft:downloadResourcesThread");
      if (dl != null) {
        ((ThreadDownloadResources) dl).closeMinecraft();
        dl.join(3000L);
      }
      ClientstepReflect.set(mc2, net.minecraft.client.Minecraft.class,
          "@f:net/minecraft/client/Minecraft:hasCrashed", true);
      final UnexpectedThrowable ut = new UnexpectedThrowable(
          "Worldline applet crash", new RuntimeException("forced"));
      EventQueue.invokeAndWait(() -> mc2.onMinecraftCrash(ut));
      ClientstepReflect.set(mc2, net.minecraft.client.Minecraft.class,
          "@f:net/minecraft/client/Minecraft:running", false);
      applet.destroy();
      applet.clearApplet();
      ClientstepScript.require(runDir.isDirectory(), "runDir vanished");
      ClientstepWindowOwnStart.run();
    } finally {
      frame.dispose();
    }
  }

  static void awaitGuiReady(net.minecraft.client.Minecraft target) throws InterruptedException {
    for (int i = 0; i < 600; i++) {
      if (ClientstepReflect.get(target, net.minecraft.client.Minecraft.class,
          "@f:net/minecraft/client/Minecraft:ingameGUI") != null) {
        return;
      }
      java.util.concurrent.locks.LockSupport.parkNanos(25_000_000L);
      if (Thread.interrupted()) {
        throw new InterruptedException("interrupted while awaiting applet ingameGUI");
      }
    }
    throw new IllegalStateException("applet Minecraft did not finish startGame in 15s");
  }

  private static int closedLoopbackPort() {
    try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
      return socket.getLocalPort();
    } catch (IOException error) {
      throw new IllegalStateException("cannot pick closed loopback port", error);
    }
  }

  private static final class LocalStub implements AppletStub {
    private final int port;

    LocalStub(int port) {
      this.port = port;
    }

    @Override
    public boolean isActive() {
      return true;
    }

    @Override
    public URL getDocumentBase() {
      try {
        return new URL("http://127.0.0.1:" + port + "/");
      } catch (MalformedURLException error) {
        throw new IllegalStateException(error);
      }
    }

    @Override
    public URL getCodeBase() {
      return getDocumentBase();
    }

    @Override
    public String getParameter(String name) {
      if ("fullscreen".equals(name)) {
        return "false";
      }
      if ("username".equals(name)) {
        return "Worldline";
      }
      if ("sessionid".equals(name)) {
        return "-";
      }
      if ("server".equals(name)) {
        return "127.0.0.1";
      }
      if ("port".equals(name)) {
        return Integer.toString(port);
      }
      return null;
    }

    @Override
    public AppletContext getAppletContext() {
      return null;
    }

    @Override
    public void appletResize(int width, int height) {
    }
  }
}
