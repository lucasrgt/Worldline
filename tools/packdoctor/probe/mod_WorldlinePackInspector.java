import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * First-party Pack Doctor inspector for ModLoaderMP servers. It prints to the twin log, never the trace: the
 * JVM uptime at the first in-game tick, each tick's wall time, the used heap every 20 ticks, and once the
 * crafting and furnace tables (ids only).
 */
public final class mod_WorldlinePackInspector extends BaseModMp {
    private long last;
    private int ticks;

    public mod_WorldlinePackInspector() {
        ModLoader.SetInGameHook(this, true, false);
    }

    @Override
    public String Version() {
        return "1.0";
    }

    @Override
    public void OnTickInGame(net.minecraft.server.MinecraftServer server) {
        long now = System.nanoTime();
        ticks++;
        if (ticks == 1) {
            System.out.println("PACKDOCTOR boot-ms " + ManagementFactory.getRuntimeMXBean().getUptime());
            tables();
        } else {
            System.out.println("PACKDOCTOR tick " + ticks + " " + (now - last));
        }
        if (ticks % 20 == 0) {
            Runtime runtime = Runtime.getRuntime();
            System.out.println("PACKDOCTOR heap-mb " + (runtime.totalMemory() - runtime.freeMemory()) / 1048576);
        }
        last = System.nanoTime();
    }

    private static String stack(fy stack) {
        return stack == null ? "-" : stack.c + ":" + stack.a + ":" + stack.h();
    }

    private static String kind(fy stack) {
        return stack == null ? "-" : stack.c + ":" + stack.h();
    }

    private static void tables() {
        for (Object recipe : ey.a().b()) {
            List<String> inputs = new ArrayList<String>();
            String shape = "shapeless";
            try {
                for (Field field : recipe.getClass().getDeclaredFields()) {
                    field.setAccessible(true);
                    Object value = field.get(recipe);
                    if (value instanceof fy[]) {
                        for (fy item : (fy[]) value) inputs.add(kind(item));
                        shape = "shaped";
                    } else if (value instanceof List) {
                        for (Object item : (List<?>) value) inputs.add(kind((fy) item));
                    }
                }
                if (shape.equals("shaped")) {
                    Field width = recipe.getClass().getDeclaredField("b");
                    width.setAccessible(true);
                    shape = "shaped-" + width.getInt(recipe);
                } else {
                    Collections.sort(inputs);
                }
            } catch (ReflectiveOperationException error) {
                shape = "unread-" + recipe.getClass().getName();
            }
            System.out.println("PACKDOCTOR recipe " + shape + " " + String.join(",", inputs) + " "
                    + stack(((ck) recipe).b()));
        }
        for (Object entry : ((Map<?, ?>) de.a().b()).entrySet()) {
            Map.Entry<?, ?> pair = (Map.Entry<?, ?>) entry;
            System.out.println("PACKDOCTOR furnace " + pair.getKey() + " " + stack((fy) pair.getValue()));
        }
    }
}
