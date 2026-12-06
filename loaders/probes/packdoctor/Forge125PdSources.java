package worldline.probe.pd.build;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.probe.pd.build.ProbeJarBuilder.ProbeSpec;

/**
 * Generates first-party Minecraft 1.2.5 Forge/FML probe mods covering all Pack Doctor problem
 * classes for Forge 1.2.5, including duplicate classes, base edits, mcmod.info dependencies, and
 * client/server registry mismatches.
 */
final class Forge125PdSources {
    private static final String ERA = "1.2.5";
    private static final String LOADER = "forge-1.2.5";
    private static final String FAMILY = "forge125";
    private static final String PREFIX = "worldline-probe-pd-forge125-";

    private Forge125PdSources() {
    }

    static List<ProbeSpec> specs() {
        List<ProbeSpec> out = new ArrayList<>();

        // 1. Block and Item ID collisions
        out.add(f125Server(PREFIX + "collision-a-server", "WorldlinePdF125CollA",
                collSources("CollA", 211, 12110), null, 0, List.of()));
        out.add(f125Server(PREFIX + "collision-b-server", "WorldlinePdF125CollB",
                collSources("CollB", 211, 0), null, 0, List.of()));
        out.add(f125Server(PREFIX + "collision-item-b-server", "WorldlinePdF125CollItemB",
                collSources("CollItemB", 0, 12110), null, 0, List.of()));

        // 2. Two jar-mods replacing the same base class (fn = BlockStone) + duplicate class overlap
        out.add(f125Server(PREFIX + "jarmod-base-a-server", "WorldlinePdF125JarBaseA",
                simpleSources("JarBaseA", "1.0.0", List.of(), ""), "fn", 3001, List.of()));
        out.add(f125Server(PREFIX + "jarmod-base-b-server", "WorldlinePdF125JarBaseB",
                simpleSources("JarBaseB", "1.0.0", List.of(), ""), "fn", 3002, List.of()));
        out.add(f125Server(PREFIX + "dupclass-a-server", "WorldlinePdF125DupA",
                dupClassSources("DupA"), null, 0, List.of()));
        out.add(f125Server(PREFIX + "dupclass-b-server", "WorldlinePdF125DupB",
                dupClassSources("DupB"), null, 0, List.of()));

        // 4. Missing dependency (mcmod.info + FML getPriorities + ModLoader.isModLoaded)
        out.add(f125Server(PREFIX + "missing-dep-server", "WorldlinePdF125MissingDep",
                missingDepSources(), null, 0, List.of("WorldlinePdF125MissingCore")));

        // 5. Wrong load order (ADep precedes ZCore alphabetically when getPriorities is omitted)
        out.add(f125Server(PREFIX + "order-core-server", "WorldlinePdF125OrderZCore",
                orderCoreSources(), null, 0, List.of()));
        out.add(f125Server(PREFIX + "order-dep-server", "WorldlinePdF125OrderADep",
                orderDepSources(), null, 0, List.of("WorldlinePdF125OrderZCore"),
                List.of("mod_WorldlinePdF125OrderZCore.class", "WorldlinePdF125OrderZCoreBlock.class")));

        // 6. Mod needing Java 17 on Java 8 pack (classfile major 61)
        out.add(f125Spec(PREFIX + "java17-server", "server", "WorldlinePdF125Java17", 17,
                simpleSources("Java17", "1.0.0", List.of(), ""), null, 0, List.of(), List.of()));

        // 7. Recipe conflict
        out.add(f125Server(PREFIX + "recipe-a-server", "WorldlinePdF125RecipeA",
                recipeSources("RecipeA", 12120), null, 0, List.of()));
        out.add(f125Server(PREFIX + "recipe-b-server", "WorldlinePdF125RecipeB",
                recipeSources("RecipeB", 12121), null, 0, List.of()));

        // 8. TileEntity that fails to save
        out.add(f125Server(PREFIX + "bad-tile-server", "WorldlinePdF125BadTile",
                badTileSources(215), null, 0, List.of()));

        // 9. Mod that is slow per tick
        out.add(f125Server(PREFIX + "slow-tick-server", "WorldlinePdF125SlowTick",
                slowTickSources(), null, 0, List.of()));

        // 10. Mod that changes worldgen
        out.add(f125Server(PREFIX + "worldgen-server", "WorldlinePdF125Worldgen",
                worldgenSources(217), null, 0, List.of()));

        // 11. Client and server registry mismatch
        out.add(f125Server(PREFIX + "mismatch-server", "WorldlinePdF125Mismatch",
                collSources("Mismatch", 218, 12180), null, 0, List.of()));
        out.add(f125ClientMismatch());

        // 12. Two versions of one mod whose IDs move (for world healing)
        out.add(f125Server(PREFIX + "shift-v1-server", "WorldlinePdF125Shift",
                shiftSources("1.0.0", 220, 12200), null, 0, List.of(), List.of(), "1.0.0"));
        out.add(f125Server(PREFIX + "shift-v2-server", "WorldlinePdF125Shift",
                shiftSources("2.0.0", 230, 12300), null, 0, List.of(), List.of(), "2.0.0"));

        return out;
    }

