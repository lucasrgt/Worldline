import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Extracts client-only Beta 1.7.3 subsystems directly from the official client JAR bytecode:
 * {@code gui-screen}, {@code game-setting}, {@code renderer}, {@code texture-fx}, {@code overlay},
 * and {@code client-file}.
 */
final class SubsystemBytecodeClient {
    private static final Set<String> PROTOCOL_GUIS = Set.of(
            "GuiChat", "GuiConnectFailed", "GuiConnecting", "GuiDownloadTerrain",
            "GuiEditSign", "GuiMultiplayer", "GuiSleepMP");
    private static final Set<String> RENDER_OPTIONS = Set.of(
            "RENDER_DISTANCE", "VIEW_BOBBING", "ANAGLYPH", "ADVANCED_OPENGL",
            "FRAMERATE_LIMIT", "GRAPHICS", "AMBIENT_OCCLUSION", "GUI_SCALE");
    private static final Set<String> FILE_CTORS = Set.of(
            "java/io/File", "java/io/FileInputStream", "java/io/FileOutputStream",
            "java/io/FileReader", "java/io/FileWriter", "java/io/RandomAccessFile");
    private static final Set<String> KNOWN_FILE_CLASSES = Set.of(
            "net/minecraft/client/Minecraft", "net/minecraft/src/GameSettings",
            "net/minecraft/src/SaveHandler", "net/minecraft/src/SaveFormatOld",
            "net/minecraft/src/SaveOldDir", "net/minecraft/src/SaveConverterMcRegion",
            "net/minecraft/src/RegionFile", "net/minecraft/src/RegionFileCache",
            "net/minecraft/src/ChunkLoader", "net/minecraft/src/MapStorage",
            "net/minecraft/src/StatFileWriter", "net/minecraft/src/StatsSyncher",
            "net/minecraft/src/TexturePackList", "net/minecraft/src/TexturePackCustom",
            "net/minecraft/src/GuiTexturePacks", "net/minecraft/src/ScreenShotHelper",
            "net/minecraft/src/ThreadDownloadResources");

    private SubsystemBytecodeClient() { }

    static void extractAll(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        extractGuiScreens(classes, map, out);
        extractGameSettings(classes, map, out);
        extractRenderers(classes, map, out);
        extractTextureFx(classes, map, out);
        extractOverlays(classes, map, out);
        extractClientFiles(classes, map, out);
    }

