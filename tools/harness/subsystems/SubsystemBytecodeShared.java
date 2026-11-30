import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Extracts cross-side and server-side Beta 1.7.3 subsystems directly from official client and
 * dedicated-server JAR bytecode: {@code particle}, {@code sound}, {@code achievement-stat}, and
 * {@code server-periodic}.
 */
final class SubsystemBytecodeShared {
    private static final Set<String> SOUND_CALLS = Set.of(
            "playSoundEffect", "playSoundAtEntity", "playSound", "playSoundFX");
    private static final Set<String> VOICE_METHODS = Set.of(
            "getLivingSound", "getHurtSound", "getDeathSound");
    private static final Set<String> CLIENT_ONLY_STATS = Set.of(
            "startGameStat", "createWorldStat", "loadWorldStat", "joinMultiplayerStat", "leaveGameStat");
    private static final Set<String> PROTOCOL_SOUNDS = Set.of(
            "ambient.weather.thunder", "fire.ignite", "note.bassattack", "note.bd", "note.harp",
            "note.hat", "note.snare", "random.bow", "random.click", "random.door_close",
            "random.door_open", "random.explode", "random.fizz", "record.13", "record.cat",
            "tile.piston.in", "tile.piston.out");

    private SubsystemBytecodeShared() { }

    static void extractAll(
            Map<String, SubsystemClassFile.ClassInfo> clientClasses, SubsystemMappings clientMap,
            Map<String, SubsystemClassFile.ClassInfo> serverClasses, SubsystemMappings serverMap,
            Map<String, SubsystemExtractor.Item> out) {
        extractParticles(clientClasses, clientMap, serverClasses, serverMap, out);
        extractSounds(clientClasses, clientMap, serverClasses, serverMap, out);
        extractAchievementsAndStats(clientClasses, clientMap, out);
        extractServerPeriodic(serverClasses, serverMap, out);
    }

    private static void extractParticles(
            Map<String, SubsystemClassFile.ClassInfo> clientClasses, SubsystemMappings clientMap,
            Map<String, SubsystemClassFile.ClassInfo> serverClasses, SubsystemMappings serverMap,
            Map<String, SubsystemExtractor.Item> out) {
        for (SubsystemClassFile.ClassInfo cls : clientClasses.values()) {
            if (!clientMap.isSubclassOf(cls.name(), "net/minecraft/src/EntityFX", clientClasses)) continue;
            String simple = clientMap.simpleName(cls.name());
            SubsystemExtractor.put(out, "particle", "particle:fx." + simple,
                    clientMap.className(cls.name()), "rendering");
        }
        Map<String, String> names = new TreeMap<>();
        SubsystemClassFile.ClassInfo rg = clientClasses.get(clientMap.obfClass("net/minecraft/src/RenderGlobal"));
        if (rg != null) {
            for (SubsystemClassFile.MethodInfo m : rg.methods()) {
                if (!"spawnParticle".equals(clientMap.methodName(rg.name(), m.name(), m.desc(), clientClasses)))
                    continue;
                for (SubsystemClassFile.Insn insn : m.insns()) {
                    if (insn.strVal() != null && insn.strVal().matches("[a-z]+")) {
                        names.putIfAbsent(insn.strVal(), "net/minecraft/src/RenderGlobal#spawnParticle");
                    }
                }
            }
        }
        scanSpawnParticleCalls(clientClasses, clientMap, names);
        scanSpawnParticleCalls(serverClasses, serverMap, names);
        for (Map.Entry<String, String> e : names.entrySet()) {
            SubsystemExtractor.put(out, "particle", "particle:name." + e.getKey(), e.getValue(), "rendering");
        }
    }