    private static ProbeSpec f125Server(
            String id,
            String modId,
            Map<String, String> sources,
            String baseOverride,
            int baseTag,
            List<String> deps) {
        return f125Server(id, modId, sources, baseOverride, baseTag, deps, List.of(), "1.0.0");
    }

    private static ProbeSpec f125Server(
            String id,
            String modId,
            Map<String, String> sources,
            String baseOverride,
            int baseTag,
            List<String> deps,
            List<String> dropClasses) {
        return f125Server(id, modId, sources, baseOverride, baseTag, deps, dropClasses, "1.0.0");
    }

    private static ProbeSpec f125Server(
            String id,
            String modId,
            Map<String, String> sources,
            String baseOverride,
            int baseTag,
            List<String> deps,
            List<String> dropClasses,
            String version) {
        return new ProbeSpec(
                id, ERA, LOADER, "server", FAMILY, 8,
                sources, Map.of("mcmod.info", mcmodInfo(modId, version, deps)),
                baseOverride, baseTag, List.of(), dropClasses);
    }

    private static ProbeSpec f125Spec(
            String id,
            String side,
            String modId,
            int javaRelease,
            Map<String, String> sources,
            String baseOverride,
            int baseTag,
            List<String> deps,
            List<String> dropClasses) {
        return new ProbeSpec(
                id, ERA, LOADER, side, FAMILY, javaRelease,
                sources, Map.of("mcmod.info", mcmodInfo(modId, "1.0.0", deps)),
                baseOverride, baseTag, List.of(), dropClasses);
    }