    private static void extractGuiScreens(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            if (!map.isSubclassOf(cls.name(), "net/minecraft/src/GuiScreen", classes)) continue;
            String simple = map.simpleName(cls.name());
            String domain = PROTOCOL_GUIS.contains(simple) ? "protocol" : "rendering";
            SubsystemExtractor.put(out, "gui-screen", "gui:" + simple, map.className(cls.name()), domain);
        }
    }

    private static void extractGameSettings(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        SubsystemClassFile.ClassInfo enumOpts = classes.get(map.obfClass("net/minecraft/src/EnumOptions"));
        if (enumOpts != null) {
            for (SubsystemClassFile.FieldInfo f : enumOpts.fields()) {
                if ((f.access() & SubsystemClassFile.ACC_ENUM) == 0) continue;
                String name = map.fieldName(enumOpts.name(), f.name(), f.desc(), classes);
                String domain = RENDER_OPTIONS.contains(name) ? "rendering" : "client-simulation";
                SubsystemExtractor.put(out, "game-setting",
                        "setting:option." + name.toLowerCase(Locale.ROOT),
                        "net/minecraft/src/EnumOptions#" + name, domain);
            }
        }
        SubsystemClassFile.ClassInfo gs = classes.get(map.obfClass("net/minecraft/src/GameSettings"));
        if (gs == null) return;
        for (SubsystemClassFile.FieldInfo f : gs.fields()) {
            String namedDesc = map.descToNamed(f.desc());
            String fname = map.fieldName(gs.name(), f.name(), f.desc(), classes);
            if ("Lnet/minecraft/src/KeyBinding;".equals(namedDesc)) {
                SubsystemExtractor.put(out, "game-setting", "setting:key." + fname,
                        "net/minecraft/src/GameSettings#" + fname, "client-simulation");
            } else if ("Ljava/lang/String;".equals(namedDesc)
                    && (f.access() & SubsystemClassFile.ACC_STATIC) == 0) {
                SubsystemExtractor.put(out, "game-setting", "setting:file." + fname,
                        "net/minecraft/src/GameSettings#" + fname, "client-simulation");
            }
        }
        SubsystemClassFile.ClassInfo mc = classes.get(map.obfClass("net/minecraft/client/Minecraft"));
        if (mc == null) return;
        for (SubsystemClassFile.MethodInfo m : mc.methods()) {
            if (!"runTick".equals(map.methodName(mc.name(), m.name(), m.desc(), classes))) continue;
            for (SubsystemClassFile.Insn insn : m.insns()) {
                if (insn.op() != SubsystemClassFile.OP_PUTFIELD) continue;
                if (!"net/minecraft/src/GameSettings".equals(map.className(insn.owner()))) continue;
                if (!"Z".equals(insn.desc())) continue;
                String fname = map.fieldName(insn.owner(), insn.name(), insn.desc(), classes);
                SubsystemExtractor.put(out, "game-setting", "setting:toggle." + fname,
                        "net/minecraft/src/GameSettings#" + fname, "rendering");
            }
        }
    }

    private static void extractRenderers(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            String named = map.className(cls.name());
            if (!named.startsWith("net/minecraft/")) continue;
            String simple = map.simpleName(cls.name());
            if (simple.contains("$")) continue;
            if (simple.startsWith("Render") || simple.contains("Renderer")) {
                SubsystemExtractor.put(out, "renderer", "renderer:" + simple, named, "rendering");
            }
        }
        SubsystemClassFile.ClassInfo rb = classes.get(map.obfClass("net/minecraft/src/RenderBlocks"));
        if (rb == null) return;
        for (SubsystemClassFile.MethodInfo m : rb.methods()) {
            if (!"renderBlockByRenderType".equals(map.methodName(rb.name(), m.name(), m.desc(), classes)))
                continue;
            Map<Integer, String> dispatch = new TreeMap<>();
            List<SubsystemClassFile.Insn> insns = m.insns();
            Integer pending = null;
            for (int i = 0; i < insns.size(); i++) {
                SubsystemClassFile.Insn insn = insns.get(i);
                if (insn.op() == SubsystemClassFile.OP_IFNE) {
                    pending = 0;
                } else if (insn.op() == SubsystemClassFile.OP_IF_ICMPNE
                        && i > 0 && insns.get(i - 1).isIntConst()) {
                    pending = insns.get(i - 1).intVal();
                } else if (insn.isInvoke() && pending != null
                        && "net/minecraft/src/RenderBlocks".equals(map.className(insn.owner()))) {
                    String mname = map.methodName(insn.owner(), insn.name(), insn.desc(), classes);
                    dispatch.putIfAbsent(pending, mname);
                    pending = null;
                }
            }
            for (Map.Entry<Integer, String> e : dispatch.entrySet()) {
                String id = String.format(Locale.ROOT, "renderer:block-type-%02d", e.getKey());
                SubsystemExtractor.put(out, "renderer", id,
                        "net/minecraft/src/RenderBlocks#" + e.getValue(), "rendering");
            }
        }
    }

    private static void extractTextureFx(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            if (!map.isSubclassOf(cls.name(), "net/minecraft/src/TextureFX", classes)) continue;
            String simple = map.simpleName(cls.name());
            SubsystemExtractor.put(out, "texture-fx", "texture-fx:" + simple,
                    map.className(cls.name()), "rendering");
        }
    }

    private static void extractOverlays(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        addDirectOverlay(classes, map, out, "net/minecraft/src/GuiIngame", "renderVignette", "vignette");
        addDirectOverlay(classes, map, out, "net/minecraft/src/GuiIngame", "renderPumpkinBlur", "pumpkin-blur");
        addDirectOverlay(classes, map, out, "net/minecraft/src/GuiIngame", "renderPortalOverlay", "portal-nausea");
        addDirectOverlay(classes, map, out, "net/minecraft/src/ItemRenderer",
                "renderFireInFirstPerson", "first-person-fire");
        addDirectOverlay(classes, map, out, "net/minecraft/src/ItemRenderer",
                "renderInsideOfBlock", "suffocation-in-wall");
        addDirectOverlay(classes, map, out, "net/minecraft/src/ItemRenderer",
                "renderWarpedTextureOverlay", "underwater-texture");
        addDirectOverlay(classes, map, out, "net/minecraft/src/ItemRenderer",
                "renderItemInFirstPerson", "first-person-hand");
        addDirectOverlay(classes, map, out, "net/minecraft/src/EntityRenderer",
                "hurtCameraEffect", "hurt-camera-tilt");
        addDirectOverlay(classes, map, out, "net/minecraft/src/EntityRenderer",
                "setupViewBobbing", "view-bobbing");
        addDirectOverlay(classes, map, out, "net/minecraft/src/EntityRenderer",
                "renderRainSnow", "weather-precipitation");
        addDirectOverlay(classes, map, out, "net/minecraft/src/EntityRenderer", "setupFog", "fog-and-liquid-tint");
        addDirectOverlay(classes, map, out, "net/minecraft/src/GuiAchievement",
                "updateAchievementWindow", "achievement-toast");
        addDirectOverlay(classes, map, out, "net/minecraft/src/RenderGlobal",
                "drawBlockBreaking", "block-break-cracks");
        addDirectOverlay(classes, map, out, "net/minecraft/src/RenderGlobal",
                "drawSelectionBox", "block-selection-outline");
        extractGuiIngameSections(classes, map, out);
        extractAnaglyphOverlay(classes, map, out);
    }

    private static void extractGuiIngameSections(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        SubsystemClassFile.ClassInfo gi = classes.get(map.obfClass("net/minecraft/src/GuiIngame"));
        if (gi == null) return;
        for (SubsystemClassFile.MethodInfo m : gi.methods()) {
            if (!"renderGameOverlay".equals(map.methodName(gi.name(), m.name(), m.desc(), classes))) continue;
            Set<String> tokens = methodTokens(m, map, classes);
            checkSection(out, tokens, "/gui/gui.png", "hotbar", "GuiIngame#renderGameOverlay[hotbar]");
            checkSection(out, tokens, "/gui/icons.png", "crosshair", "GuiIngame#renderGameOverlay[crosshair]");
            checkSection(out, tokens, "field:heartsLife", "hearts-hud", "GuiIngame#renderGameOverlay[hearts]");
            checkSection(out, tokens, "call:getPlayerArmorValue", "armor-hud", "GuiIngame#renderGameOverlay[armor]");
            checkSection(out, tokens, "field:air", "air-bubbles-hud", "GuiIngame#renderGameOverlay[bubbles]");
            checkSection(out, tokens, "call:func_22060_M", "sleep-fade", "GuiIngame#renderGameOverlay[sleep-fade]");
            checkSection(out, tokens, "field:showDebugInfo", "f3-debug-hud", "GuiIngame#renderGameOverlay[f3-debug]");
            checkSection(out, tokens, "field:recordPlayingUpFor", "record-banner",
                    "GuiIngame#renderGameOverlay[record]");
            checkSection(out, tokens, "field:chatMessageList", "chat-hud", "GuiIngame#renderGameOverlay[chat]");
        }
    }

    private static void extractAnaglyphOverlay(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        SubsystemClassFile.ClassInfo er = classes.get(map.obfClass("net/minecraft/src/EntityRenderer"));
        if (er == null) return;
        for (SubsystemClassFile.MethodInfo m : er.methods()) {
            if (!"renderWorld".equals(map.methodName(er.name(), m.name(), m.desc(), classes))) continue;
            if (methodTokens(m, map, classes).contains("field:anaglyph")) {
                SubsystemExtractor.put(out, "overlay", "overlay:anaglyph-3d",
                        "net/minecraft/src/EntityRenderer#renderWorld[anaglyph]", "rendering");
            }
        }
    }

    private static void addDirectOverlay(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out,
            String ownerNamed, String methodNamed, String id) {
        SubsystemClassFile.ClassInfo cls = classes.get(map.obfClass(ownerNamed));
        if (cls == null) return;
        for (SubsystemClassFile.MethodInfo m : cls.methods()) {
            if (methodNamed.equals(map.methodName(cls.name(), m.name(), m.desc(), classes))) {
                SubsystemExtractor.put(out, "overlay", "overlay:" + id, ownerNamed + "#" + methodNamed, "rendering");
                return;
            }
        }
    }

    private static void checkSection(Map<String, SubsystemExtractor.Item> out, Set<String> tokens,
            String marker, String id, String member) {
        if (tokens.contains(marker)) {
            SubsystemExtractor.put(out, "overlay", "overlay:" + id, "net/minecraft/src/" + member, "rendering");
        }
    }

    private static Set<String> methodTokens(SubsystemClassFile.MethodInfo m, SubsystemMappings map,
            Map<String, SubsystemClassFile.ClassInfo> classes) {
        Set<String> tokens = new HashSet<>();
        for (SubsystemClassFile.Insn insn : m.insns()) {
            if (insn.strVal() != null) tokens.add(insn.strVal());
            if (insn.isField())
                tokens.add("field:" + map.fieldName(insn.owner(), insn.name(), insn.desc(), classes));
            if (insn.isInvoke())
                tokens.add("call:" + map.methodName(insn.owner(), insn.name(), insn.desc(), classes));
        }
        return tokens;
    }

    private static void extractClientFiles(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        Map<String, List<String>> fileLitsByClass = new HashMap<>();
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            String named = map.className(cls.name());
            if (!named.startsWith("net/minecraft/") || named.startsWith("net/minecraft/isom/")) continue;
            if (named.endsWith("CanvasIsomPreview")) continue;
            for (SubsystemClassFile.MethodInfo m : cls.methods()) {
                boolean hasFileIo = false;
                List<String> lits = new ArrayList<>();
                for (SubsystemClassFile.Insn insn : m.insns()) {
                    if (insn.op() == SubsystemClassFile.OP_NEW && FILE_CTORS.contains(insn.owner())) hasFileIo = true;
                    if (insn.strVal() != null) lits.add(insn.strVal());
                }
                if (hasFileIo) fileLitsByClass.computeIfAbsent(named, k -> new ArrayList<>()).addAll(lits);
            }
        }
        registerClientFiles(fileLitsByClass, out);
    }

    private static void registerClientFiles(Map<String, List<String>> byClass,
            Map<String, SubsystemExtractor.Item> out) {
        addFileIf(byClass, out, "net/minecraft/client/Minecraft", "Library/Application Support/",
                "app-dir", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/client/Minecraft", "saves", "saves-dir", "saves");
        addFileIf(byClass, out, "net/minecraft/src/GameSettings", "options.txt", "options.txt", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "level.dat", "level.dat", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "level.dat_old", "level.dat_old", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "level.dat_new", "level.dat_new", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "session.lock", "session.lock", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "DIM-1", "dim-nether-dir", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "players", "players-dir", "saves");
        addFileIf(byClass, out, "net/minecraft/src/SaveHandler", "data", "world-data-dir", "saves");
        addFileIf(byClass, out, "net/minecraft/src/RegionFileCache", ".mcr", "region-mcr", "saves");
        addFileIf(byClass, out, "net/minecraft/src/ChunkLoader", "tmp_chunk.dat", "legacy-alpha-chunk", "saves");
        addFileIf(byClass, out, "net/minecraft/src/MapStorage", "idcounts", "map-data-dat", "saves");
        addFileIf(byClass, out, "net/minecraft/src/StatFileWriter", "stats", "stats-dir", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/src/StatsSyncher", "stats_", "stats-user-dat", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/src/TexturePackList", "texturepacks",
                "texturepacks-dir", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/src/ScreenShotHelper", "screenshots",
                "screenshots-dir", "client-simulation");
        addFileIf(byClass, out, "net/minecraft/src/ThreadDownloadResources", "resources/",
                "resources-dir", "client-simulation");
        for (String owner : byClass.keySet()) {
            if (KNOWN_FILE_CLASSES.contains(owner)) continue;
            String simple = owner.substring(owner.lastIndexOf('/') + 1);
            SubsystemExtractor.put(out, "client-file", "file:extra." + simple, owner, "client-simulation");
        }
    }

    private static void addFileIf(Map<String, List<String>> byClass, Map<String, SubsystemExtractor.Item> out,
            String owner, String lit, String id, String domain) {
        List<String> lits = byClass.get(owner);
        if (lits != null && lits.stream().anyMatch(s -> s.contains(lit))) {
            SubsystemExtractor.put(out, "client-file", "file:" + id, owner + "[" + lit + "]", domain);
        }
    }
}
