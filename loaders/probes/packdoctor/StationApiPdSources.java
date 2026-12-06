package worldline.probe.pd.build;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.probe.pd.build.ProbeJarBuilder.ProbeSpec;

/**
 * Generates first-party Beta 1.7.3 StationAPI (Fabric/Babric intermediary) probe mods covering
 * all applicable Pack Doctor problem classes, including Mixin target collisions.
 */
final class StationApiPdSources {
    private static final String ERA = "b1.7.3";
    private static final String LOADER = "stationapi";
    private static final String FAMILY = "stationapi";
    private static final String PKG = "worldline/probe/pd/stationapi/";

    private StationApiPdSources() {
    }

    static List<Path> prepareClasspath(ProbeJarBuilder builder, Path stagingDir) throws Exception {
        Files.createDirectories(stagingDir);
        Path serverJar = builder.requireOfficialJar(
                "local/artifacts/minecraft-b1.7.3-server.jar", ProbeJarBuilder.B173_SERVER_SHA);
        Path babricInter = builder.requireModArchive(ProbeJarBuilder.BABRIC_INTER_SHA);
        Path stationApi = builder.requireModArchive(ProbeJarBuilder.STATIONAPI_SHA);
        Path fabricLoader = builder.requireModArchive(ProbeJarBuilder.FABRIC_LOADER_SHA);
        Path mixinJar = builder.requireModArchive(ProbeJarBuilder.MIXIN_SHA);
        Path asmJar = builder.requireModArchive(ProbeJarBuilder.ASM_SHA);
        Path asmTree = builder.requireModArchive(ProbeJarBuilder.ASM_TREE_SHA);
        Path asmCommons = builder.requireModArchive(ProbeJarBuilder.ASM_COMMONS_SHA);

        Path remapped = stagingDir.resolve("b173-intermediary-server.jar");
        if (!Files.isRegularFile(remapped)) {
            builder.run(List.of(
                    ProbeJarBuilder.tool("java"),
                    "-Xmx1g",
                    "-cp", ProbeJarBuilder.joinPaths(List.of(asmJar, asmTree, asmCommons)),
                    builder.root().resolve("loaders/probes/ornithe/RemapServerJar.java").toString(),
                    babricInter.toString(),
                    serverJar.toString(),
                    remapped.toString(),
                    "serverOfficial"), 180);
        }

        Path nestedDir = stagingDir.resolve("stationapi-nested");
        builder.extractNestedJars(stationApi, "META-INF/jars/", nestedDir);

        List<Path> cp = new ArrayList<>();
        cp.add(remapped);
        cp.add(stationApi);
        try (var stream = Files.list(nestedDir)) {
            stream.filter(p -> p.toString().endsWith(".jar")).sorted().forEach(cp::add);
        }
        cp.add(fabricLoader);
        cp.add(mixinJar);
        cp.add(asmJar);
        cp.add(asmTree);
        cp.add(asmCommons);
        return cp;
    }