    private static byte[] mcmodInfo(String modId, String version, List<String> deps) {
        StringBuilder depJson = new StringBuilder("[");
        for (int i = 0; i < deps.size(); i++) {
            if (i > 0) {
                depJson.append(", ");
            }
            depJson.append("\"").append(deps.get(i)).append("\"");
        }
        depJson.append("]");
        String json = "[\n  {\n"
                + "    \"modid\": \"" + modId + "\",\n"
                + "    \"name\": \"Worldline PD Probe (" + modId + ")\",\n"
                + "    \"version\": \"" + version + "\",\n"
                + "    \"mcversion\": \"1.2.5\",\n"
                + "    \"authors\": [\"Worldline\"],\n"
                + "    \"dependencies\": " + depJson + "\n"
                + "  }\n]\n";
        return json.getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, String> simpleSources(
            String suffix, String version, List<String> deps, String extra) {
        String modClass = "mod_WorldlinePdF125" + suffix;
        String src = ""
                + "public final class " + modClass + " extends BaseMod {\n"
                + "    public static final String VERSION = \"" + version + "\";\n"
                + "    public " + modClass + "() {}\n"
                + "    @Override public void load() {}\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + extra
                + "}\n";
        return Map.of(modClass + ".java", src);
    }

    private static Map<String, String> collSources(String suffix, int blockId, int itemId) {
        Map<String, String> files = new LinkedHashMap<>();
        String modClass = "mod_WorldlinePdF125" + suffix;
        String blockClass = "WorldlinePdF125" + suffix + "Block";
        String itemClass = "WorldlinePdF125" + suffix + "Item";
        StringBuilder fields = new StringBuilder();
        StringBuilder loadBody = new StringBuilder();
        if (blockId > 0) {
            fields.append("    @MLProp(name = \"blockId\", min = 1, max = 255)\n");
            fields.append("    public static int blockId = ").append(blockId).append(";\n");
            fields.append("    public static ").append(blockClass).append(" block;\n");
            loadBody.append("        block = new ").append(blockClass).append("(blockId);\n");
            loadBody.append("        ModLoader.registerBlock(block);\n");
            files.put(blockClass + ".java", ""
                    + "public final class " + blockClass + " extends vz {\n"
                    + "    public " + blockClass + "(int id) {\n"
                    + "        super(id, na.e);\n"
                    + "        a(\"" + blockClass + "\");\n"
                    + "    }\n"
                    + "}\n");
        }
        if (itemId > 0) {
            fields.append("    @MLProp(name = \"itemId\", min = 256, max = 31999)\n");
            fields.append("    public static int itemId = ").append(itemId).append(";\n");
            fields.append("    public static ").append(itemClass).append(" item;\n");
            loadBody.append("        item = new ").append(itemClass).append("(itemId);\n");
            files.put(itemClass + ".java", ""
                    + "public final class " + itemClass + " extends id {\n"
                    + "    public " + itemClass + "(int id) {\n"
                    + "        super(id);\n"
                    + "        a(\"" + itemClass + "\");\n"
                    + "    }\n"
                    + "}\n");
        }
        files.put(modClass + ".java", ""
                + "public final class " + modClass + " extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + fields
                + "    public " + modClass + "() {}\n"
                + "    @Override public void load() {\n"
                + loadBody
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n");
        return files;
    }

    private static ProbeSpec f125ClientMismatch() {
        Map<String, String> files = new LinkedHashMap<>();
        files.put("BaseMod.java", ""
                + "public abstract class BaseMod {\n"
                + "    public BaseMod() {}\n"
                + "    public abstract void load();\n"
                + "    public abstract String getVersion();\n"
                + "}\n");
        files.put("MLProp.java", ""
                + "import java.lang.annotation.Retention;\n"
                + "import java.lang.annotation.RetentionPolicy;\n"
                + "@Retention(RetentionPolicy.RUNTIME)\n"
                + "public @interface MLProp {\n"
                + "    String name() default \"\";\n"
                + "    double min() default Double.NEGATIVE_INFINITY;\n"
                + "    double max() default Double.POSITIVE_INFINITY;\n"
                + "}\n");
        files.put("ModLoader.java", ""
                + "public final class ModLoader {\n"
                + "    private ModLoader() {}\n"
                + "    public static void registerBlock(pb b) {}\n"
                + "}\n");
        files.put("WorldlinePdF125MismatchBlock.java", ""
                + "public final class WorldlinePdF125MismatchBlock extends pb {\n"
                + "    public WorldlinePdF125MismatchBlock(int id) {\n"
                + "        super(id, acn.e);\n"
                + "        a(\"WorldlinePdF125MismatchBlock\");\n"
                + "    }\n"
                + "}\n");
        files.put("WorldlinePdF125MismatchItem.java", ""
                + "public final class WorldlinePdF125MismatchItem extends yr {\n"
                + "    public WorldlinePdF125MismatchItem(int id) {\n"
                + "        super(id);\n"
                + "        a(\"WorldlinePdF125MismatchItem\");\n"
                + "    }\n"
                + "}\n");
        files.put("mod_WorldlinePdF125Mismatch.java", ""
                + "public final class mod_WorldlinePdF125Mismatch extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = 219;\n"
                + "    @MLProp(name = \"itemId\", min = 256, max = 31999)\n"
                + "    public static int itemId = 12190;\n"
                + "    public static WorldlinePdF125MismatchBlock block;\n"
                + "    public static WorldlinePdF125MismatchItem item;\n"
                + "    public mod_WorldlinePdF125Mismatch() {}\n"
                + "    @Override public void load() {\n"
                + "        block = new WorldlinePdF125MismatchBlock(blockId);\n"
                + "        ModLoader.registerBlock(block);\n"
                + "        item = new WorldlinePdF125MismatchItem(itemId);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n");
        return new ProbeSpec(
                PREFIX + "mismatch-client", ERA, LOADER, "client", FAMILY, 8,
                files, Map.of("mcmod.info", mcmodInfo("WorldlinePdF125Mismatch", "1.0.0", List.of())),
                null, 0, List.of(), List.of("BaseMod.class", "MLProp.class", "ModLoader.class"));
    }

    private static Map<String, String> dupClassSources(String suffix) {
        String modClass = "mod_WorldlinePdF125" + suffix;
        String sharedHelper = ""
                + "package worldline.probe.pd.shared;\n\n"
                + "public final class WorldlinePdBundledHelper {\n"
                + "    private WorldlinePdBundledHelper() {}\n"
                + "    public static int helperId() { return 42; }\n"
                + "}\n";
        String modSrc = ""
                + "import worldline.probe.pd.shared.WorldlinePdBundledHelper;\n"
                + "public final class " + modClass + " extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public " + modClass + "() {}\n"
                + "    @Override public void load() {\n"
                + "        if (WorldlinePdBundledHelper.helperId() <= 0) {\n"
                + "            throw new IllegalStateException(\"Invalid helper\");\n"
                + "        }\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                "worldline/probe/pd/shared/WorldlinePdBundledHelper.java", sharedHelper,
                modClass + ".java", modSrc);
    }

    private static Map<String, String> missingDepSources() {
        String src = ""
                + "public final class mod_WorldlinePdF125MissingDep extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public mod_WorldlinePdF125MissingDep() {}\n"
                + "    @Override public String getPriorities() {\n"
                + "        return \"required-after:WorldlinePdF125MissingCore\";\n"
                + "    }\n"
                + "    @Override public void load() {\n"
                + "        if (!ModLoader.isModLoaded(\"mod_WorldlinePdF125MissingCore\")) {\n"
                + "            throw new IllegalStateException(\n"
                + "                    \"Missing required dependency: WorldlinePdF125MissingCore\");\n"
                + "        }\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of("mod_WorldlinePdF125MissingDep.java", src);
    }

    private static Map<String, String> orderCoreSources() {
        String blockSrc = ""
                + "public final class WorldlinePdF125OrderZCoreBlock extends vz {\n"
                + "    public WorldlinePdF125OrderZCoreBlock(int id) {\n"
                + "        super(id, na.e);\n"
                + "        a(\"WorldlinePdF125OrderZCoreBlock\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class mod_WorldlinePdF125OrderZCore extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static vz coreBlock;\n"
                + "    public mod_WorldlinePdF125OrderZCore() {}\n"
                + "    @Override public void load() {\n"
                + "        coreBlock = new WorldlinePdF125OrderZCoreBlock(213);\n"
                + "        ModLoader.registerBlock(coreBlock);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                "WorldlinePdF125OrderZCoreBlock.java", blockSrc,
                "mod_WorldlinePdF125OrderZCore.java", modSrc);
    }

