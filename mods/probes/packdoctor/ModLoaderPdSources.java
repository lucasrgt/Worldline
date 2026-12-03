package worldline.probe.pd.build;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.probe.pd.build.ProbeJarBuilder.ProbeSpec;

/**
 * Generates first-party Beta 1.7.3 ModLoader, ModLoader jar-mod, and ModLoaderMP probe sources
 * covering all Pack Doctor problem classes across server and client obfuscation tables.
 */
final class ModLoaderPdSources {
    private static final String ERA = "b1.7.3";

    private ModLoaderPdSources() {
    }

    static List<ProbeSpec> specs() {
        List<ProbeSpec> out = new ArrayList<>();
        addFamily(out, "modloader", "modloader", false, false);
        addFamily(out, "ml-jarmod", "modloader", false, true);
        addFamily(out, "modloadermp", "modloadermp", true, false);
        return out;
    }

    private static void addFamily(
            List<ProbeSpec> out,
            String family,
            String loader,
            boolean mp,
            boolean jarModAll) {
        String tag = mp ? "Mlmp" : (jarModAll ? "MlJar" : "Ml");
        String prefix = mp ? "worldline-probe-pd-mlmp-"
                : (jarModAll ? "worldline-probe-pd-ml-jarmod-" : "worldline-probe-pd-ml-");
        String baseClass = mp ? "BaseModMp" : "BaseMod";
        String baseServerOverride = mp ? "dd" : "cx";
        String baseClientOverride = mp ? "ew" : "eo";

        // 1. Block and Item ID collisions
        out.add(modSpec(prefix + "collision-a-server", loader, "server", family, 8,
                jarModAll ? "ac" : null, 1101,
                collisionMod(tag + "CollA", baseClass, true, 211, 12110, true, false)));
        out.add(modSpec(prefix + "collision-b-server", loader, "server", family, 8,
                jarModAll ? "fb" : null, 1102,
                collisionMod(tag + "CollB", baseClass, true, 211, 0, true, false)));
        out.add(modSpec(prefix + "collision-item-b-server", loader, "server", family, 8,
                jarModAll ? "fc" : null, 1103,
                collisionMod(tag + "CollItemB", baseClass, true, 0, 12110, false, false)));

        if (!jarModAll) {
            out.add(modSpec(prefix + "collision-a-client", loader, "client", family, 8, null, 0,
                    collisionMod(tag + "CollA", baseClass, false, 211, 12110, false, false)));
            out.add(modSpec(prefix + "collision-b-client", loader, "client", family, 8, null, 0,
                    collisionMod(tag + "CollB", baseClass, false, 211, 0, false, false)));
            if (!mp) {
                out.add(modSpec(prefix + "collision-item-b-client", loader, "client", family, 8, null, 0,
                        collisionMod(tag + "CollItemB", baseClass, false, 0, 12110, false, false)));
            }
        }

        // 2. Two jar-mods replacing the same base class
        if (jarModAll || mp) {
            String baseTag = jarModAll ? "base-" : "jarmod-base-";
            out.add(modSpec(prefix + baseTag + "a-server", loader, "server", family, 8,
                    baseServerOverride, mp ? 2001 : 1001,
                    simpleMod(tag + "JarBaseA", baseClass, true, "jarmod-base-a")));
            out.add(modSpec(prefix + baseTag + "b-server", loader, "server", family, 8,
                    baseServerOverride, mp ? 2002 : 1002,
                    simpleMod(tag + "JarBaseB", baseClass, true, "jarmod-base-b")));
            if (jarModAll) {
                out.add(modSpec(prefix + baseTag + "a-client", loader, "client", family, 8,
                        baseClientOverride, 1001,
                        simpleMod(tag + "JarBaseA", baseClass, false, "jarmod-base-a")));
                out.add(modSpec(prefix + baseTag + "b-client", loader, "client", family, 8,
                        baseClientOverride, 1002,
                        simpleMod(tag + "JarBaseB", baseClass, false, "jarmod-base-b")));
            }
        }

        // 4. Missing dependency
        out.add(modSpec(prefix + "missing-dep-server", loader, "server", family, 8,
                jarModAll ? "fk" : null, 1104,
                missingDepMod(tag + "MissingDep", tag + "MissingCore", baseClass, true)));
        if (!jarModAll) {
            out.add(modSpec(prefix + "missing-dep-client", loader, "client", family, 8, null, 0,
                    missingDepMod(tag + "MissingDep", tag + "MissingCore", baseClass, false)));
        }

        // 5. Wrong load order (ADep sorts before ZCore alphabetically in ModLoader mods/)
        List<String> orderDrop = List.of(
                "mod_WorldlinePd" + tag + "OrderZCore.class",
                "WorldlinePd" + tag + "OrderZCoreBlock.class");
        out.add(modSpec(prefix + "order-core-server", loader, "server", family, 8,
                jarModAll ? "hb" : null, 1105,
                orderCoreMod(tag, baseClass, true), List.of()));
        out.add(modSpec(prefix + "order-dep-server", loader, "server", family, 8,
                jarModAll ? "ly" : null, 1106,
                orderDepMod(tag, baseClass, true), orderDrop));
        if (!jarModAll) {
            out.add(modSpec(prefix + "order-core-client", loader, "client", family, 8, null, 0,
                    orderCoreMod(tag, baseClass, false), List.of()));
            out.add(modSpec(prefix + "order-dep-client", loader, "client", family, 8, null, 0,
                    orderDepMod(tag, baseClass, false), orderDrop));
        }

        // 6. Mod needing Java 17 on Java 8 pack (classfile major 61)
        out.add(modSpec(prefix + "java17-server", loader, "server", family, 17,
                jarModAll ? "nk" : null, 1107,
                simpleMod(tag + "Java17", baseClass, true, "java17")));
        if (!jarModAll) {
            out.add(modSpec(prefix + "java17-client", loader, "client", family, 17, null, 0,
                    simpleMod(tag + "Java17", baseClass, false, "java17")));
        }

        // 7. Recipe conflict (shared shaped recipe + furnace input)
        out.add(modSpec(prefix + "recipe-a-server", loader, "server", family, 8,
                jarModAll ? "oa" : null, 1108,
                recipeMod(tag + "RecipeA", baseClass, 12120)));
        out.add(modSpec(prefix + "recipe-b-server", loader, "server", family, 8,
                jarModAll ? "l" : null, 1109,
                recipeMod(tag + "RecipeB", baseClass, 12121)));

        // 8. TileEntity that fails to save
        out.add(modSpec(prefix + "bad-tile-server", loader, "server", family, 8,
                jarModAll ? "ah" : null, 1110,
                badTileMod(tag + "BadTile", baseClass, 215)));

        // 9. Mod that is slow per tick (deterministic CPU loop)
        out.add(modSpec(prefix + "slow-tick-server", loader, "server", family, 8,
                jarModAll ? "ee" : null, 1111,
                slowTickMod(tag + "SlowTick", baseClass)));

        // 10. Mod that changes worldgen
        out.add(modSpec(prefix + "worldgen-server", loader, "server", family, 8,
                jarModAll ? "mt" : null, 1112,
                worldgenMod(tag + "Worldgen", baseClass, 217)));

        // 11. Client and server registry mismatch (matching class names, mismatched IDs)
        out.add(modSpec(prefix + "mismatch-server", loader, "server", family, 8,
                jarModAll ? "jw" : null, 1113,
                collisionMod(tag + "Mismatch", baseClass, true, 218, 12180, false, mp)));
        out.add(modSpec(prefix + "mismatch-client", loader, "client", family, 8,
                jarModAll ? "qd" : null, 1113,
                collisionMod(tag + "Mismatch", baseClass, false, 219, 12190, false, mp)));

        // 12. Two versions of one mod whose IDs move (for world healing)
        out.add(modSpec(prefix + "shift-v1-server", loader, "server", family, 8,
                jarModAll ? "ks" : null, 1114,
                shiftMod(tag + "Shift", baseClass, "1.0.0", 220, 12200)));
        out.add(modSpec(prefix + "shift-v2-server", loader, "server", family, 8,
                jarModAll ? "dd" : null, 1115,
                shiftMod(tag + "Shift", baseClass, "2.0.0", 230, 12300)));
    }