    static List<ProbeSpec> specs() {
        List<ProbeSpec> out = new ArrayList<>();

        // 1. Block / Item Identifier collisions (Flattening registry collision)
        out.add(stapiSpec("worldline-probe-pd-stationapi-collision-a", "universal", "worldline-pd-stapi-coll-a",
                "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiCollAMod.java", collMod("StapiCollAMod", "worldline_pd_stapi_coll:shared_block",
                        "worldline_pd_stapi_coll:shared_item", true, true)), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-collision-b", "universal", "worldline-pd-stapi-coll-b",
                "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiCollBMod.java", collMod("StapiCollBMod", "worldline_pd_stapi_coll:shared_block",
                        null, true, false)), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-collision-item-b", "universal",
                "worldline-pd-stapi-coll-item-b", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiCollItemBMod.java", collMod("StapiCollItemBMod", null,
                        "worldline_pd_stapi_coll:shared_item", false, true)), List.of()));

        // 3. Mixin target collisions (@Overwrite and composable @Inject)
        out.add(mixinOverwriteSpec("a", "10"));
        out.add(mixinOverwriteSpec("b", "20"));
        out.add(mixinInjectSpec("a"));
        out.add(mixinInjectSpec("b"));

        // 4. Missing dependency
        out.add(stapiSpec("worldline-probe-pd-stationapi-missing-dep", "universal",
                "worldline-pd-stapi-missing-dep", "1.0.0", "*",
                Map.of("worldline-pd-stapi-missing-core", ">=1.0.0"), List.of(),
                Map.of(PKG + "StapiMissingDepMod.java", missingDepSource()), List.of()));

        // 5. Wrong load order
        out.add(stapiSpec("worldline-probe-pd-stationapi-order-core", "universal",
                "worldline-pd-stapi-order-core", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiOrderCoreMod.java", orderCoreSource()), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-order-dep", "universal",
                "worldline-pd-stapi-order-dep", "1.0.0", "*",
                Map.of("worldline-pd-stapi-order-core", ">=1.0.0"), List.of(),
                Map.of(
                        PKG + "StapiOrderCoreMod.java", orderCoreSource(),
                        PKG + "StapiOrderDepMod.java", orderDepSource()),
                List.of(PKG + "StapiOrderCoreMod.class")));

        // 6. Mod needing Java 17 on Java 8 pack (classfile major 61)
        out.add(stapiSpec("worldline-probe-pd-stationapi-java17", "universal",
                "worldline-pd-stapi-java17", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiJava17Mod.java", java17Source()), List.of()));

        // 7. Recipe conflict
        out.add(stapiSpec("worldline-probe-pd-stationapi-recipe-a", "universal",
                "worldline-pd-stapi-recipe-a", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiRecipeAMod.java", recipeSource("StapiRecipeAMod",
                        "worldline_pd_stapi_recipe_a:item_a")), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-recipe-b", "universal",
                "worldline-pd-stapi-recipe-b", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiRecipeBMod.java", recipeSource("StapiRecipeBMod",
                        "worldline_pd_stapi_recipe_b:item_b")), List.of()));

        // 8. TileEntity that fails to save
        out.add(stapiSpec("worldline-probe-pd-stationapi-bad-tile", "universal",
                "worldline-pd-stapi-bad-tile", "1.0.0", "*", Map.of(), List.of(),
                Map.of(
                        PKG + "StapiBadBlockEntity.java", badTileEntitySource(),
                        PKG + "StapiBadTileBlock.java", badTileBlockSource(),
                        PKG + "StapiBadTileMod.java", badTileModSource()), List.of()));

        // 9. Mod that is slow per tick
        out.add(stapiSpec("worldline-probe-pd-stationapi-slow-tick", "universal",
                "worldline-pd-stapi-slow-tick", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiSlowTickMod.java", slowTickSource()), List.of()));

        // 10. Mod that changes worldgen
        out.add(stapiSpec("worldline-probe-pd-stationapi-worldgen", "universal",
                "worldline-pd-stapi-worldgen", "1.0.0", "*", Map.of(), List.of(),
                Map.of(PKG + "StapiWorldgenMod.java", worldgenSource()), List.of()));

        // 11. Client and server registry mismatch
        out.add(stapiSpec("worldline-probe-pd-stationapi-mismatch-server", "server",
                "worldline-pd-stapi-mismatch-server", "1.0.0", "server", Map.of(), List.of(),
                Map.of(PKG + "StapiMismatchMod.java", mismatchSource(false)), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-mismatch-client", "client",
                "worldline-pd-stapi-mismatch-client", "1.0.0", "client", Map.of(), List.of(),
                Map.of(PKG + "StapiMismatchMod.java", mismatchSource(true)), List.of()));

        // 12. Two versions of one mod whose IDs move (for world healing)
        out.add(stapiSpec("worldline-probe-pd-stationapi-shift-v1", "universal",
                "worldline-pd-stapi-shift", "1.0.0", "*", Map.of(), List.of(),
                shiftSources("1.0.0", false), List.of()));
        out.add(stapiSpec("worldline-probe-pd-stationapi-shift-v2", "universal",
                "worldline-pd-stapi-shift", "2.0.0", "*", Map.of(), List.of(),
                shiftSources("2.0.0", true), List.of()));

        return out;
    }

    private static ProbeSpec mixinOverwriteSpec(String suffix, String returnId) {
        String id = "worldline-probe-pd-stationapi-mixin-" + suffix;
        String modId = "worldline-pd-stapi-mixin-" + suffix;
        String mixinClass = "StapiStoneOverwrite" + suffix.toUpperCase() + "Mixin";
        String mixinJsonName = modId + ".mixins.json";
        String mixinJson = "{\n"
                + "  \"required\": true,\n"
                + "  \"minVersion\": \"0.8\",\n"
                + "  \"package\": \"worldline.probe.pd.stationapi\",\n"
                + "  \"compatibilityLevel\": \"JAVA_17\",\n"
                + "  \"mixins\": [\n"
                + "    \"" + mixinClass + "\"\n"
                + "  ]\n"
                + "}\n";
        String mixinSrc = ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import java.util.Random;\n"
                + "import net.minecraft.class_21;\n"
                + "import org.spongepowered.asm.mixin.Mixin;\n"
                + "import org.spongepowered.asm.mixin.Overwrite;\n\n"
                + "@Mixin(class_21.class)\n"
                + "public abstract class " + mixinClass + " {\n"
                + "    public " + mixinClass + "() {}\n"
                + "    @Overwrite\n"
                + "    public int method_1601(int meta, Random random) {\n"
                + "        return " + returnId + ";\n"
                + "    }\n"
                + "}\n";
        Map<String, byte[]> res = new LinkedHashMap<>();
        res.put(mixinJsonName, mixinJson.getBytes(StandardCharsets.UTF_8));
        res.put("fabric.mod.json", fabricModJson(modId, "1.0.0", "*", Map.of(),
                List.of(mixinJsonName), List.of()));
        return new ProbeSpec(id, ERA, LOADER, "universal", FAMILY, 17,
                Map.of(PKG + mixinClass + ".java", mixinSrc), res, null, 0, List.of(), List.of());
    }

    private static ProbeSpec mixinInjectSpec(String suffix) {
        String id = "worldline-probe-pd-stationapi-mixin-inject-" + suffix;
        String modId = "worldline-pd-stapi-mixin-inject-" + suffix;
        String mixinClass = "StapiBlockTickRateInject" + suffix.toUpperCase() + "Mixin";
        String mixinJsonName = modId + ".mixins.json";
        String mixinJson = "{\n"
                + "  \"required\": true,\n"
                + "  \"minVersion\": \"0.8\",\n"
                + "  \"package\": \"worldline.probe.pd.stationapi\",\n"
                + "  \"compatibilityLevel\": \"JAVA_17\",\n"
                + "  \"mixins\": [\n"
                + "    \"" + mixinClass + "\"\n"
                + "  ]\n"
                + "}\n";
        String mixinSrc = ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import net.minecraft.class_17;\n"
                + "import org.spongepowered.asm.mixin.Mixin;\n"
                + "import org.spongepowered.asm.mixin.injection.At;\n"
                + "import org.spongepowered.asm.mixin.injection.Inject;\n"
                + "import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;\n\n"
                + "@Mixin(class_17.class)\n"
                + "public abstract class " + mixinClass + " {\n"
                + "    public " + mixinClass + "() {}\n"
                + "    @Inject(method = \"method_1565\", at = @At(\"HEAD\"))\n"
                + "    private void wlPdInject" + suffix.toUpperCase()
                + "(CallbackInfoReturnable<Integer> cir) {\n"
                + "    }\n"
                + "}\n";
        Map<String, byte[]> res = new LinkedHashMap<>();
        res.put(mixinJsonName, mixinJson.getBytes(StandardCharsets.UTF_8));
        res.put("fabric.mod.json", fabricModJson(modId, "1.0.0", "*", Map.of(),
                List.of(mixinJsonName), List.of()));
        return new ProbeSpec(id, ERA, LOADER, "universal", FAMILY, 17,
                Map.of(PKG + mixinClass + ".java", mixinSrc), res, null, 0, List.of(), List.of());
    }

    private static ProbeSpec stapiSpec(
            String id,
            String side,
            String modId,
            String version,
            String env,
            Map<String, String> extraDepends,
            List<String> mixins,
            Map<String, String> javaSources,
            List<String> extraDrop) {
        List<String> entryClasses = new ArrayList<>();
        for (String path : javaSources.keySet()) {
            if (path.endsWith("Mod.java")) {
                String cls = path.substring(0, path.length() - 5).replace('/', '.');
                if (!extraDrop.contains(path.substring(0, path.length() - 5) + ".class")) {
                    entryClasses.add(cls);
                }
            }
        }
        Map<String, byte[]> resources = Map.of("fabric.mod.json",
                fabricModJson(modId, version, env, extraDepends, mixins, entryClasses));
        return new ProbeSpec(id, ERA, LOADER, side, FAMILY, 17,
                javaSources, resources, null, 0, List.of(), extraDrop);
    }

    private static byte[] fabricModJson(
            String modId,
            String version,
            String env,
            Map<String, String> extraDepends,
            List<String> mixins,
            List<String> entryClasses) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        sb.append("  \"schemaVersion\": 1,\n");
        sb.append("  \"id\": \"").append(modId).append("\",\n");
        sb.append("  \"version\": \"").append(version).append("\",\n");
        sb.append("  \"name\": \"Worldline PD Probe (").append(modId).append(")\",\n");
        sb.append("  \"authors\": [\"Worldline\"],\n");
        sb.append("  \"license\": \"MIT\",\n");
        sb.append("  \"environment\": \"").append(env).append("\",\n");
        if (!entryClasses.isEmpty()) {
            sb.append("  \"entrypoints\": {\n    \"stationapi:event_bus\": [\n");
            for (int i = 0; i < entryClasses.size(); i++) {
                sb.append("      \"").append(entryClasses.get(i)).append("\"");
                sb.append(i + 1 < entryClasses.size() ? ",\n" : "\n");
            }
            sb.append("    ]\n  },\n");
        }
        if (!mixins.isEmpty()) {
            sb.append("  \"mixins\": [\n");
            for (int i = 0; i < mixins.size(); i++) {
                sb.append("    \"").append(mixins.get(i)).append("\"");
                sb.append(i + 1 < mixins.size() ? ",\n" : "\n");
            }
            sb.append("  ],\n");
        }
        sb.append("  \"depends\": {\n");
        sb.append("    \"fabricloader\": \">=0.19.3\",\n");
        sb.append("    \"minecraft\": \"1.0.0-beta.7.3\",\n");
        sb.append("    \"stationapi\": \">=2.0.0-alpha.6.5\"");
        for (Map.Entry<String, String> dep : extraDepends.entrySet()) {
            sb.append(",\n    \"").append(dep.getKey()).append("\": \"").append(dep.getValue()).append("\"");
        }
        sb.append("\n  }\n}\n");
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static String listenerHeader(String className) {
        return "package worldline.probe.pd.stationapi;\n\n"
                + "import java.lang.invoke.MethodHandles;\n"
                + "import net.mine_diver.unsafeevents.listener.EventListener;\n"
                + "import net.modificationstation.stationapi.api.mod.entrypoint.EntrypointManager;\n";
    }

    private static String collMod(
            String clsName, String blockId, String itemId, boolean hasBlock, boolean hasItem) {
        StringBuilder sb = new StringBuilder();
        sb.append(listenerHeader(clsName));
        if (hasBlock) {
            sb.append("import net.minecraft.class_15;\n");
            sb.append("import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n");
            sb.append("import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n");
        }
        if (hasItem) {
            sb.append("import net.modificationstation.stationapi.api.event.registry.ItemRegistryEvent;\n");
            sb.append("import net.modificationstation.stationapi.api.template.item.TemplateItem;\n");
        }
        sb.append("import net.modificationstation.stationapi.api.util.Identifier;\n\n");
        sb.append("public final class ").append(clsName).append(" {\n");
        sb.append("    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n");
        sb.append("    public ").append(clsName).append("() {}\n");
        if (hasBlock) {
            sb.append("    public static TemplateBlock block;\n");
            sb.append("    @EventListener\n");
            sb.append("    public void registerBlocks(BlockRegistryEvent event) {\n");
            sb.append("        block = new TemplateBlock(Identifier.of(\"").append(blockId)
                    .append("\"), class_15.field_983);\n");
            sb.append("    }\n");
        }
        if (hasItem) {
            sb.append("    public static TemplateItem item;\n");
            sb.append("    @EventListener\n");
            sb.append("    public void registerItems(ItemRegistryEvent event) {\n");
            sb.append("        item = new TemplateItem(Identifier.of(\"").append(itemId).append("\"));\n");
            sb.append("    }\n");
        }
        sb.append("}\n");
        return sb.toString();
    }

    private static String missingDepSource() {
        return listenerHeader("StapiMissingDepMod")
                + "import net.fabricmc.loader.api.FabricLoader;\n"
                + "import net.modificationstation.stationapi.api.event.init.InitFinishedEvent;\n\n"
                + "public final class StapiMissingDepMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiMissingDepMod() {}\n"
                + "    @EventListener\n"
                + "    public void onInit(InitFinishedEvent event) {\n"
                + "        if (!FabricLoader.getInstance().isModLoaded(\"worldline-pd-stapi-missing-core\")) {\n"
                + "            throw new IllegalStateException(\"Missing worldline-pd-stapi-missing-core\");\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    private static String orderCoreSource() {
        return listenerHeader("StapiOrderCoreMod")
                + "import net.minecraft.class_15;\n"
                + "import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n"
                + "import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiOrderCoreMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiOrderCoreMod() {}\n"
                + "    public static TemplateBlock coreBlock;\n"
                + "    @EventListener\n"
                + "    public void registerBlocks(BlockRegistryEvent event) {\n"
                + "        coreBlock = new TemplateBlock(Identifier.of(\"worldline_pd_stapi_order:core\"),\n"
                + "                class_15.field_983);\n"
                + "    }\n"
                + "}\n";
    }

    private static String orderDepSource() {
        return listenerHeader("StapiOrderDepMod")
                + "import net.minecraft.class_15;\n"
                + "import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n"
                + "import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiOrderDepMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiOrderDepMod() {}\n"
                + "    public static TemplateBlock depBlock;\n"
                + "    @EventListener\n"
                + "    public void registerBlocks(BlockRegistryEvent event) {\n"
                + "        int id = StapiOrderCoreMod.coreBlock.field_1915;\n"
                + "        if (id <= 0) { throw new IllegalStateException(\"Invalid core block\"); }\n"
                + "        depBlock = new TemplateBlock(Identifier.of(\"worldline_pd_stapi_order:dep\"),\n"
                + "                class_15.field_983);\n"
                + "    }\n"
                + "}\n";
    }

    private static String java17Source() {
        return listenerHeader("StapiJava17Mod")
                + "import net.modificationstation.stationapi.api.event.init.InitFinishedEvent;\n\n"
                + "public final class StapiJava17Mod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiJava17Mod() {}\n"
                + "    public record Marker(String id) {}\n"
                + "    @EventListener\n"
                + "    public void onInit(InitFinishedEvent event) {\n"
                + "        new Marker(\"java17\");\n"
                + "    }\n"
                + "}\n";
    }

    private static String recipeSource(String clsName, String itemIdentifier) {
        return listenerHeader(clsName)
                + "import net.minecraft.class_17;\n"
                + "import net.minecraft.class_31;\n"
                + "import net.minecraft.class_124;\n"
                + "import net.modificationstation.stationapi.api.event.recipe.RecipeRegisterEvent;\n"
                + "import net.modificationstation.stationapi.api.event.registry.ItemRegistryEvent;\n"
                + "import net.modificationstation.stationapi.api.recipe.CraftingRegistry;\n"
                + "import net.modificationstation.stationapi.api.recipe.SmeltingRegistry;\n"
                + "import net.modificationstation.stationapi.api.template.item.TemplateItem;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class " + clsName + " {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public " + clsName + "() {}\n"
                + "    public static TemplateItem item;\n"
                + "    @EventListener\n"
                + "    public void registerItems(ItemRegistryEvent event) {\n"
                + "        item = new TemplateItem(Identifier.of(\"" + itemIdentifier + "\"));\n"
                + "    }\n"
                + "    @EventListener\n"
                + "    public void registerRecipes(RecipeRegisterEvent event) {\n"
                + "        RecipeRegisterEvent.Vanilla t = RecipeRegisterEvent.Vanilla.fromType(event.recipeId);\n"
                + "        if (t == RecipeRegisterEvent.Vanilla.CRAFTING_SHAPED && item != null) {\n"
                + "            CraftingRegistry.addShapedRecipe(new class_31(item, 1),\n"
                + "                    \" # \", \"#X#\", \" # \",\n"
                + "                    Character.valueOf('#'), class_17.field_1948,\n"
                + "                    Character.valueOf('X'), class_124.field_403);\n"
                + "        } else if (t == RecipeRegisterEvent.Vanilla.SMELTING && item != null) {\n"
                + "            SmeltingRegistry.addSmeltingRecipe(class_17.field_1948.field_1915,\n"
                + "                    new class_31(item, 1));\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    private static String badTileEntitySource() {
        return ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import net.minecraft.class_8;\n"
                + "import net.minecraft.class_55;\n\n"
                + "public final class StapiBadBlockEntity extends class_55 {\n"
                + "    public int probeCounter = 42;\n"
                + "    public StapiBadBlockEntity() {}\n"
                + "    @Override public void method_1076() {}\n"
                + "    @Override public void method_1077(class_8 nbt) {\n"
                + "        super.method_1077(nbt);\n"
                + "        probeCounter = nbt.method_1027(\"missingCounterKey\");\n"
                + "    }\n"
                + "    @Override public void method_1078(class_8 nbt) {\n"
                + "        super.method_1078(nbt);\n"
                + "        nbt.method_1015(\"probeCounter\", probeCounter);\n"
                + "    }\n"
                + "}\n";
    }

    private static String badTileBlockSource() {
        return ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import net.minecraft.class_15;\n"
                + "import net.minecraft.class_55;\n"
                + "import net.modificationstation.stationapi.api.template.block.TemplateBlockWithEntity;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiBadTileBlock extends TemplateBlockWithEntity {\n"
                + "    public StapiBadTileBlock(Identifier id) {\n"
                + "        super(id, class_15.field_983);\n"
                + "        method_1587(1.5F);\n"
                + "    }\n"
                + "    @Override protected class_55 method_1251() { return new StapiBadBlockEntity(); }\n"
                + "}\n";
    }

    private static String badTileModSource() {
        return listenerHeader("StapiBadTileMod")
                + "import net.modificationstation.stationapi.api.event.block.entity.BlockEntityRegisterEvent;\n"
                + "import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiBadTileMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiBadTileMod() {}\n"
                + "    public static StapiBadTileBlock block;\n"
                + "    @EventListener\n"
                + "    public void registerBlocks(BlockRegistryEvent event) {\n"
                + "        block = new StapiBadTileBlock(Identifier.of(\"worldline_pd_stapi_bad_tile:block\"));\n"
                + "    }\n"
                + "    @EventListener\n"
                + "    public void registerBlockEntities(BlockEntityRegisterEvent event) {\n"
                + "        event.register(Identifier.of(\"worldline_pd_stapi_bad_tile:be\"),\n"
                + "                StapiBadBlockEntity.class);\n"
                + "    }\n"
                + "}\n";
    }

    private static String slowTickSource() {
        return listenerHeader("StapiSlowTickMod")
                + "import net.modificationstation.stationapi.api.event.tick.GameTickEvent;\n\n"
                + "public final class StapiSlowTickMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public static long deterministicSink;\n"
                + "    private long state = 0x574C504453544150L;\n"
                + "    public StapiSlowTickMod() {}\n"
                + "    @EventListener\n"
                + "    public void onTick(GameTickEvent.End event) {\n"
                + "        long x = state;\n"
                + "        for (int i = 0; i < 12000000; i++) {\n"
                + "            x = (x * 6364136223846793005L + 1442695040888963407L) ^ (long) i;\n"
                + "        }\n"
                + "        state = x;\n"
                + "        deterministicSink = x;\n"
                + "    }\n"
                + "}\n";
    }

    private static String worldgenSource() {
        return listenerHeader("StapiWorldgenMod")
                + "import net.minecraft.class_15;\n"
                + "import net.minecraft.class_17;\n"
                + "import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n"
                + "import net.modificationstation.stationapi.api.event.world.gen.WorldGenEvent;\n"
                + "import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiWorldgenMod {\n"
                + "    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n"
                + "    public StapiWorldgenMod() {}\n"
                + "    public static TemplateBlock oreBlock;\n"
                + "    @EventListener\n"
                + "    public void registerBlocks(BlockRegistryEvent event) {\n"
                + "        oreBlock = new TemplateBlock(Identifier.of(\"worldline_pd_stapi_worldgen:ore\"),\n"
                + "                class_15.field_983);\n"
                + "    }\n"
                + "    @EventListener\n"
                + "    public void decorate(WorldGenEvent.ChunkDecoration event) {\n"
                + "        if (oreBlock == null) { return; }\n"
                + "        int x = event.x + 7;\n"
                + "        int z = event.z + 7;\n"
                + "        int y = 32 + Math.floorMod(event.x * 31 + event.z * 17, 16);\n"
                + "        if (event.world.method_1776(x, y, z) == class_17.field_1945.field_1915) {\n"
                + "            event.world.method_200(x, y, z, oreBlock.field_1915);\n"
                + "        }\n"
                + "    }\n"
                + "}\n";
    }

    private static String mismatchSource(boolean clientExtra) {
        StringBuilder sb = new StringBuilder();
        sb.append(listenerHeader("StapiMismatchMod"))
                .append("import net.minecraft.class_15;\n")
                .append("import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n")
                .append("import net.modificationstation.stationapi.api.event.registry.ItemRegistryEvent;\n")
                .append("import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n")
                .append("import net.modificationstation.stationapi.api.template.item.TemplateItem;\n")
                .append("import net.modificationstation.stationapi.api.util.Identifier;\n\n")
                .append("public final class StapiMismatchMod {\n")
                .append("    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n")
                .append("    public StapiMismatchMod() {}\n")
                .append("    public static TemplateBlock block;\n")
                .append("    public static TemplateItem item;\n")
                .append("    @EventListener\n")
                .append("    public void registerBlocks(BlockRegistryEvent event) {\n");
        if (clientExtra) {
            sb.append("        new TemplateBlock(Identifier.of(\"worldline_pd_stapi_mismatch:client_pad\"),\n")
                    .append("                class_15.field_983);\n");
        }
        sb.append("        block = new TemplateBlock(\n")
                .append("                Identifier.of(\"worldline_pd_stapi_mismatch:mismatch_block\"),\n")
                .append("                class_15.field_983);\n")
                .append("    }\n")
                .append("    @EventListener\n")
                .append("    public void registerItems(ItemRegistryEvent event) {\n");
        if (clientExtra) {
            sb.append("        new TemplateItem(Identifier.of(\"worldline_pd_stapi_mismatch:client_pad_item\"));\n");
        }
        sb.append("        item = new TemplateItem(Identifier.of(\"worldline_pd_stapi_mismatch:mismatch_item\"));\n")
                .append("    }\n")
                .append("}\n");
        return sb.toString();
    }

    private static Map<String, String> shiftSources(String version, boolean shifted) {
        String teSrc = ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import net.minecraft.class_8;\n"
                + "import net.minecraft.class_55;\n\n"
                + "public final class StapiShiftBlockEntity extends class_55 {\n"
                + "    public int savedValue = 7;\n"
                + "    public StapiShiftBlockEntity() {}\n"
                + "    @Override public void method_1076() {}\n"
                + "    @Override public void method_1077(class_8 nbt) {\n"
                + "        super.method_1077(nbt);\n"
                + "        savedValue = nbt.method_1027(\"savedValue\");\n"
                + "    }\n"
                + "    @Override public void method_1078(class_8 nbt) {\n"
                + "        super.method_1078(nbt);\n"
                + "        nbt.method_1015(\"savedValue\", savedValue);\n"
                + "    }\n"
                + "}\n";
        String blockSrc = ""
                + "package worldline.probe.pd.stationapi;\n\n"
                + "import net.minecraft.class_15;\n"
                + "import net.minecraft.class_55;\n"
                + "import net.modificationstation.stationapi.api.template.block.TemplateBlockWithEntity;\n"
                + "import net.modificationstation.stationapi.api.util.Identifier;\n\n"
                + "public final class StapiShiftBlock extends TemplateBlockWithEntity {\n"
                + "    public StapiShiftBlock(Identifier id) {\n"
                + "        super(id, class_15.field_983);\n"
                + "        method_1587(1.5F);\n"
                + "    }\n"
                + "    @Override protected class_55 method_1251() { return new StapiShiftBlockEntity(); }\n"
                + "}\n";
        StringBuilder modSrc = new StringBuilder();
        modSrc.append(listenerHeader("StapiShiftMod"))
                .append("import net.minecraft.class_15;\n")
                .append("import net.modificationstation.stationapi.api.event.block.entity.")
                .append("BlockEntityRegisterEvent;\n")
                .append("import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;\n")
                .append("import net.modificationstation.stationapi.api.event.registry.ItemRegistryEvent;\n")
                .append("import net.modificationstation.stationapi.api.template.block.TemplateBlock;\n")
                .append("import net.modificationstation.stationapi.api.template.item.TemplateItem;\n")
                .append("import net.modificationstation.stationapi.api.util.Identifier;\n\n")
                .append("public final class StapiShiftMod {\n")
                .append("    static { EntrypointManager.registerLookup(MethodHandles.lookup()); }\n")
                .append("    public static final String VERSION = \"").append(version).append("\";\n")
                .append("    public StapiShiftMod() {}\n")
                .append("    public static StapiShiftBlock block;\n")
                .append("    public static TemplateItem item;\n")
                .append("    @EventListener\n")
                .append("    public void registerBlocks(BlockRegistryEvent event) {\n");
        if (shifted) {
            modSrc.append("        new TemplateBlock(Identifier.of(\"worldline_pd_stapi_shift:v2_pad_block\"),\n")
                    .append("                class_15.field_983);\n");
        }
        modSrc.append("        block = new StapiShiftBlock(\n")
                .append("                Identifier.of(\"worldline_pd_stapi_shift:shift_block\"));\n")
                .append("    }\n")
                .append("    @EventListener\n")
                .append("    public void registerItems(ItemRegistryEvent event) {\n");
        if (shifted) {
            modSrc.append("        new TemplateItem(Identifier.of(\"worldline_pd_stapi_shift:v2_pad_item\"));\n");
        }
        modSrc.append("        item = new TemplateItem(Identifier.of(\"worldline_pd_stapi_shift:shift_item\"));\n")
                .append("    }\n")
                .append("    @EventListener\n")
                .append("    public void registerBlockEntities(BlockEntityRegisterEvent event) {\n")
                .append("        event.register(Identifier.of(\"worldline_pd_stapi_shift:shift_te\"),\n")
                .append("                StapiShiftBlockEntity.class);\n")
                .append("    }\n")
                .append("}\n");
        return Map.of(
                PKG + "StapiShiftBlockEntity.java", teSrc,
                PKG + "StapiShiftBlock.java", blockSrc,
                PKG + "StapiShiftMod.java", modSrc.toString());
    }
}
