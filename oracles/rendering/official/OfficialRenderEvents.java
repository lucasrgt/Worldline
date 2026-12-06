import java.util.List;
import net.minecraft.client.Minecraft;

/** Executes deterministic {@code render-scene 2} gameplay events on the official client twin. */
final class OfficialRenderEvents {
  private static final int ITEM_SHEARS = 359;

  private OfficialRenderEvents() {
  }

  static void apply(Minecraft mc, fd world, List<sn> tracked, RenderScene.EventOp event)
      throws Exception {
    String[] a = event.args();
    switch (event.action()) {
      case "walk": {
        sn entity = tracked.get(Integer.parseInt(a[0]));
        dh path = world.a(
            entity, Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), 16.0F);
        if (path == null) {
          throw new IllegalStateException("no walk path for entity " + a[0]);
        }
        ((ii) entity).a(path);
        break;
      }
      case "walk-direct": {
        ii creature = (ii) tracked.get(Integer.parseInt(a[0]));
        d dst = new d(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
        creature.a(new dh(new d[] {dst}));
        break;
      }
      case "target": {
        ii creature = (ii) tracked.get(Integer.parseInt(a[0]));
        creature.c(resolveTarget(mc, tracked, a[1]));
        break;
      }
      case "look-interest": {
        ls living = (ls) tracked.get(Integer.parseInt(a[0]));
        sn target = resolveTarget(mc, tracked, a[1]);
        int ticks = a.length > 2 ? Integer.parseInt(a[2]) : 40;
        RenderReflect.set(living, ls.class, "b", target);
        RenderReflect.setInt(living, ls.class, "aC", ticks);
        break;
      }
      case "hold-slot":
        mc.h.c.c = Integer.parseInt(a[0]);
        break;
      case "damage": {
        sn victim = tracked.get(Integer.parseInt(a[0]));
        int amount = Integer.parseInt(a[1]);
        sn attacker = a.length > 2 ? resolveTarget(mc, tracked, a[2]) : mc.h;
        victim.a(attacker, amount);
        break;
      }
      case "camera-hurt":
        mc.h.aa = 10;
        mc.h.ab = 10;
        mc.h.ac = Float.parseFloat(a[0]);
        break;
      case "heal":
        ((ls) tracked.get(Integer.parseInt(a[0]))).c(Integer.parseInt(a[1]));
        break;
      case "shear": {
        dl sheep = (dl) tracked.get(Integer.parseInt(a[0]));
        int slot = mc.h.c.c;
        iz prev = mc.h.c.a[slot];
        mc.h.c.a[slot] = new iz(ITEM_SHEARS, 1, 0);
        sheep.a(mc.h);
        mc.h.c.a[slot] = prev;
        break;
      }
      case "move-player": {
        xz other = (xz) tracked.get(Integer.parseInt(a[0]));
        other.a(
            Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]),
            Float.parseFloat(a[4]), 0.0F, Integer.parseInt(a[5]));
        break;
      }
      case "swing":
        ((gs) tracked.get(Integer.parseInt(a[0]))).J();
        break;
      case "slime-hop": {
        uw slime = (uw) tracked.get(Integer.parseInt(a[0]));
        int delay = a.length > 1 ? Integer.parseInt(a[1]) : 0;
        RenderReflect.setInt(slime, uw.class, "c", delay);
        break;
      }
      case "local-skin": {
        xz other = (xz) tracked.get(Integer.parseInt(a[0]));
        String label = a.length > 1 ? a[1] : other.l;
        try (RenderLocalSkin skin = RenderLocalSkin.start()) {
          String url = skin.url(label);
          other.bA = url;
          other.bB = null;
          other.n = null;
          mc.p.a(url, new rr());
          RenderDeferred.drain();
          skin.awaitServed();
        }
        break;
      }
      case "release-skin": {
        xz other = (xz) tracked.get(Integer.parseInt(a[0]));
        if (other.bA != null) {
          mc.p.c(other.bA);
          other.bA = null;
        }
        break;
      }
      default:
        if (!RenderSceneEvents.apply(mc, world, tracked, event)) {
          throw new IllegalArgumentException("unknown event action: " + event.action());
        }
        break;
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
