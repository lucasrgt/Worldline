import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Mouse;

/** Opens every reachable Beta 1.7.3 {@code GuiScreen} subclass deterministically (official JAR). */
final class OfficialRenderScreens {
  private OfficialRenderScreens() {
  }

  static void open(Minecraft mc, fd world, Path runDir, RenderScene scene) {
    seedSaves(runDir, scene);
    switch (scene.screen) {
      case "none" -> mc.a((da) null);
      case "main-menu" -> mc.a(new fu());
      case "options" -> mc.a(new co(new fu(), mc.z));
      case "video-settings" -> mc.a(new nj(new co(null, mc.z), mc.z));
      case "controls" -> mc.a(new up(new co(null, mc.z), mc.z));
      case "texture-packs" -> mc.a(new ft(new fu()));
      case "select-world" -> mc.a(new rq(new fu()));
      case "create-world" -> mc.a(new fj(new fu()));
      case "rename-world" -> mc.a(new jk(new rq(new fu()), scene.renameFolder));
      case "delete-world" -> mc.a(new qt(
          new rq(new fu()),
          "Are you sure you want to delete this world?",
          "'Worldline Alpha' will be lost forever! (A long time!)", "Delete", "Cancel", 0));
      case "multiplayer" -> mc.a(new lq(new fu()));
      case "connecting" -> openConnecting(mc);
      case "connect-failed" -> mc.a(new ex(
          "connect.failed", "disconnect.genericReason", "Connection refused: no further info"));
      case "download-terrain" -> mc.a(new gg(null));
      case "conflict-warning" -> mc.a(new qh());
      case "error-oom" -> mc.a(new x());
      case "pause" -> mc.a(new oz());
      case "inventory" -> mc.a(new ue(mc.h));
      case "crafting" -> openCrafting(mc, world, scene);
      case "furnace" -> openFurnace(mc, scene);
      case "chest" -> openChest(mc, scene);
      case "dispenser" -> openDispenser(mc, scene);
      case "edit-sign" -> openEditSign(mc, world, scene);
      case "chat" -> openChat(mc, scene, false);
      case "sleep" -> openChat(mc, scene, true);
      case "achievements" -> openAchievements(mc);
      case "stats" -> openStats(mc, scene);
      case "death" -> mc.a(new ch());
      default -> throw new IllegalArgumentException("unknown screen: " + scene.screen);
    }
    applyMouse(mc, scene);
  }

  private static void applyMouse(Minecraft mc, RenderScene scene) {
    if (!scene.mouseSet) {
      return;
    }
    qq sr = new qq(mc.z, mc.d, mc.e);
    int sw = sr.a();
    int sh = sr.b();
    int rawX = (scene.mouseGuiX * mc.d + sw / 2) / sw;
    int rawY = ((sh - 1 - scene.mouseGuiY) * mc.e + sh / 2) / sh;
    Mouse.setCursorPosition(rawX, rawY);
  }

  private static void seedSaves(Path runDir, RenderScene scene) {
    if (scene.seedSaves.isEmpty()) {
      return;
    }
    File savesDir = new File(runDir.toFile(), "saves");
    for (RenderScene.SeedSaveOp op : scene.seedSaves) {
      mx handler = new mx(savesDir, op.folder(), false);
      ei info = new ei(scene.seed, op.title());
      info.d(op.version());
      info.b(op.size());
      handler.a(info);
      RenderReflect.setLong(info, ei.class, "f", op.lastPlayed());
      handler.a(info);
    }
  }

  private static void openConnecting(Minecraft mc) {
    vx gui = RenderReflect.allocate(vx.class);
    RenderReflect.set(gui, da.class, "e", new ArrayList<Object>());
    mc.a(gui);
  }

  private static void openCrafting(Minecraft mc, fd world, RenderScene scene) {
    oo gui = new oo(mc.h.c, world, 0, 64, 0);
    mc.a(gui);
    it container = (it) gui.j;
    for (RenderScene.SlotItem item : scene.craftItems) {
      container.a.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    container.a(container.a);
  }

  private static void openFurnace(Minecraft mc, RenderScene scene) {
    sk furnace = new sk();
    furnace.a = scene.furnaceBurn;
    furnace.b = scene.furnaceCurrentBurn;
    furnace.c = scene.furnaceCook;
    for (RenderScene.SlotItem item : scene.furnaceItems) {
      furnace.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    mc.a(new ov(mc.h.c, furnace));
  }

  private static void openChest(Minecraft mc, RenderScene scene) {
    js chest = new js();
    for (RenderScene.SlotItem item : scene.chestItems) {
      chest.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    mc.a(new hp(mc.h.c, chest));
  }

  private static void openDispenser(Minecraft mc, RenderScene scene) {
    az dispenser = new az();
    for (RenderScene.SlotItem item : scene.dispenserItems) {
      dispenser.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    mc.a(new gq(mc.h.c, dispenser));
  }

  private static void openEditSign(Minecraft mc, fd world, RenderScene scene) {
    world.a(0, 64, 0, 63, 0);
    yk sign = (yk) world.b(0, 64, 0);
    System.arraycopy(scene.editSignLines, 0, sign.a, 0, 4);
    mc.a(new yc(sign));
  }

  private static void openChat(Minecraft mc, RenderScene scene, boolean sleep) {
    gc gui = sleep ? new gh() : new gc();
    if (!scene.chatInput.isEmpty()) {
      RenderReflect.set(gui, gc.class, "a", scene.chatInput);
    }
    mc.a(gui);
  }

  private static void openAchievements(Minecraft mc) {
    mc.I.a(ep.f, 1);
    mc.I.a(ep.g, 1);
    mc.I.a(ep.h, 1);
    mc.a(new xm(mc.I));
  }

  private static void openStats(Minecraft mc, RenderScene scene) {
    mc.I.a(jl.f, 3);
    mc.I.a(jl.g, 1);
    mc.I.a(jl.l, 42500);
    mc.I.a(jl.u, 128);
    mc.I.a(jl.z, 14);
    mc.I.a(jl.C[1], 64);
    mc.I.a(jl.C[17], 24);
    if (jl.D != null && jl.D[278] != null) {
      mc.I.a(jl.D[278], 2);
    }
    if (jl.E != null && jl.E[50] != null) {
      mc.I.a(jl.E[50], 19);
    }
    dv gui = new dv(new oz(), mc.I);
    mc.a(gui);
    if ("blocks".equals(scene.statsTab)) {
      RenderReflect.set(gui, dv.class, "p", RenderReflect.get(gui, dv.class, "n"));
    } else if ("items".equals(scene.statsTab)) {
      RenderReflect.set(gui, dv.class, "p", RenderReflect.get(gui, dv.class, "m"));
    }
  }
}
