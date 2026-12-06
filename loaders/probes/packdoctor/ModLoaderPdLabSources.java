package worldline.probe.pd.build;

import java.util.List;
import java.util.Map;
import worldline.probe.pd.build.ProbeJarBuilder.ProbeSpec;

/**
 * The optimization lab's demo pair for ModLoaderMP servers: two builds of one mod whose TileEntity needs a
 * 400,000-step mixing hash of its position, and every 20 ticks writes the hash's top bits, mixed with the world
 * time, into its block's metadata. The slow build recomputes the hash every tick; the fixed build computes it once
 * and keeps it. Same results, so the lab must report identical behaviour, a robust tick win, and the change in the
 * TileEntity phase.
 */
final class ModLoaderPdLabSources {
    private static final String ERA = "b1.7.3";
    static final int BLOCK_ID = 224;

    private ModLoaderPdLabSources() {
    }

    static List<ProbeSpec> specs() {
        return List.of(spec("slow", false), spec("fast", true));
    }

    private static ProbeSpec spec(String build, boolean cached) {
        return new ProbeSpec("worldline-probe-pd-mlmp-lab-te-" + build + "-server", ERA,
                "modloadermp", "server", "modloadermp", 8, sources(cached), Map.of(), null, 0, List.of(), List.of());
    }

    private static Map<String, String> sources(boolean cached) {
        String hash = cached ? ""
                + "        if (!ready) { cache = mix(e * 961L + f * 31L + g); ready = true; }\n"
                + "        return cache;\n"
                : ""
                + "        return mix(e * 961L + f * 31L + g);\n";
        String entity = ""
                + "public final class WorldlinePdLabEntity extends jh {\n"
                + "    static final int STEPS = 400000;\n"
                + "    private long cache;\n"
                + "    private boolean ready;\n"
                + "    public WorldlinePdLabEntity() {}\n"
                + "    static long mix(long seed) {\n"
                + "        long x = seed;\n"
                + "        for (int i = 0; i < STEPS; i++) {\n"
                + "            x = x * 6364136223846793005L + 1442695040888963407L;\n"
                + "            x ^= x >>> 29;\n"
                + "        }\n"
                + "        return x;\n"
                + "    }\n"
                + "    long positionHash() {\n"
                + hash
                + "    }\n"
                + "    @Override public void g_() {\n"
                + "        if (d == null) return;\n"
                + "        long time = d.m();\n"
                + "        long value = positionHash() ^ (time * 0x9E3779B97F4A7C15L);\n"
                + "        if (time % 20L == 0L) d.c(e, f, g, (int) (value >>> 60));\n"
                + "    }\n"
                + "}\n";
        String block = ""
                + "public final class WorldlinePdLabBlock extends lb {\n"
                + "    public WorldlinePdLabBlock(int id) {\n"
                + "        super(id, hj.e);\n"
                + "        c(1.5F);\n"
                + "        a(\"WorldlinePdLabBlock\");\n"
                + "    }\n"
                + "    @Override protected jh a_() { return new WorldlinePdLabEntity(); }\n"
                + "}\n";
        String mod = ""
                + "public final class mod_WorldlinePdLab extends BaseModMp {\n"
                + "    public static final String VERSION = \"" + (cached ? "1.1.0" : "1.0.0") + "\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + BLOCK_ID + ";\n"
                + "    public static WorldlinePdLabBlock block;\n"
                + "    public mod_WorldlinePdLab() {\n"
                + "        block = new WorldlinePdLabBlock(blockId);\n"
                + "        ModLoader.RegisterBlock(block);\n"
                + "        ModLoader.RegisterTileEntity(WorldlinePdLabEntity.class, \"WorldlinePdLabTE\");\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of("WorldlinePdLabEntity.java", entity, "WorldlinePdLabBlock.java", block,
                "mod_WorldlinePdLab.java", mod);
    }
}