    private static Map<String, String> orderDepSources() {
        String blockSrc = ""
                + "public final class WorldlinePdF125OrderADepBlock extends vz {\n"
                + "    public WorldlinePdF125OrderADepBlock(int id) {\n"
                + "        super(id, na.e);\n"
                + "        a(\"WorldlinePdF125OrderADepBlock\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class mod_WorldlinePdF125OrderADep extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static vz depBlock;\n"
                + "    public mod_WorldlinePdF125OrderADep() {}\n"
                + "    @Override public void load() {\n"
                + "        int coreId = mod_WorldlinePdF125OrderZCore.coreBlock.bO;\n"
                + "        if (coreId <= 0) { throw new IllegalStateException(\"Invalid core block\"); }\n"
                + "        depBlock = new WorldlinePdF125OrderADepBlock(214);\n"
                + "        ModLoader.registerBlock(depBlock);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        Map<String, String> files = new LinkedHashMap<>(orderCoreSources());
        files.put("WorldlinePdF125OrderADepBlock.java", blockSrc);
        files.put("mod_WorldlinePdF125OrderADep.java", modSrc);
        return files;
    }

    private static Map<String, String> recipeSources(String suffix, int itemId) {
        String modClass = "mod_WorldlinePdF125" + suffix;
        String itemClass = "WorldlinePdF125" + suffix + "Item";
        String itemSrc = ""
                + "public final class " + itemClass + " extends id {\n"
                + "    public " + itemClass + "(int id) {\n"
                + "        super(id);\n"
                + "        a(\"" + itemClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"itemId\", min = 256, max = 31999)\n"
                + "    public static int itemId = " + itemId + ";\n"
                + "    public static " + itemClass + " item;\n"
                + "    public " + modClass + "() {}\n"
                + "    @Override public void load() {\n"
                + "        item = new " + itemClass + "(itemId);\n"
                + "        ModLoader.addRecipe(new kp(item, 1),\n"
                + "                \" # \", \"#X#\", \" # \",\n"
                + "                Character.valueOf('#'), vz.w,\n"
                + "                Character.valueOf('X'), id.aB);\n"
                + "        ModLoader.addSmelting(vz.w.bO, new kp(item, 1));\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of(itemClass + ".java", itemSrc, modClass + ".java", modSrc);
    }

