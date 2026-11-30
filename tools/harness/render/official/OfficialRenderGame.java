import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;

/** Untouched official Beta 1.7.3 client JAR implementation of {@link RenderGame}. */
final class OfficialRenderGame implements RenderGame {
  private static final Map<String, String> ROLES = Map.ofEntries(
      Map.entry("fd", "world"),
      Map.entry("sn", "entity"),
      Map.entry("e", "block"),
      Map.entry("tc", "block"),
      Map.entry("xq", "block"),
      Map.entry("gm", "item"),
      Map.entry("az", "tile"),
      Map.entry("qx", "explosion"),
      Map.entry("fu", "gui-main"));

  Minecraft mc;
  fd world;
  List<sn> tracked = List.of();

  @Override
  public Map<String, String> randomRoles() {
    return ROLES;
  }

  @Override
  public int entityId(Object entity) {
    return ((sn) entity).aD;
  }

  @Override
  public int blockId(Object block) {
    return ((uu) block).bn;
  }

  @Override
  public void boot(Path runDir, RenderScene scene) throws Exception {
    mc = new Minecraft(null, null, null, WIDTH, HEIGHT, false) {
      @Override
      public void a(mh crash) {
        throw new IllegalStateException("Minecraft crash: " + crash.a, crash.b);
      }
    };
    File dir = runDir.toFile();
    RenderReflect.set(mc, Minecraft.class, "Z", dir);
    RenderReflect.set(mc, Minecraft.class, "aa", new hi(new File(dir, "saves")));
    mc.k = new gr("Worldline", "");
    mc.z = new kv(mc, dir);
    applySettings(mc.z, scene);
    mc.D = new ik(mc, dir);
    mc.p = new ji(mc.D, mc.z);
    mc.q = new sj(mc.z, "/font/default.png", mc.p);
    hw.a(mc.p.a("/misc/watercolor.png"));
    ia.a(mc.p.a("/misc/grasscolor.png"));
    jh.a(mc.p.a("/misc/foliagecolor.png"));
    mc.t = new px(mc);
    th.a.f = new ra(mc);
    mc.I = OfficialRenderSupport.newStatWriter();
    mc.C = OfficialRenderSupport.newMouseHelper();
    mc.c = new os(mc);
    initGlState();
    RenderReflect.set(mc, Minecraft.class, "S", new cx());
    registerDynamicTextures();
    mc.g = new n(mc, mc.p);
    GL11.glViewport(0, 0, WIDTH, HEIGHT);
    mc.j = new dn(null, mc.p);
    mc.v = new uq(mc);
    mc.N = false;
  }

  @Override
  public void loadWorld(Path runDir, RenderScene scene) {
    world = OfficialRenderWorld.loadWorld(runDir, scene);
    mc.f = world;
  }

  @Override
  public void applyWorldEdits(RenderScene scene) {
    OfficialRenderWorld.applyEdits(world, scene);
  }

  @Override
  public void applyTimeAndWeather(RenderScene scene) {
    OfficialRenderWorld.applyTimeAndWeather(world, scene);
  }

  @Override
  public void setupPlayer(RenderScene scene) {
    OfficialRenderEntities.setupPlayer(mc, world, scene);
  }

  @Override
  public void spawnEntities(RenderScene scene) {
    tracked = OfficialRenderEntities.spawnAll(world, scene);
  }

  @Override
  public void openScreen(RenderScene scene) {
    switch (scene.screen) {
      case "none" -> mc.a((da) null);
      case "main-menu" -> mc.a(new fu());
      case "options" -> mc.a(new co(new fu(), mc.z));
      case "pause" -> mc.a(new oz());
      case "inventory" -> mc.a(new ue(mc.h));
      case "crafting" -> openCrafting(scene);
      case "furnace" -> openFurnace(scene);
      case "chest" -> openChest(scene);
      case "death" -> mc.a(new ch());
      default -> throw new IllegalArgumentException("unknown screen: " + scene.screen);
    }
  }

  @Override
  public void renderFrame(RenderScene scene) {
    prepareRender(scene);
    mc.t.b(scene.partialTicks);
  }

