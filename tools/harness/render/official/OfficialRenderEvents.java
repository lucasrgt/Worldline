import java.util.List;
import net.minecraft.client.Minecraft;

/** Executes deterministic {@code render-scene 2} gameplay events on the official client twin. */
final class OfficialRenderEvents {
  private static final int ITEM_SHEARS = 359;

  private OfficialRenderEvents() {
  }

  static void apply(Minecraft mc, fd world, List<sn> tracked, RenderScene.EventOp event) {
    String[] a = event.args();
    switch (event.action()) {
      case "walk" -> {
        sn entity = tracked.get(Integer.parseInt(a[0]));
        dh path = world.a(
            entity, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), 16.0F);
        if (path == null) {
          throw new IllegalStateException("no walk path for entity " + a[0]);
        }
        ((ii) entity).a(path);
      }
      case "walk-direct" -> {
        ii creature = (ii) tracked.get(Integer.parseInt(a[0]));
        d dst = new d(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        creature.a(new dh(new d[] {dst}));
      }
      case "target" -> {
        ii creature = (ii) tracked.get(Integer.parseInt(a[0]));
        creature.c(resolveTarget(mc, tracked, a[1]));
      }
      case "look-interest" -> {
        ls living = (ls) tracked.get(Integer.parseInt(a[0]));
        sn target = resolveTarget(mc, tracked, a[1]);
        int ticks = a.length > 2 ? Integer.parseInt(a[2]) : 40;
        RenderReflect.set(living, ls.class, "b", target);
        RenderReflect.setInt(living, ls.class, "aC", ticks);
      }
      case "hold-slot" -> mc.h.c.c = Integer.parseInt(a[0]);
      case "damage" -> {
        sn victim = tracked.get(Integer.parseInt(a[0]));
        int amount = Integer.parseInt(a[1]);
        sn attacker = a.length > 2 ? resolveTarget(mc, tracked, a[2]) : mc.h;
        victim.a(attacker, amount);
      }
      case "camera-hurt" -> {
        mc.h.aa = 10;
        mc.h.ab = 10;
        mc.h.ac = Float.parseFloat(a[0]);
      }
      case "heal" -> ((ls) tracked.get(Integer.parseInt(a[0]))).c(Integer.parseInt(a[1]));
      case "shear" -> {
        dl sheep = (dl) tracked.get(Integer.parseInt(a[0]));
        int slot = mc.h.c.c;
        iz prev = mc.h.c.a[slot];
        mc.h.c.a[slot] = new iz(ITEM_SHEARS, 1, 0);
        sheep.a(mc.h);
        mc.h.c.a[slot] = prev;
      }
      case "move-player" -> {
        xz other = (xz) tracked.get(Integer.parseInt(a[0]));
        other.a(
            Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
            Float.parseFloat(a[4]), 0.0F, Integer.parseInt(a[5]));
      }
      case "swing" -> ((gs) tracked.get(Integer.parseInt(a[0]))).J();
      case "slime-hop" -> {
        uw slime = (uw) tracked.get(Integer.parseInt(a[0]));
        int delay = a.length > 1 ? Integer.parseInt(a[1]) : 0;
        RenderReflect.setInt(slime, uw.class, "c", delay);
      }
      default -> throw new IllegalArgumentException("unknown event action: " + event.action());
    }
  }

  private static sn resolveTarget(Minecraft mc, List<sn> tracked, String spec) {
    if ("none".equals(spec)) {
      return null;
    }
    if ("camera".equals(spec)) {
      return mc.h;
    }
    return tracked.get(Integer.parseInt(spec));
  }
}
