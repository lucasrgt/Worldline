package net.minecraft.src;

import java.lang.reflect.Method;
import java.util.Arrays;

/**
 * Deterministic 1.2.5 rendered-frame pass for {@code render frames} scripts. Runs the chunk
 * renderer update path plus the mod-used 1.2.5 client render hooks (ActiveRenderInfo,
 * RenderManager, TileEntityRenderer/TESR, EffectRenderer, and open GuiContainer/GuiScreen draw).
 */
final class ClientstepFrame {
  private final net.minecraft.client.Minecraft mc;
  private long lastFrame;
  int entitiesRendered;
  int tileEntitiesCount;

  ClientstepFrame(net.minecraft.client.Minecraft mc) {
    this.mc = mc;
  }

  void run(boolean modHooks, int pointerX, int pointerY) {
    float partial = 0F;
    if (mc.renderViewEntity == null) {
      mc.renderViewEntity = mc.thePlayer;
    }
    mc.entityRenderer.getMouseOver(partial);
    EntityLiving view = mc.renderViewEntity;
    double x = view.lastTickPosX + (view.posX - view.lastTickPosX) * (double) partial;
    double y = view.lastTickPosY + (view.posY - view.lastTickPosY) * (double) partial;
    double z = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * (double) partial;
    invokeVoid(EntityRenderer.class, mc.entityRenderer,
        "@m:net/minecraft/src/EntityRenderer:updateLightmap:()V", new Class<?>[0], new Object[0]);
    invokeVoid(EntityRenderer.class, mc.entityRenderer,
        "@m:net/minecraft/src/EntityRenderer:setupCameraTransform:(FI)V",
        new Class<?>[] {float.class, int.class},
        new Object[] {Float.valueOf(partial), Integer.valueOf(0)});
    ActiveRenderInfo.updateRenderInfo(mc.thePlayer, false);
    ClippingHelperImpl.getInstance();
    Frustrum frustum = new Frustrum();
    frustum.setPosition(x, y, z);
    mc.renderGlobal.clipRenderersByFrustum(frustum, partial);
    long deadline = lastFrame + 1000000000L / 120L;
    while (!mc.renderGlobal.updateRenderers(view, false)) {
      long remaining = deadline - ClientstepClock.nanos();
      if (remaining < 0L || remaining > 1000000000L) {
        break;
      }
    }
    mc.renderGlobal.sortAndRender(view, 0, (double) partial);
    mc.renderGlobal.sortAndRender(view, 1, (double) partial);
    if (modHooks) {
      mc.renderGlobal.renderSky(partial);
      mc.renderGlobal.renderClouds(partial);
      RenderHelper.enableStandardItemLighting();
      mc.renderGlobal.renderEntities(view.getPosition(partial), frustum, partial);
      entitiesRendered = ((Integer) ClientstepReflect.get(mc.renderGlobal, RenderGlobal.class,
          "@f:net/minecraft/src/RenderGlobal:countEntitiesRendered")).intValue();
      tileEntitiesCount = mc.renderGlobal.tileEntities.size();
      mc.entityRenderer.enableLightmap((double) partial);
      mc.effectRenderer.func_1187_b(view, partial);
      RenderHelper.disableStandardItemLighting();
      mc.effectRenderer.renderParticles(view, partial);
      mc.entityRenderer.disableLightmap((double) partial);
      if (mc.objectMouseOver != null) {
        mc.renderGlobal.drawBlockBreaking(mc.thePlayer, mc.objectMouseOver, 0,
            mc.thePlayer.inventory.getCurrentItem(), partial);
        mc.renderGlobal.drawSelectionBox(mc.thePlayer, mc.objectMouseOver, 0,
            mc.thePlayer.inventory.getCurrentItem(), partial);
      }
      invokeVoid(EntityRenderer.class, mc.entityRenderer,
          "@m:net/minecraft/src/EntityRenderer:renderHand:(FI)V",
          new Class<?>[] {float.class, int.class},
          new Object[] {Float.valueOf(partial), Integer.valueOf(0)});
      mc.entityRenderer.setupOverlayRendering();
      mc.ingameGUI.renderGameOverlay(partial, mc.currentScreen != null, pointerX, pointerY);
      if (mc.currentScreen != null) {
        mc.currentScreen.drawScreen(pointerX, pointerY, partial);
      }
    }
    lastFrame = ClientstepClock.nanos();
  }

  private static void invokeVoid(Class<?> owner, Object target, String marker,
      Class<?>[] paramTypes, Object[] args) {
    String name = marker.substring(marker.indexOf(':', 3) + 1, marker.lastIndexOf(':'));
    try {
      for (Method method : owner.getDeclaredMethods()) {
        if (method.getName().equals(name)
            && Arrays.equals(method.getParameterTypes(), paramTypes)
            && method.getReturnType() == void.class) {
          method.setAccessible(true);
          method.invoke(target, args);
          return;
        }
      }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot call " + marker, error);
    }
    throw new IllegalStateException("method not found: " + marker);
  }
}