    private static ProbeSpec modSpec(
            String id,
            String loader,
            String side,
            String family,
            int javaRelease,
            String baseClassOverride,
            int baseClassTag,
            Map<String, String> sources) {
        return modSpec(id, loader, side, family, javaRelease, baseClassOverride, baseClassTag, sources, List.of());
    }

    private static ProbeSpec modSpec(
            String id,
            String loader,
            String side,
            String family,
            int javaRelease,
            String baseClassOverride,
            int baseClassTag,
            Map<String, String> sources,
            List<String> extraClassesToDrop) {
        return new ProbeSpec(
                id, ERA, loader, side, family, javaRelease,
                sources, Map.of(), baseClassOverride, baseClassTag, List.of(), extraClassesToDrop);
    }

    private static Map<String, String> simpleMod(
            String suffix, String baseClass, boolean server, String label) {
        String modClass = "mod_WorldlinePd" + suffix;
        String worldClass = server ? "dj" : "fd";
        String tickParam = server ? "net.minecraft.server.MinecraftServer" : "net.minecraft.client.Minecraft";
        String tickRet = server ? "void" : "boolean";
        String tickBody = server ? "" : "return true;";
        String src = ""
                + "import java.util.Random;\n"
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public " + modClass + "() {}\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "    @Override public void GenerateSurface(" + worldClass + " w, Random r, int x, int z) {}\n"
                + "    @Override public " + tickRet + " OnTickInGame(" + tickParam + " g) { " + tickBody + " }\n"
                + "    public String probeTag() { return \"" + label + "\"; }\n"
                + "}\n";
        return Map.of(modClass + ".java", src);
    }