    private static void scanSpawnParticleCalls(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, String> names) {
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            String owner = map.className(cls.name());
            for (SubsystemClassFile.MethodInfo m : cls.methods()) {
                String lastStr = null;
                for (SubsystemClassFile.Insn insn : m.insns()) {
                    if (insn.strVal() != null) lastStr = insn.strVal();
                    if (insn.isInvoke() && "spawnParticle".equals(
                            map.methodName(insn.owner(), insn.name(), insn.desc(), classes))) {
                        if (lastStr != null && lastStr.matches("[a-z]+")) {
                            names.putIfAbsent(lastStr, owner + "#"
                                    + map.methodName(cls.name(), m.name(), m.desc(), classes));
                        }
                    }
                }
            }
        }
    }

    private static void extractSounds(
            Map<String, SubsystemClassFile.ClassInfo> clientClasses, SubsystemMappings clientMap,
            Map<String, SubsystemClassFile.ClassInfo> serverClasses, SubsystemMappings serverMap,
            Map<String, SubsystemExtractor.Item> out) {
        Map<String, String> sounds = new TreeMap<>();
        scanSoundSide(clientClasses, clientMap, sounds);
        scanSoundSide(serverClasses, serverMap, sounds);
        SubsystemClassFile.ClassInfo sm = clientClasses.get(clientMap.obfClass("net/minecraft/src/SoundManager"));
        if (sm != null) {
            for (SubsystemClassFile.MethodInfo m : sm.methods()) {
                if ("playRandomMusicIfReady".equals(clientMap.methodName(sm.name(), m.name(), m.desc(),
                        clientClasses))) {
                    sounds.putIfAbsent("music.background",
                            "net/minecraft/src/SoundManager#playRandomMusicIfReady");
                }
            }
        }
        for (Map.Entry<String, String> e : sounds.entrySet()) {
            String domain = PROTOCOL_SOUNDS.contains(e.getKey()) ? "protocol" : "client-simulation";
            SubsystemExtractor.put(out, "sound", "sound:" + e.getKey(), e.getValue(), domain);
        }
    }

    private static void scanSoundSide(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, String> sounds) {
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            String named = map.className(cls.name());
            if (!named.startsWith("net/minecraft/")) continue;
            for (SubsystemClassFile.MethodInfo m : cls.methods()) {
                String mname = map.methodName(cls.name(), m.name(), m.desc(), classes);
                scanMethodSounds(cls, named, m, mname, classes, map, sounds);
            }
        }
    }

    private static void scanMethodSounds(SubsystemClassFile.ClassInfo cls, String named,
            SubsystemClassFile.MethodInfo m, String mname,
            Map<String, SubsystemClassFile.ClassInfo> classes, SubsystemMappings map,
            Map<String, String> sounds) {
        List<String> methodStrings = new ArrayList<>();
        boolean callsSound = false;
        String prevStr = null;
        for (SubsystemClassFile.Insn insn : m.insns()) {
            if (insn.strVal() != null) {
                prevStr = insn.strVal();
                methodStrings.add(prevStr);
            }
            if (!insn.isInvoke()) continue;
            String calleeOwner = map.className(insn.owner());
            String calleeName = map.methodName(insn.owner(), insn.name(), insn.desc(), classes);
            if (SOUND_CALLS.contains(calleeName)) {
                callsSound = true;
                if (prevStr != null && isSoundLiteral(prevStr)) putFirst(sounds, prevStr, named + "#" + mname);
            }
            if ("<init>".equals(calleeName) && prevStr != null) {
                if (calleeOwner.startsWith("net/minecraft/src/StepSound") && prevStr.matches("[a-z]+")) {
                    putFirst(sounds, "step." + prevStr, named + "#" + mname);
                } else if ("net/minecraft/src/ItemRecord".equals(calleeOwner) && prevStr.matches("[a-z0-9]+")) {
                    putFirst(sounds, "record." + prevStr, named + "#" + mname);
                }
            }
        }
        if (VOICE_METHODS.contains(mname) || named.startsWith("net/minecraft/src/StepSound")) {
            for (String s : methodStrings) {
                if (isSoundLiteral(s)) putFirst(sounds, s, named + "#" + mname);
            }
        }
        int noteIdx = methodStrings.indexOf("note.");
        if (callsSound && noteIdx > 0) {
            for (String s : methodStrings.subList(0, noteIdx)) {
                if (s.matches("[a-z]+")) putFirst(sounds, "note." + s, named + "#" + mname);
            }
        }
    }

    private static void putFirst(Map<String, String> map, String key, String value) {
        map.merge(key, value, (a, b) -> a.compareTo(b) <= 0 ? a : b);
    }

    private static boolean isSoundLiteral(String s) {
        return s.matches("[a-z]+\\.[a-z0-9_]+(\\.[a-z0-9_]+)?")
                && !s.startsWith("tile.") || s.startsWith("tile.piston.");
    }

    private static void extractAchievementsAndStats(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        SubsystemClassFile.ClassInfo al = classes.get(map.obfClass("net/minecraft/src/AchievementList"));
        if (al != null) {
            for (SubsystemClassFile.FieldInfo f : al.fields()) {
                if (!"Lnet/minecraft/src/Achievement;".equals(map.descToNamed(f.desc()))) continue;
                String name = map.fieldName(al.name(), f.name(), f.desc(), classes);
                String domain = "openInventory".equals(name) ? "client-simulation" : "protocol";
                SubsystemExtractor.put(out, "achievement-stat", "achievement:" + name,
                        "net/minecraft/src/AchievementList#" + name, domain);
            }
        }
        SubsystemClassFile.ClassInfo sl = classes.get(map.obfClass("net/minecraft/src/StatList"));
        if (sl == null) return;
        for (SubsystemClassFile.FieldInfo f : sl.fields()) {
            String desc = map.descToNamed(f.desc());
            String name = map.fieldName(sl.name(), f.name(), f.desc(), classes);
            if ("Lnet/minecraft/src/StatBase;".equals(desc)) {
                String domain = CLIENT_ONLY_STATS.contains(name) ? "client-simulation" : "protocol";
                SubsystemExtractor.put(out, "achievement-stat", "stat:" + name,
                        "net/minecraft/src/StatList#" + name, domain);
            } else if ("[Lnet/minecraft/src/StatBase;".equals(desc)) {
                SubsystemExtractor.put(out, "achievement-stat", "stat-array:" + name,
                        "net/minecraft/src/StatList#" + name, "protocol");
            }
        }
    }

    private static void extractServerPeriodic(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        verifyServerLoop(classes, map, out);
        Set<String> entityClasses = new TreeSet<>();
        for (SubsystemClassFile.ClassInfo cls : classes.values()) {
            String named = map.className(cls.name());
            String simple = map.simpleName(cls.name());
            for (SubsystemClassFile.MethodInfo m : cls.methods()) {
                String mname = map.methodName(cls.name(), m.name(), m.desc(), classes);
                String mdesc = map.descToNamed(m.desc());
                if ("updateTick".equals(mname)
                        && "(Lnet/minecraft/src/World;IIILjava/util/Random;)V".equals(mdesc)
                        && map.isSubclassOf(cls.name(), "net/minecraft/src/Block", classes)) {
                    SubsystemExtractor.put(out, "server-periodic", "periodic:block." + simple,
                            named + "#updateTick", "server-simulation");
                }
                if ("updateEntity".equals(mname) && "()V".equals(mdesc)
                        && map.isSubclassOf(cls.name(), "net/minecraft/src/TileEntity", classes)) {
                    SubsystemExtractor.put(out, "server-periodic", "periodic:tile." + simple,
                            named + "#updateEntity", "server-simulation");
                }
                if (("onUpdate".equals(mname) || "onLivingUpdate".equals(mname)) && "()V".equals(mdesc)
                        && (named.equals("net/minecraft/src/Entity")
                                || map.isSubclassOf(cls.name(), "net/minecraft/src/Entity", classes))) {
                    entityClasses.add(named);
                }
            }
        }
        for (String named : entityClasses) {
            String simple = named.substring(named.lastIndexOf('/') + 1);
            SubsystemExtractor.put(out, "server-periodic", "periodic:entity." + simple,
                    named + "#onUpdate", "server-simulation");
        }
    }

    private static void verifyServerLoop(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out) {
        addLoopCall(classes, map, out, "net/minecraft/server/MinecraftServer", "doTick",
                "Packet4UpdateTime", "time-broadcast", "protocol");
        addLoopCall(classes, map, out, "net/minecraft/server/MinecraftServer", "doTick",
                "func_6156_d", "lighting-budget-drain", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/server/MinecraftServer", "doTick",
                "updateTrackedEntities", "entity-tracker-sync", "protocol");
        addLoopCall(classes, map, out, "net/minecraft/server/MinecraftServer", "doTick",
                "onTick", "player-chunk-manager", "protocol");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "updateWeather", "weather-cycle", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "isAllPlayersFullyAsleep", "sleep-night-skip", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "performSleepSpawning", "sleep-monster-interrupt", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "performSpawning", "natural-mob-spawning", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "func_361_a", "chunk-unload-queue", "saves");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "calculateSkylightSubtracted", "day-night-skylight", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "saveWorld", "periodic-autosave", "saves");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "tick",
                "TickUpdates", "scheduled-block-ticks", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "doRandomUpdateTicks",
                "addLightningBolt", "thunder-lightning-strike", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "doRandomUpdateTicks",
                "getEnableSnow", "snow-and-ice-formation", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/World", "doRandomUpdateTicks",
                "updateTick", "random-block-ticks", "server-simulation");
        addLoopCall(classes, map, out, "net/minecraft/src/ServerConfigurationManager",
                "sendPlayerToOtherDimension", "setExitLocation", "nether-portal-linking", "server-simulation");
    }

    private static void addLoopCall(Map<String, SubsystemClassFile.ClassInfo> classes,
            SubsystemMappings map, Map<String, SubsystemExtractor.Item> out,
            String ownerNamed, String methodNamed, String targetToken, String id, String domain) {
        SubsystemClassFile.ClassInfo cls = classes.get(map.obfClass(ownerNamed));
        if (cls == null) return;
        for (SubsystemClassFile.MethodInfo m : cls.methods()) {
            if (!methodNamed.equals(map.methodName(cls.name(), m.name(), m.desc(), classes))) continue;
            for (SubsystemClassFile.Insn insn : m.insns()) {
                boolean hit = (insn.op() == SubsystemClassFile.OP_NEW
                                && map.simpleName(insn.owner()).equals(targetToken))
                        || (insn.isInvoke() && map.methodName(insn.owner(), insn.name(), insn.desc(), classes)
                                .equals(targetToken));
                if (hit) {
                    SubsystemExtractor.put(out, "server-periodic", "periodic:loop." + id,
                            ownerNamed + "#" + methodNamed + "->" + targetToken, domain);
                    return;
                }
            }
        }
    }
}
