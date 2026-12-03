package net.minecraft.src;

/** The rendered frame of one 1.2.5 runGameLoop iteration, run after every tick. */
final class ClientstepFrame {
  private final net.minecraft.client.Minecraft mc;
  int entitiesRendered;
  int tileEntitiesCount;

  ClientstepFrame(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  /**
   * The frame part of Minecraft.runGameLoop: PlayerController.setPartialTime and the vanilla
   * EntityRenderer.updateCameraAndRender, which runs the lightmap update, the mouse look,
   * renderWorld (getMouseOver, ActiveRenderInfo, setCurrentChunkOver at the camera, the frustum,
   * clipRenderersByFrustum, the updateRenderers loop against the frame deadline, both
   * sortAndRender passes, sky, clouds, renderEntities with every entity and tile-entity renderer,
   * particles, the selection box, weather and the hand), the in-game overlay and the open screen's
   * drawScreen at the polled pointer. GL calls go to the stand-in. Partial ticks are 0: with
   * exactly 50 ms per frame the vanilla Timer's remainder stays 0. With {@code render none} the
   * frame is updateCameraAndRender with skipRenderWorld set, which runs only the lightmap update
   * and the mouse look.
   */
  void run(boolean frames) {
    float partial = 0F;
    if (!frames) {
      mc.skipRenderWorld = true;
      ClientstepLoaderHooks.onRenderTickStart(partial);
      mc.entityRenderer.updateCameraAndRender(partial);
      ClientstepLoaderHooks.onRenderTickEnd(partial);
      mc.skipRenderWorld = false;
      return;
    }
    if (mc.playerController != null) {
      mc.playerController.setPartialTime(partial);
    }
    ClientstepLoaderHooks.onRenderTickStart(partial);
    mc.entityRenderer.updateCameraAndRender(partial);
    ClientstepLoaderHooks.onRenderTickEnd(partial);
    entitiesRendered = (Integer) ClientstepReflect.get(mc.renderGlobal, RenderGlobal.class,
        "@f:net/minecraft/src/RenderGlobal:countEntitiesRendered");
    tileEntitiesCount = mc.renderGlobal.tileEntities.size();
  }
}