  @Override
  public void prepareRender(RenderScene scene) {
    if (world != null) {
      uu.L.a(scene.fancy);
      mc.g.a(world);
      mc.j.a(world);
      mc.g.a(mc.i, true);
      while (!mc.g.a(mc.i, false)) {
        // Drain every dirty WorldRenderer deterministically with no wall-clock cutoff.
      }
      for (int i = 0; i < scene.warmupTicks; i++) {
        mc.p.a();
        mc.t.a();
        mc.j.a();
        mc.g.d();
      }
      mc.t.a(scene.partialTicks, 0L);
      mc.t.a(scene.partialTicks, 0L);
    } else {
      mc.p.a();
    }
  }

  @Override
  public void applyEvent(RenderScene scene, RenderScene.EventOp event) {
    OfficialRenderEvents.apply(mc, world, tracked, event);
  }

  @Override
  public void advanceTick(RenderScene scene) {
    RenderClock.advanceTick();
    if (world == null) {
      mc.p.a();
      return;
    }
    mc.p.a();
    mc.t.a();
    mc.g.d();
    world.g();
    if (mc.h != null && mc.h.aa > 0) {
      mc.h.aa--;
    }
    world.a(false, false);
    world.l();
    mc.j.a();
    while (!mc.g.a(mc.i, false)) {
      // Rebuild any chunks dirtied during the tick deterministically.
    }
  }

  @Override
  public void renderPartial(float partialTicks) {
    mc.t.b(partialTicks);
  }

  @Override
  public void shutdown() {
    if (mc != null) {
      mc.J = false;
    }
  }

  private void openCrafting(RenderScene scene) {
    oo gui = new oo(mc.h.c, world, 0, 64, 0);
    mc.a(gui);
    it container = (it) gui.j;
    for (RenderScene.SlotItem item : scene.craftItems) {
      container.a.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    container.a(container.a);
  }

  private void openFurnace(RenderScene scene) {
    sk furnace = new sk();
    furnace.a = scene.furnaceBurn;
    furnace.b = scene.furnaceCurrentBurn;
    furnace.c = scene.furnaceCook;
    for (RenderScene.SlotItem item : scene.furnaceItems) {
      furnace.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    mc.a(new ov(mc.h.c, furnace));
  }

  private void openChest(RenderScene scene) {
    js chest = new js();
    for (RenderScene.SlotItem item : scene.chestItems) {
      chest.a(item.slot(), new iz(item.itemId(), item.count(), item.damage()));
    }
    mc.a(new hp(mc.h.c, chest));
  }

  private void registerDynamicTextures() throws Exception {
    mc.p.a((aw) RenderReflect.get(mc, Minecraft.class, "ae"));
    mc.p.a((aw) RenderReflect.get(mc, Minecraft.class, "ad"));
    mc.p.a(new hs());
    mc.p.a(new av(mc));
    mc.p.a(new ku(mc));
    mc.p.a(new oh());
    mc.p.a((aw) Class.forName("if").getConstructor().newInstance());
    mc.p.a(new sd(0));
    mc.p.a(new sd(1));
  }

  private static void applySettings(kv settings, RenderScene scene) {
    settings.a = 0.0F;
    settings.b = 0.0F;
    settings.e = scene.renderDistance;
    settings.I = scene.guiScale;
    settings.f = false;
    settings.g = false;
    settings.h = false;
    settings.i = 0;
    settings.j = scene.fancy;
    settings.k = scene.fancy;
    settings.y = 2;
    settings.z = scene.hideGui;
    settings.A = false;
    settings.B = false;
  }

  private static void initGlState() {
    GL11.glEnable(GL11.GL_TEXTURE_2D);
    GL11.glShadeModel(GL11.GL_SMOOTH);
    GL11.glClearDepth(1.0D);
    GL11.glEnable(GL11.GL_DEPTH_TEST);
    GL11.glDepthFunc(GL11.GL_LEQUAL);
    GL11.glEnable(GL11.GL_ALPHA_TEST);
    GL11.glAlphaFunc(GL11.GL_GREATER, 0.1F);
    GL11.glCullFace(GL11.GL_BACK);
    GL11.glMatrixMode(GL11.GL_PROJECTION);
    GL11.glLoadIdentity();
    GL11.glMatrixMode(GL11.GL_MODELVIEW);
  }
}