    private static Map<String, String> badTileSources(int blockId) {
        String teSrc = ""
                + "public final class WorldlinePdF125BadTileEntity extends qj {\n"
                + "    public int probeCounter = 42;\n"
                + "    public WorldlinePdF125BadTileEntity() {}\n"
                + "    @Override public void q_() {}\n"
                + "    @Override public void a(ph tag) {\n"
                + "        super.a(tag);\n"
                + "        probeCounter = tag.f(\"missingCounterKey\");\n"
                + "    }\n"
                + "    @Override public void b(ph tag) {\n"
                + "        super.b(tag);\n"
                + "        tag.a(\"probeCounter\", probeCounter);\n"
                + "    }\n"
                + "}\n";
        String blockSrc = ""
                + "public final class WorldlinePdF125BadTileBlock extends sz {\n"
                + "    public WorldlinePdF125BadTileBlock(int id) {\n"
                + "        super(id, na.e);\n"
                + "        a(\"WorldlinePdF125BadTileBlock\");\n"
                + "    }\n"
                + "    @Override public qj a_() { return new WorldlinePdF125BadTileEntity(); }\n"
                + "}\n";
        String modSrc = ""
                + "public final class mod_WorldlinePdF125BadTile extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    public static WorldlinePdF125BadTileBlock block;\n"
                + "    public mod_WorldlinePdF125BadTile() {}\n"
                + "    @Override public void load() {\n"
                + "        block = new WorldlinePdF125BadTileBlock(blockId);\n"
                + "        ModLoader.registerBlock(block);\n"
                + "        ModLoader.registerTileEntity(WorldlinePdF125BadTileEntity.class,\n"
                + "                \"WorldlinePdF125BadTE\");\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                "WorldlinePdF125BadTileEntity.java", teSrc,
                "WorldlinePdF125BadTileBlock.java", blockSrc,
                "mod_WorldlinePdF125BadTile.java", modSrc);
    }

    private static Map<String, String> slowTickSources() {
        String src = ""
                + "import net.minecraft.server.MinecraftServer;\n"
                + "public final class mod_WorldlinePdF125SlowTick extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static long deterministicSink;\n"
                + "    private long state = 0x574C504446313235L;\n"
                + "    public mod_WorldlinePdF125SlowTick() {}\n"
                + "    @Override public void load() {\n"
                + "        ModLoader.setInGameHook(this, true, false);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "    @Override public boolean onTickInGame(MinecraftServer server) {\n"
                + "        long x = state;\n"
                + "        for (int i = 0; i < 12000000; i++) {\n"
                + "            x = (x * 6364136223846793005L + 1442695040888963407L) ^ (long) i;\n"
                + "        }\n"
                + "        state = x;\n"
                + "        deterministicSink = x;\n"
                + "        return true;\n"
                + "    }\n"
                + "}\n";
        return Map.of("mod_WorldlinePdF125SlowTick.java", src);
    }

    private static Map<String, String> worldgenSources(int blockId) {
        String blockSrc = ""
                + "public final class WorldlinePdF125WorldgenBlock extends vz {\n"
                + "    public WorldlinePdF125WorldgenBlock(int id) {\n"
                + "        super(id, na.e);\n"
                + "        a(\"WorldlinePdF125WorldgenBlock\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "import java.util.Random;\n"
                + "public final class mod_WorldlinePdF125Worldgen extends BaseMod {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    public static WorldlinePdF125WorldgenBlock block;\n"
                + "    public mod_WorldlinePdF125Worldgen() {}\n"
                + "    @Override public void load() {\n"
                + "        block = new WorldlinePdF125WorldgenBlock(blockId);\n"
                + "        ModLoader.registerBlock(block);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "    @Override public void generateSurface(ge world, Random rand, int chunkX, int chunkZ) {\n"
                + "        int x = chunkX + 7;\n"
                + "        int z = chunkZ + 7;\n"
                + "        int y = 32 + Math.floorMod(chunkX * 31 + chunkZ * 17, 16);\n"
                + "        if (world.a(x, y, z) == vz.t.bO) {\n"
                + "            world.b(x, y, z, block.bO);\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
        return Map.of(
                "WorldlinePdF125WorldgenBlock.java", blockSrc,
                "mod_WorldlinePdF125Worldgen.java", modSrc);
    }

    private static Map<String, String> shiftSources(String version, int blockId, int itemId) {
        String teSrc = ""
                + "public final class WorldlinePdF125ShiftTileEntity extends qj {\n"
                + "    public int savedValue = 7;\n"
                + "    public WorldlinePdF125ShiftTileEntity() {}\n"
                + "    @Override public void q_() {}\n"
                + "    @Override public void a(ph tag) {\n"
                + "        super.a(tag);\n"
                + "        savedValue = tag.f(\"savedValue\");\n"
                + "    }\n"
                + "    @Override public void b(ph tag) {\n"
                + "        super.b(tag);\n"
                + "        tag.a(\"savedValue\", savedValue);\n"
                + "    }\n"
                + "}\n";
        String blockSrc = ""
                + "public final class WorldlinePdF125ShiftBlock extends sz {\n"
                + "    public WorldlinePdF125ShiftBlock(int id) {\n"
                + "        super(id, na.e);\n"
                + "        a(\"WorldlinePdF125ShiftBlock\");\n"
                + "    }\n"
                + "    @Override public qj a_() { return new WorldlinePdF125ShiftTileEntity(); }\n"
                + "}\n";
        String itemSrc = ""
                + "public final class WorldlinePdF125ShiftItem extends id {\n"
                + "    public WorldlinePdF125ShiftItem(int id) {\n"
                + "        super(id);\n"
                + "        a(\"WorldlinePdF125ShiftItem\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class mod_WorldlinePdF125Shift extends BaseMod {\n"
                + "    public static final String VERSION = \"" + version + "\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    @MLProp(name = \"itemId\", min = 256, max = 31999)\n"
                + "    public static int itemId = " + itemId + ";\n"
                + "    public static WorldlinePdF125ShiftBlock block;\n"
                + "    public static WorldlinePdF125ShiftItem item;\n"
                + "    public mod_WorldlinePdF125Shift() {}\n"
                + "    @Override public void load() {\n"
                + "        block = new WorldlinePdF125ShiftBlock(blockId);\n"
                + "        ModLoader.registerBlock(block);\n"
                + "        ModLoader.registerTileEntity(WorldlinePdF125ShiftTileEntity.class,\n"
                + "                \"WorldlinePdF125ShiftTE\");\n"
                + "        item = new WorldlinePdF125ShiftItem(itemId);\n"
                + "    }\n"
                + "    @Override public String getVersion() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                "WorldlinePdF125ShiftTileEntity.java", teSrc,
                "WorldlinePdF125ShiftBlock.java", blockSrc,
                "WorldlinePdF125ShiftItem.java", itemSrc,
                "mod_WorldlinePdF125Shift.java", modSrc);
    }
}
