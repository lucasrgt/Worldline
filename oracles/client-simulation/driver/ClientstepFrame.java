package net.minecraft.src;

import java.util.ArrayList;
import java.util.List;

/** The rendered frame, run after every tick in {@code render frames} scripts. */
final class ClientstepFrame {
  private final net.minecraft.client.Minecraft mc;
  private final List<Float> later = new ArrayList<>();

  ClientstepFrame(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  /**
   * The frame part of one Minecraft.run iteration: PlayerController.setPartialTime and the
   * vanilla EntityRenderer.updateCameraAndRender, which runs the mouse look, renderWorld
   * (getMouseOver, setCurrentChunkOver at the camera, the frustum, clipRenderersByFrustrum, the
   * updateRenderers loop against the frame deadline, both sortAndRender passes, renderEntities
   * with every entity and tile-entity renderer, particles, weather, clouds and the hand), the
   * in-game overlay and the open screen's drawScreen. GL calls go to the stand-in. Partial ticks
   * are 0: with exactly 50 ms per frame the vanilla Timer's remainder stays 0, and the frame
   * deadline (previous frame + 1/120 s at the default framerate limit) is always past, so
   * renderWorld makes one updateRenderers call.
   */
  void run() {
    draw(0F);
  }

  /** {@code frame PARTIAL}: one more frame before the next tick, as a faster display draws it. */
  void later(float partial) {
    ClientstepScript.require(partial >= 0F && partial < 1F, "a partial tick is 0 to 1");
    later.add(partial);
  }

  /** The extra frames the script asked for in this tick, in order. */
  void rest() {
    for (float partial : later)
      draw(partial);
    later.clear();
  }

  private void draw(float partial) {
    if (mc.playerController != null)
      mc.playerController.setPartialTime(partial);
    mc.entityRenderer.updateCameraAndRender(partial);
  }
}