    private static Map<String, String> collisionMod(
            String suffix,
            String baseClass,
            boolean server,
            int blockId,
            int itemId,
            boolean enableEntity,
            boolean includeMpEntity) {
        Map<String, String> files = new LinkedHashMap<>();
        String modClass = "mod_WorldlinePd" + suffix;
        String blockClass = "WorldlinePd" + suffix + "Block";
        String itemClass = "WorldlinePd" + suffix + "Item";
        String bCls = server ? "na" : "uu";
        String matCls = server ? "hj" : "ln";
        String iCls = server ? "ej" : "gm";
        StringBuilder fields = new StringBuilder();
        StringBuilder ctor = new StringBuilder();
        if (blockId > 0) {
            fields.append("    @MLProp(name = \"blockId\", min = 1, max = 255)\n");
            fields.append("    public static int blockId = ").append(blockId).append(";\n");
            fields.append("    public static ").append(blockClass).append(" block;\n");
            ctor.append("        block = new ").append(blockClass).append("(blockId);\n");
            ctor.append("        ModLoader.RegisterBlock(block);\n");
            files.put(blockClass + ".java", ""
                    + "public final class " + blockClass + " extends " + bCls + " {\n"
                    + "    public " + blockClass + "(int id) {\n"
                    + "        super(id, " + matCls + ".e);\n"
                    + "        c(1.5F);\n"
                    + "        a(\"" + blockClass + "\");\n"
                    + "    }\n"
                    + "}\n");
        }
        if (itemId > 0) {
            fields.append("    @MLProp(name = \"itemId\", min = 256, max = 31999)\n");
            fields.append("    public static int itemId = ").append(itemId).append(";\n");
            fields.append("    public static ").append(itemClass).append(" item;\n");
            ctor.append("        item = new ").append(itemClass).append("(itemId);\n");
            files.put(itemClass + ".java", ""
                    + "public final class " + itemClass + " extends " + iCls + " {\n"
                    + "    public " + itemClass + "(int id) {\n"
                    + "        super(id);\n"
                    + "        a(\"" + itemClass + "\");\n"
                    + "    }\n"
                    + "}\n");
        }
        if (server && enableEntity && "BaseModMp".equals(baseClass) && includeMpEntity) {
            String entClass = "WorldlinePd" + suffix + "Entity";
            files.put(entClass + ".java", ""
                    + "public final class " + entClass + " extends lq {\n"
                    + "    public " + entClass + "(dj w) { super(w); }\n"
                    + "    @Override protected void b() {}\n"
                    + "    @Override protected void a(iq t) {}\n"
                    + "    @Override protected void b(iq t) {}\n"
                    + "}\n");
            ctor.append("        ModLoader.RegisterEntityID(").append(entClass)
                    .append(".class, \"").append(entClass).append("\", 111);\n");
            ctor.append("        ModLoaderMp.RegisterEntityTrackerEntry(")
                    .append(entClass).append(".class, 111);\n");
        }
        files.put(modClass + ".java", ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + fields
                + "    public " + modClass + "() {\n"
                + ctor
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n");
        return files;
    }

    private static Map<String, String> missingDepMod(
            String suffix, String coreSuffix, String baseClass, boolean server) {
        String modClass = "mod_WorldlinePd" + suffix;
        String depName = "mod_WorldlinePd" + coreSuffix;
        String tickNote = server ? "" : "";
        String src = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public " + modClass + "() {\n"
                + "        if (!ModLoader.isModLoaded(\"" + depName + "\")) {\n"
                + "            throw new IllegalStateException(\"Missing required dependency: "
                + depName + "\");\n"
                + "        }\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION + \"" + tickNote + "\"; }\n"
                + "}\n";
        return Map.of(modClass + ".java", src);
    }

    private static Map<String, String> orderCoreMod(String tag, String baseClass, boolean server) {
        String modClass = "mod_WorldlinePd" + tag + "OrderZCore";
        String blockClass = "WorldlinePd" + tag + "OrderZCoreBlock";
        String bCls = server ? "na" : "uu";
        String matCls = server ? "hj" : "ln";
        String blockSrc = ""
                + "public final class " + blockClass + " extends " + bCls + " {\n"
                + "    public " + blockClass + "(int id) {\n"
                + "        super(id, " + matCls + ".e);\n"
                + "        c(1.5F);\n"
                + "        a(\"" + blockClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static " + bCls + " coreBlock;\n"
                + "    public " + modClass + "() {\n"
                + "        coreBlock = new " + blockClass + "(213);\n"
                + "        ModLoader.RegisterBlock(coreBlock);\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of(blockClass + ".java", blockSrc, modClass + ".java", modSrc);
    }

    private static Map<String, String> orderDepMod(String tag, String baseClass, boolean server) {
        String modClass = "mod_WorldlinePd" + tag + "OrderADep";
        String coreClass = "mod_WorldlinePd" + tag + "OrderZCore";
        String bCls = server ? "na" : "uu";
        String blockClass = "WorldlinePd" + tag + "OrderADepBlock";
        String matCls = server ? "hj" : "ln";
        String blockSrc = ""
                + "public final class " + blockClass + " extends " + bCls + " {\n"
                + "    public " + blockClass + "(int id) {\n"
                + "        super(id, " + matCls + ".e);\n"
                + "        c(1.5F);\n"
                + "        a(\"" + blockClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static " + bCls + " depBlock;\n"
                + "    public " + modClass + "() {\n"
                + "        int coreId = " + coreClass + ".coreBlock.bn;\n"
                + "        if (coreId <= 0) { throw new IllegalStateException(\"Invalid core block\"); }\n"
                + "        depBlock = new " + blockClass + "(214);\n"
                + "        ModLoader.RegisterBlock(depBlock);\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                coreClass + ".java", orderCoreMod(tag, baseClass, server).get(coreClass + ".java"),
                "WorldlinePd" + tag + "OrderZCoreBlock.java",
                orderCoreMod(tag, baseClass, server).get("WorldlinePd" + tag + "OrderZCoreBlock.java"),
                blockClass + ".java", blockSrc,
                modClass + ".java", modSrc);
    }

    private static Map<String, String> recipeMod(String suffix, String baseClass, int itemId) {
        String modClass = "mod_WorldlinePd" + suffix;
        String itemClass = "WorldlinePd" + suffix + "Item";
        String itemSrc = ""
                + "public final class " + itemClass + " extends ej {\n"
                + "    public " + itemClass + "(int id) {\n"
                + "        super(id);\n"
                + "        a(\"" + itemClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"itemId\", min = 256, max = 31999)\n"
                + "    public static int itemId = " + itemId + ";\n"
                + "    public static " + itemClass + " item;\n"
                + "    public " + modClass + "() {\n"
                + "        item = new " + itemClass + "(itemId);\n"
                + "        ModLoader.AddRecipe(new fy(item, 1), new Object[] {\n"
                + "            \" # \", \"#X#\", \" # \",\n"
                + "            Character.valueOf('#'), na.x,\n"
                + "            Character.valueOf('X'), ej.aA\n"
                + "        });\n"
                + "        ModLoader.AddSmelting(na.x.bn, new fy(item, 1));\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of(itemClass + ".java", itemSrc, modClass + ".java", modSrc);
    }

    private static Map<String, String> badTileMod(String suffix, String baseClass, int blockId) {
        String modClass = "mod_WorldlinePd" + suffix;
        String blockClass = "WorldlinePd" + suffix + "Block";
        String teClass = "WorldlinePd" + suffix + "Entity";
        String teName = "WorldlinePd" + suffix + "TE";
        String teSrc = ""
                + "public final class " + teClass + " extends jh {\n"
                + "    public int probeCounter = 42;\n"
                + "    public " + teClass + "() {}\n"
                + "    @Override public void g_() {}\n"
                + "    @Override public void a(iq tag) {\n"
                + "        super.a(tag);\n"
                + "        probeCounter = tag.e(\"missingCounterKey\");\n"
                + "    }\n"
                + "    @Override public void b(iq tag) {\n"
                + "        super.b(tag);\n"
                + "        tag.a(\"probeCounter\", probeCounter);\n"
                + "    }\n"
                + "}\n";
        String blockSrc = ""
                + "public final class " + blockClass + " extends lb {\n"
                + "    public " + blockClass + "(int id) {\n"
                + "        super(id, hj.e);\n"
                + "        c(1.5F);\n"
                + "        a(\"" + blockClass + "\");\n"
                + "    }\n"
                + "    @Override protected jh a_() { return new " + teClass + "(); }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    public static " + blockClass + " block;\n"
                + "    public " + modClass + "() {\n"
                + "        block = new " + blockClass + "(blockId);\n"
                + "        ModLoader.RegisterBlock(block);\n"
                + "        ModLoader.RegisterTileEntity(" + teClass + ".class, \"" + teName + "\");\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                teClass + ".java", teSrc,
                blockClass + ".java", blockSrc,
                modClass + ".java", modSrc);
    }

