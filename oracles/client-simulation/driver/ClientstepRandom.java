package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Seeded replacement for every no-arg {@code new java.util.Random()} in client game classes
 * (ClientstepRewriter rewrites each site into {@code create}). The seed depends only on the role
 * of the declaring class, never on time:
 * <ul>
 * <li>World constructors: site 0 (distHashCounter's throwaway generator) dist-seed + n, site 1
 * (World.rand) rand-seed + n, where n counts worlds constructed before (0 for the overworld);
 * <li>World.randomDisplayUpdates (a fresh generator per call in vanilla): display-seed + calls;
 * <li>Entity: entity-seed + entityId; BlockChest, BlockFurnace, BlockDispenser: container-seed +
 * blockID; Item.itemRand: container-seed - 1; TileEntityDispenser: - 2; Explosion: - 3;
 * EffectRenderer: - 4; EntityRenderer: - 5; GuiIngame: - 6; Teleporter: - 7;
 * <li>generators that are reseeded before use or only feed audio and rendering: 0.
 * </ul>
 * Any other site is refused, so a new source of randomness cannot slip in unseeded.
 */
public final class ClientstepRandom {
  private static final Map<String, String> ROLES = new HashMap<>();
  private static final String DISPLAY = method("@m:net/minecraft/src/World:randomDisplayUpdates:(III)V");
  private static ClientstepScript script;
  private static int worlds, distWorlds;
  private static long displayCalls;

  static {
    role("@c:net/minecraft/src/World", "world");
    role("@c:net/minecraft/src/Entity", "entity");
    role("@c:net/minecraft/src/BlockChest", "block");
    role("@c:net/minecraft/src/BlockFurnace", "block");
    role("@c:net/minecraft/src/BlockDispenser", "block");
    role("@c:net/minecraft/src/Item", "-1");
    role("@c:net/minecraft/src/TileEntityDispenser", "-2");
    role("@c:net/minecraft/src/Explosion", "-3");
    role("@c:net/minecraft/src/EffectRenderer", "-4");
    role("@c:net/minecraft/src/EntityRenderer", "-5");
    role("@c:net/minecraft/src/GuiIngame", "-6");
    role("@c:net/minecraft/src/Teleporter", "-7");
    for (String zero : new String[] {"@c:net/minecraft/src/SoundManager", "@c:net/minecraft/src/SoundPool",
        "@c:net/minecraft/src/NoiseGeneratorPerlin", "@c:net/minecraft/src/NoiseGenerator2",
        "@c:net/minecraft/src/MapGenBase", "@c:net/minecraft/src/WorldGenBigTree",
        "@c:net/minecraft/src/RenderItem", "@c:net/minecraft/src/RenderPainting",
        "@c:net/minecraft/src/GuiMainMenu", "@c:net/minecraft/src/Particle",
        "@c:net/minecraft/src/NetClientHandler", "@c:net/minecraft/src/GuiCreateWorld",
        "@c:net/minecraft/src/GuiAchievements", "@c:net/minecraft/src/CanvasIsomPreview"})
      role(zero, "0");
  }

  private ClientstepRandom() {
  }

  static void configure(ClientstepScript value) {
    script = value;
  }

  static long displayCalls() {
    return displayCalls;
  }

  public static Random create(Object owner, String type, String method, int ordinal) {
    if (script == null)
      throw new IllegalStateException("game Random created before the client script: " + type);
    String role = ROLES.get(type);
    if (role == null)
      throw new IllegalStateException("unseeded Random site " + type + "." + method + " #" + ordinal);
    return new Random(seed(owner, role, method, ordinal, type));
  }

  public static Random createMod(Object owner, String type, String method, int ordinal) {
    Long base = script != null && script.modded
        ? Long.valueOf(script.modSeed) : ClientstepLoaderHooks.modSeed();
    ClientstepScript.require(base != null,
        "mod Random needs mod-seed or loader.mod-seed: " + type + "." + method + " #" + ordinal);
    return new Random(base.longValue() + fnv64(type + "#" + method) + ordinal);
  }

  private static long fnv64(String text) {
    long hash = 0xcbf29ce484222325L;
    for (int i = 0; i < text.length(); i++) {
      hash ^= text.charAt(i);
      hash *= 0x100000001b3L;
    }
    return hash;
  }

  private static long seed(Object owner, String role, String method, int ordinal, String type) {
    switch (role) {
      case "world":
        if (method.equals(DISPLAY))
          return script.displaySeed + displayCalls++;
        ClientstepScript.require(method.equals("<init>") && (ordinal == 0 || ordinal == 1),
            "unexpected World Random site " + method + " #" + ordinal);
        return ordinal == 0 ? script.distSeed + distWorlds++ : script.randSeed + worlds++;
      case "entity":
        return script.entitySeed + ((Entity) owner).entityId;
      case "block":
        return script.containerSeed + ((Block) owner).blockID;
      default:
        return role.equals("0") ? 0L : script.containerSeed + Long.parseLong(role);
    }
  }

  private static void role(String marker, String role) {
    ROLES.put(marker.substring(3), role);
  }

  private static String method(String marker) {
    return marker.substring(marker.indexOf(':', 3) + 1, marker.lastIndexOf(':'));
  }
}
