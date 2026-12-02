package net.minecraft.src;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;

/** Timestamp real input, completed swaps and local OpenAL output in the same monotonic clock. */
final class ClientstepClickLatency {
  private static final int CLICK = 6, LAST = 21;
  private final Path trace, wav = Path.of("mixed.wav");
  private final boolean click;
  private final List<String> frames = new ArrayList<>(), pcm = new ArrayList<>();
  private volatile boolean recording;
  private volatile IOException audioError;
  private Thread sampler;
  private long deadline;
  private String hash = "";

  ClientstepClickLatency(Path trace, boolean click) {
    this.trace = trace;
    this.click = click;
  }

  void poll(net.minecraft.client.Minecraft mc, ClientstepWindowInput input, ClientstepBoundaries.Sound sound,
      int frame) throws IOException {
    if (frame == 0) {
      pointAtOptions(mc, input);
      startSampler();
      deadline = System.nanoTime();
      return;
    }
    byte[] pixels = ClientstepWindowScene.pixels(mc);
    try {
      hash = java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(pixels));
    } catch (java.security.NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
    if (frame == CLICK) {
      long before = System.nanoTime();
      if (click) input.buttonAtPointer(0, true);
      frames.add("click " + before + " " + System.nanoTime());
    }
    if (frame == CLICK + 1 && click) input.buttonAtPointer(0, false);
    if (frame == LAST) {
      boolean options = mc.currentScreen instanceof GuiOptions;
      ClientstepScript.require(click ? options : mc.currentScreen instanceof GuiMainMenu, "unexpected final screen");
      frames.add("screen " + (options ? "options" : "title"));
      for (var entry : sound.events.entrySet()) frames.add("sound " + entry.getKey() + " " + entry.getValue());
      mc.sndManager.closeMinecraft();
      finishSampler();
      frames.addAll(pcm);
      Files.write(trace, frames, StandardCharsets.UTF_8);
      ClientstepWindowScene.proof();
      Runtime.getRuntime().halt(0);
    }
  }

  void swapped(int frame) {
    if (frame > 0) frames.add("swap " + frame + " " + System.nanoTime() + " " + hash);
  }

  void pace() {
    deadline += 50_000_000L;
    long remaining;
    while ((remaining = deadline - System.nanoTime()) > 0) LockSupport.parkNanos(remaining);
  }

  private static void pointAtOptions(net.minecraft.client.Minecraft mc, ClientstepWindowInput input) {
    GuiScreen screen = mc.currentScreen;
    for (Object item : screen.controlList) {
      GuiButton button = (GuiButton) item;
      if (button.id == 0) {
        int x = (button.xPosition + button.width / 2) * mc.displayWidth / screen.width;
        int y = mc.displayHeight - 1 - (button.yPosition + button.height / 2) * mc.displayHeight / screen.height;
        input.pointAt(x, y);
        return;
      }
    }
    throw new IllegalStateException("title screen has no options button");
  }

  private void startSampler() {
    recording = true;
    sampler = new Thread(() -> {
      try {
        while (recording) {
          long before = System.nanoTime();
          long bytes = Files.isRegularFile(wav) ? Files.size(wav) : 0;
          pcm.add("pcm " + before + " " + System.nanoTime() + " " + bytes);
          LockSupport.parkNanos(1_000_000L);
        }
      } catch (IOException error) {
        audioError = error;
      }
    }, "click-pcm-observer");
    sampler.setDaemon(true);
    sampler.start();
  }

  private void finishSampler() throws IOException {
    recording = false;
    try {
      sampler.join();
    } catch (InterruptedException error) {
      Thread.currentThread().interrupt();
      throw new IOException("PCM observer interrupted", error);
    }
    if (audioError != null) throw audioError;
    long before = System.nanoTime();
    long bytes = Files.size(wav);
    pcm.add("pcm " + before + " " + System.nanoTime() + " " + bytes);
  }
}