    private static Map<String, String> slowTickMod(String suffix, String baseClass) {
        String modClass = "mod_WorldlinePd" + suffix;
        String src = ""
                + "import net.minecraft.server.MinecraftServer;\n"
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    public static long deterministicSink;\n"
                + "    private long state = 0x574C5044534C4F57L;\n"
                + "    public " + modClass + "() {\n"
                + "        ModLoader.SetInGameHook(this, true, false);\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "    @Override public void OnTickInGame(MinecraftServer server) {\n"
                + "        long x = state;\n"
                + "        for (int i = 0; i < 12000000; i++) {\n"
                + "            x = (x * 6364136223846793005L + 1442695040888963407L) ^ (long) i;\n"
                + "        }\n"
                + "        state = x;\n"
                + "        deterministicSink = x;\n"
                + "    }\n"
                + "}\n";
        return Map.of(modClass + ".java", src);
    }

    private static Map<String, String> worldgenMod(String suffix, String baseClass, int blockId) {
        String modClass = "mod_WorldlinePd" + suffix;
        String blockClass = "WorldlinePd" + suffix + "Block";
        String blockSrc = ""
                + "public final class " + blockClass + " extends na {\n"
                + "    public " + blockClass + "(int id) {\n"
                + "        super(id, hj.e);\n"
                + "        c(1.5F);\n"
                + "        a(\"" + blockClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "import java.util.Random;\n"
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"1.0.0\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    public static " + blockClass + " block;\n"
                + "    public " + modClass + "() {\n"
                + "        block = new " + blockClass + "(blockId);\n"
                + "        ModLoader.RegisterBlock(block);\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "    @Override public void GenerateSurface(dj world, Random rand, int chunkX, int chunkZ) {\n"
                + "        int x = chunkX + 7;\n"
                + "        int z = chunkZ + 7;\n"
                + "        int y = 32 + Math.floorMod(chunkX * 31 + chunkZ * 17, 16);\n"
                + "        if (world.a(x, y, z) == na.u.bn) {\n"
                + "            world.b(x, y, z, block.bn);\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
        return Map.of(blockClass + ".java", blockSrc, modClass + ".java", modSrc);
    }

    private static Map<String, String> shiftMod(
            String suffix, String baseClass, String version, int blockId, int itemId) {
        String modClass = "mod_WorldlinePd" + suffix;
        String blockClass = "WorldlinePd" + suffix + "Block";
        String itemClass = "WorldlinePd" + suffix + "Item";
        String teClass = "WorldlinePd" + suffix + "TileEntity";
        String teName = "WorldlinePd" + suffix + "TE";
        String teSrc = ""
                + "public final class " + teClass + " extends jh {\n"
                + "    public int savedValue = 7;\n"
                + "    public " + teClass + "() {}\n"
                + "    @Override public void g_() {}\n"
                + "    @Override public void a(iq tag) {\n"
                + "        super.a(tag);\n"
                + "        savedValue = tag.e(\"savedValue\");\n"
                + "    }\n"
                + "    @Override public void b(iq tag) {\n"
                + "        super.b(tag);\n"
                + "        tag.a(\"savedValue\", savedValue);\n"
                + "    }\n"
                + "}\n";
        String blockSrc = ""
                + "public final class " + blockClass + " extends lb {\n"
                + "    public " + blockClass + "(int id) {\n"
                + "        super(id, hj.e);\n"
                + "        c(1.5F);\n"
                + "        a(\"" + blockClass + "\");\n"
                + "    }\n"
                + "    @Override protected jh a_() { return new " + teClass + "(); }\n"
                + "}\n";
        String itemSrc = ""
                + "public final class " + itemClass + " extends ej {\n"
                + "    public " + itemClass + "(int id) {\n"
                + "        super(id);\n"
                + "        a(\"" + itemClass + "\");\n"
                + "    }\n"
                + "}\n";
        String modSrc = ""
                + "public final class " + modClass + " extends " + baseClass + " {\n"
                + "    public static final String VERSION = \"" + version + "\";\n"
                + "    @MLProp(name = \"blockId\", min = 1, max = 255)\n"
                + "    public static int blockId = " + blockId + ";\n"
                + "    @MLProp(name = \"itemId\", min = 256, max = 31999)\n"
                + "    public static int itemId = " + itemId + ";\n"
                + "    public static " + blockClass + " block;\n"
                + "    public static " + itemClass + " item;\n"
                + "    public " + modClass + "() {\n"
                + "        block = new " + blockClass + "(blockId);\n"
                + "        ModLoader.RegisterBlock(block);\n"
                + "        ModLoader.RegisterTileEntity(" + teClass + ".class, \"" + teName + "\");\n"
                + "        item = new " + itemClass + "(itemId);\n"
                + "    }\n"
                + "    @Override public String Version() { return VERSION; }\n"
                + "}\n";
        return Map.of(
                teClass + ".java", teSrc,
                blockClass + ".java", blockSrc,
                itemClass + ".java", itemSrc,
                modClass + ".java", modSrc);
    }
}
