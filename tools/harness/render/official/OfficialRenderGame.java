import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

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
  Path runDir;

  @Override
  public Map<String, String> randomRoles() {
    return ROLES;
  }

  @Override
  public Object client() {
    return mc;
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
    this.runDir = runDir;
    GLContext.setOcclusionQueriesEnabled(scene.advancedOpengl);
    if ("procedural".equals(scene.texturePack)
        || "procedural-available".equals(scene.texturePack)) {
      ProceduralTexturePack.install(runDir);
    }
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
    for (String msg : scene.chatMessages) {
      mc.v.a(msg);
    }
    if (!scene.recordMessage.isEmpty()) {
      mc.v.b(scene.recordMessage);
    }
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
    OfficialRenderScreens.open(mc, world, runDir, scene);
  }

  @Override
  public void renderFrame(RenderScene scene) {
    if (scene.achievementToast >= 0) { // queued achievementToastMs (default 1500) before the frame
      mc.u.a((ny) ep.e.get(scene.achievementToast));
      for (int tick = 0; tick < scene.achievementToastMs / 50; tick++) {
        RenderClock.advanceTick();
      }
    }
    prepareRender(scene);
    mc.t.b(scene.partialTicks);
    runLoopFrameEnd();
    if (scene.achievementToast >= 0) { // Minecraft.run draws the toast after the frame
      mc.u.a();
    }
  }

  @Override
  public void prepareRender(RenderScene scene) {
    runLoopFrameStart();
    if (world != null && mc.f == world) { // a GUI action may have closed the world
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
    runLoopFrameStart();
    mc.t.b(partialTicks);
    runLoopFrameEnd();
  }

  @Override
  public void shutdown() {
    if (mc != null) {
      mc.J = false;
    }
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
    settings.f = scene.viewBobbing;
    settings.g = scene.anaglyph;
    settings.h = scene.advancedOpengl;
    settings.i = scene.limitFramerate;
    settings.j = scene.fancy;
    settings.k = scene.effectiveAmbientOcclusion();
    settings.y = 2;
    settings.z = scene.hideGui;
    settings.A = scene.thirdPerson;
    settings.E = scene.smoothCamera;
    settings.B = false;
    if (!scene.lastServer.isEmpty()) {
      settings.C = scene.lastServer;
    }
    if ("procedural".equals(scene.texturePack)) {
      settings.l = ProceduralTexturePack.PACK_NAME;
    }
  }

  /** What Minecraft.run sets before every frame: the grass side overlay follows fancyGraphics. */
  private void runLoopFrameStart() {
    cv.a = mc.z.j;
    GL11.glEnable(GL11.GL_TEXTURE_2D);
  }

  /** Minecraft.run draws the F3 frame-time chart after the frame (tick time 0 on the clock). */
  private void runLoopFrameEnd() {
    if (mc.z.B) {
      try {
        java.lang.reflect.Method chart = Minecraft.class.getDeclaredMethod("a", long.class);
        chart.setAccessible(true);
        chart.invoke(mc, 0L);
      } catch (ReflectiveOperationException error) {
        throw new IllegalStateException("Minecraft.displayDebugInfo failed", error);
      }
    }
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
