package net.minecraft.src;

/** The chunk-relevant part of a rendered frame, run after every tick in {@code render frames} scripts. */
final class ClientstepFrame {
  private final net.minecraft.client.Minecraft mc;
  private long lastFrame; // EntityRenderer.field_28133_I: end of the previous frame (0 at start)

  ClientstepFrame(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  /**
   * The chunk-relevant part of one rendered frame, in EntityRenderer.renderWorld order, run once
   * after every tick: getMouseOver, setupCameraTransform (camera matrices in the GL stand-in),
   * the frustum, clipRenderersByFrustrum, the updateRenderers loop against the frame deadline
   * EntityRenderer.updateCameraAndRender passes (previous frame + 1/120 s at the default
   * framerate limit; with a 50 ms virtual frame it is always past, so one call), then
   * sortAndRender for both passes (renderer repositioning, distance sort, display lists).
   * Partial ticks are 0: with exactly 50 ms per frame the vanilla Timer's remainder stays 0.
   * Entity, particle, sky, cloud, weather and GUI drawing are not run; none of them loads chunks.
   */
  void run(boolean feel) {
    float partial = 0F;
    if (mc.renderViewEntity == null)
      mc.renderViewEntity = mc.thePlayer;
    mc.entityRenderer.getMouseOver(partial);
    EntityLiving view = mc.renderViewEntity;
    double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * (double) partial;
    double y = view.lastTickPosY + (view.posY - view.lastTickPosY) * (double) partial;
    double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * (double) partial;
    invoke(EntityRenderer.class, mc.entityRenderer,
        "@m:net/minecraft/src/EntityRenderer:setupCameraTransform:(FI)V", partial, 0);
    ClippingHelperImpl.getInstance();
    Frustrum frustum = new Frustrum();
    frustum.setPosition(x, y, z);
    mc.renderGlobal.clipRenderersByFrustrum(frustum, partial);
    long deadline = lastFrame + 1000000000L / 120L;
    while (!mc.renderGlobal.updateRenderers(view, false)) {
      long remaining = deadline - ClientstepClock.nanos();
      if (remaining < 0L || remaining > 1000000000L)
        break;
    }
    mc.renderGlobal.sortAndRender(view, 0, (double) partial);
    mc.renderGlobal.sortAndRender(view, 1, (double) partial);
    if (feel) {
      RenderManager.instance.cacheActiveRenderInfo(mc.theWorld, mc.renderEngine, mc.fontRenderer,
          view, mc.gameSettings, partial);
      mc.effectRenderer.func_1187_b(view, partial);
      mc.effectRenderer.renderParticles(view, partial);
      mc.entityRenderer.renderRainSnow(partial);
      invoke(EntityRenderer.class, mc.entityRenderer,
          "@m:net/minecraft/src/EntityRenderer:func_4135_b:(FI)V", partial, 0);
      mc.ingameGUI.renderGameOverlay(partial, mc.currentScreen != null, 0, 0);
      mc.guiAchievement.updateAchievementWindow();
    }
    lastFrame = ClientstepClock.nanos();
  }

  /** Calls a private (float, int) void method named by an @m marker. */
  private static void invoke(Class<?> owner, Object target, String marker, Object... arguments) {
    String name = marker.substring(marker.indexOf(':', 3) + 1, marker.lastIndexOf(':'));
    try {
      for (java.lang.reflect.Method method : owner.getDeclaredMethods())
        if (method.getName().equals(name) && java.util.Arrays.equals(method.getParameterTypes(),
            new Class<?>[] {float.class, int.class}) && method.getReturnType() == void.class) {
          method.setAccessible(true);
          method.invoke(target, arguments);
          return;
        }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot call " + marker, error);
    }
    throw new IllegalStateException("method not found: " + marker);
  }
}
