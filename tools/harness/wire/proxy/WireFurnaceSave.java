import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;

/** Inspects the stopped server's real McRegion file using the saves oracle's NBT reader. */
final class WireFurnaceSave {
  private record Stack(int id, int count, int damage) {}

  static long verify(Path world, String phase, Path report) throws IOException {
    var region = RegionInspector.inspect(world.resolve("region/r.0.0.mcr"), new SchemaCollector());
    var chunk = region.chunks().stream().filter(c -> c.cx() == 0 && c.cz() == 0).findFirst()
        .orElseThrow(() -> new IOException("missing furnace chunk in " + world));
    var root = (NbtModel.CompoundTag) chunk.nbt().value();
    var level = (NbtModel.CompoundTag) root.get("Level");
    var tiles = (NbtModel.ListTag) level.get("TileEntities");
    for (var tag : tiles.elements()) {
      var tile = (NbtModel.CompoundTag) tag;
      if (integer(tile, "x") == 9 && integer(tile, "y") == 70 && integer(tile, "z") == 8) {
        if (!"Furnace".equals(((NbtModel.StringTag) tile.get("id")).value()))
          throw new IOException("wrong tile at furnace position in " + world);
        long time = levelTime(world);
        int burn = check(tile, phase, time, inventory(world), report);
        return Math.addExact(time, burn);
      }
    }
    throw new IOException("missing saved furnace in " + world);
  }

  static long levelTime(Path world) throws IOException {
    var root = (NbtModel.CompoundTag) NbtModel.parseAndVerify(
        NbtModel.gunzip(Files.readAllBytes(world.resolve("level.dat")))).value();
    var data = (NbtModel.CompoundTag) root.get("Data");
    return ((NbtModel.LongTag) data.get("Time")).value();
  }

  private static Map<Integer, Stack> inventory(Path world) throws IOException {
    var file = world.resolve("players/WirePlayer.dat");
    var player = (NbtModel.CompoundTag) NbtModel.parseAndVerify(NbtModel.gunzip(Files.readAllBytes(file))).value();
    return slots((NbtModel.ListTag) player.get("Inventory"));
  }

  private static Map<Integer, Stack> slots(NbtModel.ListTag items) throws IOException {
    var slots = new TreeMap<Integer, Stack>();
    for (var tag : items.elements()) {
      var item = (NbtModel.CompoundTag) tag;
      int slot = Byte.toUnsignedInt(((NbtModel.ByteTag) item.get("Slot")).value());
      var stack = new Stack(((NbtModel.ShortTag) item.get("id")).value(),
          ((NbtModel.ByteTag) item.get("Count")).value(), ((NbtModel.ShortTag) item.get("Damage")).value());
      if (slots.put(slot, stack) != null) throw new IOException("duplicate slot " + slot);
    }
    return slots;
  }

  private static int check(NbtModel.CompoundTag tile, String phase, long time,
      Map<Integer, Stack> inventory, Path report) throws IOException {
    int cook = ((NbtModel.ShortTag) tile.get("CookTime")).value();
    int burn = ((NbtModel.ShortTag) tile.get("BurnTime")).value();
    var slots = slots((NbtModel.ListTag) tile.get("Items"));
    int playerIngots = 0;
    for (var stack : inventory.values()) {
      if (stack.id() == 265) {
        if (stack.damage() != 0) throw new IOException("unexpected damage on player ingot");
        playerIngots += stack.count();
      }
    }
    Files.writeString(report, "Time=" + time + " CookTime=" + cook + " BurnTime=" + burn
        + " slots=" + slots + " playerIngots=" + playerIngots + " inventory=" + inventory + "\n");
    boolean valid = switch (phase) {
      case "load" -> cook >= 30 && cook < 200 && burn > 0 && slots.equals(Map.of(0, new Stack(15, 1, 0)));
      case "continue" -> cook == 0 && slots.equals(Map.of(2, new Stack(265, 1, 0)));
      case "collect" -> cook == 0 && slots.isEmpty();
      default -> throw new IllegalArgumentException(phase);
    };
    if (!valid || playerIngots != (phase.equals("collect") ? 1 : 0))
      throw new IOException("unexpected persisted furnace for " + phase + ": " + report);
    return burn;
  }

  private static int integer(NbtModel.CompoundTag tag, String key) {
    return ((NbtModel.IntTag) tag.get(key)).value();
  }

  private WireFurnaceSave() {}
}
