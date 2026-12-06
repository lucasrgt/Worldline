import java.nio.file.Path;
import java.util.Arrays;

/** Official-JAR world creation, chunk preloading, showcase edits, and weather/time setup. */
final class OfficialRenderWorld {
  private OfficialRenderWorld() {
  }

  static fd loadWorld(Path runDir, RenderScene scene) {
    int dim = "nether".equals(scene.worldMode) ? -1 : 0;
    fm save = new fm(runDir.toFile(), "world", false);
    xa provider = xa.a(dim);
    fd world = new fd(save, "world", provider, scene.seed);
    world.q = 2;
    world.a(false, false);
    world.x().a(0, 64, 0);
    if (world.w() instanceof kx) { // changeWorld:1304-1309 centres it on the player
      ((kx) world.w()).d((int) scene.camX >> 4, (int) scene.camZ >> 4);
    }
    int centerCx = (int) Math.floor(scene.camX) >> 4;
    int centerCz = (int) Math.floor(scene.camZ) >> 4;
    int halo = scene.preload + 1;
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        world.c(cx, cz);
        drainLighting(world);
      }
    }
    if ("flat".equals(scene.worldMode)) {
      flattenChunks(world, centerCx, centerCz, halo);
    }
    return world;
  }

  static void applyEdits(fd world, RenderScene scene) {
    for (RenderScene.FillOp op : scene.fills) {
      int minX = Math.min(op.x1(), op.x2());
      int maxX = Math.max(op.x1(), op.x2());
      int minY = Math.min(op.y1(), op.y2());
      int maxY = Math.max(op.y1(), op.y2());
      int minZ = Math.min(op.z1(), op.z2());
      int maxZ = Math.max(op.z1(), op.z2());
      for (int x = minX; x <= maxX; x++) {
        for (int z = minZ; z <= maxZ; z++) {
          for (int y = minY; y <= maxY; y++) {
            world.a(x, y, z, op.blockId(), op.meta());
          }
        }
      }
    }
    for (RenderScene.BlockOp op : scene.blocks) {
      world.a(op.x(), op.y(), op.z(), op.blockId(), op.meta());
    }
    for (RenderScene.SignOp op : scene.signs) {
      int id = op.wall() ? 68 : 63;
      world.a(op.x(), op.y(), op.z(), id, op.meta());
      yk sign = (yk) world.b(op.x(), op.y(), op.z());
      if (sign != null) {
        System.arraycopy(op.lines(), 0, sign.a, 0, 4);
      }
    }
    for (RenderScene.SpawnerOp op : scene.spawners) {
      world.a(op.x(), op.y(), op.z(), 52, 0);
      cy spawner = (cy) world.b(op.x(), op.y(), op.z());
      if (spawner != null) {
        spawner.a(op.mobId());
      }
    }
    drainLighting(world);
  }

  static void applyTimeAndWeather(fd world, RenderScene scene) {
    ei info = world.x();
    info.a(scene.time);
    boolean raining = "rain".equals(scene.weather) || "thunder".equals(scene.weather);
    boolean thundering = "thunder".equals(scene.weather);
    info.b(raining);
    info.f(raining ? 24000 : 120000);
    info.a(thundering);
    info.e(thundering ? 24000 : 120000);
    float rainVal = raining ? 1.0F : 0.0F;
    float thunderVal = thundering ? 1.0F : 0.0F;
    RenderReflect.setFloat(world, fd.class, "i", rainVal);
    RenderReflect.setFloat(world, fd.class, "j", rainVal);
    RenderReflect.setFloat(world, fd.class, "k", thunderVal);
    RenderReflect.setFloat(world, fd.class, "l", thunderVal);
    world.k();
    drainLighting(world);
  }

  private static void flattenChunks(fd world, int centerCx, int centerCz, int halo) {
    world.b.clear();
    world.c.clear();
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        lm chunk = world.c(cx, cz);
        Arrays.fill(chunk.b, (byte) 0);
        Arrays.fill(chunk.e.a, (byte) 0);
        Arrays.fill(chunk.f.a, (byte) 0);
        Arrays.fill(chunk.g.a, (byte) 0);
        chunk.l.clear();
        for (int s = 0; s < chunk.m.length; s++) {
          chunk.m[s].clear();
        }
        for (int lx = 0; lx < 16; lx++) {
          for (int lz = 0; lz < 16; lz++) {
            int col = (lx << 11) | (lz << 7);
            chunk.b[col] = 7;
            for (int y = 1; y <= 59; y++) {
              chunk.b[col + y] = 1;
            }
            for (int y = 60; y <= 62; y++) {
              chunk.b[col + y] = 3;
            }
            chunk.b[col + 63] = 2;
          }
        }
        chunk.n = true;
      }
    }
    for (int cx = centerCx - halo; cx <= centerCx + halo; cx++) {
      for (int cz = centerCz - halo; cz <= centerCz + halo; cz++) {
        world.c(cx, cz).c();
      }
    }
    drainLighting(world);
  }

  private static void drainLighting(fd world) {
    int limit = 200_000;
    while (world.j() && --limit > 0) {
      // Drain all queued sky/block lighting updates deterministically.
    }
  }
}
