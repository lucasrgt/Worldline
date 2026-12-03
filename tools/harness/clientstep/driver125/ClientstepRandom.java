package net.minecraft.src;

import java.util.HashMap;
import java.util.Map;
import java.util.Random;

/**
 * Seeded replacement for every no-arg {@code new java.util.Random()} in Minecraft 1.2.5 client
 * classes (rewritten by ClientstepRewriter). Refuses any unlisted site fail-closed.
 */
public final class ClientstepRandom {
  private static final Map<String, String> ROLES = new HashMap<String, String>();
  private static final String DISPLAY =
      method("@m:net/minecraft/src/World:randomDisplayUpdates:(III)V");
  private static ClientstepScript script;
  private static int worlds;
  private static int distWorlds;
  private static long displayCalls;

  static {
    role("@c:net/minecraft/src/World", "world");
    role("@c:net/minecraft/src/Entity", "entity");
    role("@c:net/minecraft/src/BlockChest", "block");
    role("@c:net/minecraft/src/BlockFurnace", "block");
    role("@c:net/minecraft/src/BlockDispenser", "block");
    role("@c:net/minecraft/src/BlockBrewingStand", "block");
    role("@c:net/minecraft/src/Item", "-1");
    role("@c:net/minecraft/src/TileEntityDispenser", "-2");
    role("@c:net/minecraft/src/Explosion", "-3");
    role("@c:net/minecraft/src/EffectRenderer", "-4");
    role("@c:net/minecraft/src/EntityRenderer", "-5");
    role("@c:net/minecraft/src/GuiIngame", "-6");
    role("@c:net/minecraft/src/Teleporter", "-7");
    role("@c:net/minecraft/src/ContainerEnchantment", "-8");
    role("@c:net/minecraft/src/EnchantmentHelper", "-9");
    role("@c:net/minecraft/src/TileEntityEnchantmentTable", "-10");
    String[] zeros = {
        "@c:net/minecraft/src/SoundManager",
        "@c:net/minecraft/src/SoundPool",
        "@c:net/minecraft/src/NoiseGeneratorPerlin",
        "@c:net/minecraft/src/MapGenBase",
        "@c:net/minecraft/src/MapGenStronghold",
        "@c:net/minecraft/src/WorldGenBigTree",
        "@c:net/minecraft/src/RenderItem",
        "@c:net/minecraft/src/RenderEnderman",
        "@c:net/minecraft/src/RenderPainting",
        "@c:net/minecraft/src/FontRenderer",
        "@c:net/minecraft/src/GuiMainMenu",
        "@c:net/minecraft/src/GuiCreateWorld",
        "@c:net/minecraft/src/GuiAchievements",
        "@c:net/minecraft/src/GuiEnchantment",
        "@c:net/minecraft/src/EnchantmentNameParts",
        "@c:net/minecraft/src/Particle",
        "@c:net/minecraft/src/NetClientHandler",
        "@c:net/minecraft/src/CanvasIsomPreview"};
    for (String zero : zeros) {
      role(zero, "0");
    }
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
    if (script == null) {
      throw new IllegalStateException("1.2.5 Random created before script: " + type);
    }
    String role = ROLES.get(type);
    if (role == null) {
      throw new IllegalStateException(
          "unseeded 1.2.5 Random site " + type + "." + method + " #" + ordinal);
    }
    return new Random(seed(owner, role, method, ordinal));
  }

  public static Random createMod(Object owner, String type, String method, int ordinal) {
    Long base = script != null && script.modded
        ? Long.valueOf(script.modSeed) : ClientstepLoaderHooks.modSeed();
    ClientstepScript.require(base != null,
        "1.2.5 mod Random needs mod-seed or loader.mod-seed: " + type + "." + method + " #" + ordinal);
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

  private static long seed(Object owner, String role, String method, int ordinal) {
    if ("world".equals(role)) {
      if (method.equals(DISPLAY)) {
        return script.displaySeed + displayCalls++;
      }
      ClientstepScript.require(method.equals("<init>") && (ordinal == 0 || ordinal == 1),
          "unexpected World Random site " + method + " #" + ordinal);
      return ordinal == 0 ? script.distSeed + distWorlds++ : script.randSeed + worlds++;
    }
    if ("entity".equals(role)) {
      return script.entitySeed + ((Entity) owner).entityId;
    }
    if ("block".equals(role)) {
      return script.containerSeed + ((Block) owner).blockID;
    }
    return "0".equals(role) ? 0L : script.containerSeed + Long.parseLong(role);
  }

  private static void role(String marker, String role) {
    ROLES.put(marker.substring(3), role);
  }

  private static String method(String marker) {
    return marker.substring(marker.indexOf(':', 3) + 1, marker.lastIndexOf(':'));
  }
}
