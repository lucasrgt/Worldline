import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** Shared polling-based scenario helpers for Protocol 29 mod-surface scenarios (Java 8). */
final class Protocol29Helpers {
  private static int eggSeq = 0;

  private Protocol29Helpers() {
  }

  static Protocol29Packet findOrReadSince(Protocol29Client cli, int fromIdx,
      Predicate<Protocol29Packet> match, int timeoutMs, String what) throws IOException {
    for (int i = fromIdx; i < cli.received().size(); i++) {
      Protocol29Packet p = cli.received().get(i);
      if (match.test(p)) {
        return p;
      }
    }
    return cli.readUntil(match, timeoutMs, what);
  }

  static void killSurvival(Protocol29Client cli) throws IOException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (System.nanoTime() < deadline) {
      Protocol29WireWrite.sendChat(cli.out(), "/kill");
      long stepEnd = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(500);
      while (System.nanoTime() < stepEnd) {
        try {
          Protocol29Packet p = cli.readNext(100);
          if (p == null) {
            throw new IOException("EOF waiting for /kill death");
          }
          if (p.id == 0x08 && p.intAt(0) <= 0) {
            return;
          }
        } catch (java.net.SocketTimeoutException ignored) {
          Protocol29WireWrite.sendFlying(cli.out(), true);
        }
      }
    }
    throw new IOException("timed out waiting for Death 0x08 hp<=0 after /kill");
  }

  static void awaitChunk(Protocol29Client cli, int blockX, int blockZ) throws IOException {
    final int cx = blockX >> 4;
    final int cz = blockZ >> 4;
    for (Protocol29Packet p : cli.received()) {
      if (p.id == 0x33 && p.intAt(0) == cx && p.intAt(1) == cz) {
        return;
      }
    }
    // EntityPlayerMP.onUpdateEntity(true) dequeues one chunk from loadedChunks per 0x0A packet.
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
    long nextFly = System.nanoTime();
    while (System.nanoTime() < deadline) {
      long now = System.nanoTime();
      if (now >= nextFly) {
        Protocol29WireWrite.sendFlying(cli.out(), true);
        nextFly = now + TimeUnit.MILLISECONDS.toNanos(40);
      }
      try {
        Protocol29Packet p = cli.readNext(45);
        if (p == null) {
          throw new IOException("EOF waiting for MapChunk 0x33 (" + cx + "," + cz + ")");
        }
        if (p.id == 0x33 && p.intAt(0) == cx && p.intAt(1) == cz) {
          return;
        }
      } catch (java.net.SocketTimeoutException ignored) {
      }
    }
    throw new IOException("timed out waiting for MapChunk 0x33 (" + cx + "," + cz + ")");
  }

  static void giveHotbar(Protocol29Client cli, int hotbarIdx, Protocol29Packet.ItemSlot item)
      throws IOException {
    Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 36 + hotbarIdx, item);
  }

  static void placeBlock(Protocol29Client cli, int hotbarIdx, Protocol29Packet.ItemSlot item,
      int supportX, int supportY, int supportZ, int face, int expectBlockId) throws IOException {
    int bx = supportX + (face == 4 ? -1 : face == 5 ? 1 : 0);
    int by = supportY + (face == 0 ? -1 : face == 1 ? 1 : 0);
    int bz = supportZ + (face == 2 ? -1 : face == 3 ? 1 : 0);
    Protocol29WireWrite.sendHeldItem(cli.out(), hotbarIdx);
    Protocol29WireWrite.sendPlace(cli.out(), supportX, supportY, supportZ, face, item);
    if (expectBlockId >= 0) {
      cli.readUntil(p -> p.id == 0x35 && p.intAt(0) == bx && p.intAt(1) == by
          && p.intAt(2) == bz && p.intAt(3) == expectBlockId,
          5000, "BlockChange " + expectBlockId + " at " + bx + "," + by + "," + bz);
    }
  }

  static void clickAccept(Protocol29Client cli, int win, int slot, int btn, int action,
      boolean shift, Protocol29Packet.ItemSlot expected) throws IOException {
    Protocol29WireWrite.sendWindowClick(cli.out(), win, slot, btn, action, shift, expected);
    Protocol29Packet tx = cli.readUntil(
        p -> p.id == 0x6A && p.intAt(0) == win && p.intAt(1) == action,
        5000, "Transaction win=" + win + " action=" + action);
    Protocol29Scenario.require(tx.flag,
        "window click rejected win=" + win + " slot=" + slot + " action=" + action);
  }

  static void movePair(Protocol29Client cli, int win, int fromSlot, Protocol29Packet.ItemSlot item,
      int toSlot, int firstAction) throws IOException {
    clickAccept(cli, win, fromSlot, 0, firstAction, false, item);
    clickAccept(cli, win, toSlot, 0, firstAction + 1, false, Protocol29Packet.ItemSlot.empty());
  }

  /** Moves the player incrementally in legal <= 4-block steps using C2S 0x0B PlayerPosition. */
  static void moveTo(Protocol29Client cli, double tx, double ty, double tz, boolean onGround)
      throws IOException {
    while (true) {
      double dx = tx - cli.posX;
      double dy = ty - cli.posY;
      double dz = tz - cli.posZ;
      double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
      if (dist <= 0.001D) {
        break;
      }
      double step = Math.min(dist, 4.0D);
      cli.posX += dx * (step / dist);
      cli.posY += dy * (step / dist);
      cli.stance = cli.posY + 1.62D;
      cli.posZ += dz * (step / dist);
      Protocol29WireExtra.sendPosition(cli.out(), cli.posX, cli.posY, cli.stance, cli.posZ,
          onGround);
    }
  }

  static void switchGameMode(Protocol29Server srv, Protocol29Client cli, String user, int mode)
      throws Exception {
    srv.command("gamemode " + user + " " + mode);
    cli.readUntil(p -> p.id == 0x46 && p.intAt(0) == 3 && p.intAt(1) == mode,
        5000, "GameState gamemode=" + mode);
  }

  /** Polls ticks with 0x0A flying packets until {@code ticks} server ticks elapse (via chat fence). */
  static void driveFlying(Protocol29Client cli, int count, boolean onGround) throws IOException {
    for (int i = 0; i < count; i++) {
      Protocol29WireWrite.sendFlying(cli.out(), onGround);
    }
  }

  /** Consumes an edible/drinkable item held in {@code hotbarIdx} until EntityStatus 9 arrives. */
  static void consumeHeldItem(Protocol29Client cli, int hotbarIdx, Protocol29Packet.ItemSlot item)
      throws IOException {
    Protocol29WireWrite.sendHeldItem(cli.out(), hotbarIdx);
    Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, item);
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
    long nextFly = System.nanoTime();
    while (System.nanoTime() < deadline) {
      long now = System.nanoTime();
      if (now >= nextFly) {
        Protocol29WireWrite.sendFlying(cli.out(), true);
        nextFly = now + TimeUnit.MILLISECONDS.toNanos(25);
      }
      try {
        Protocol29Packet p = cli.readNext(30);
        if (p == null) {
          throw new IOException("EOF while consuming item " + item.itemId);
        }
        if (p.id == 0x26 && p.intAt(0) == cli.entityId && p.intAt(1) == 9) {
          return;
        }
      } catch (java.net.SocketTimeoutException ignored) {
      }
    }
    throw new IOException("timed out waiting for EntityStatus(9) consuming item " + item.itemId);
  }

  /** Spawns a mob via spawn egg (synced via 0x67 SetSlot, zero chat spam) and returns 0x18. */
  static Protocol29Packet spawnEgg(Protocol29Client cli, int hotbarIdx, int mobType,
      int gx, int groundY, int gz) throws IOException {
    int cnt = ((eggSeq++) % 62) + 2; // unique stackSize guarantees 0x67 diff every call
    Protocol29Packet.ItemSlot egg = Protocol29WireWrite.plainItem(383, cnt, mobType);
    int slot = 36 + hotbarIdx;
    Protocol29WireWrite.sendCreativeSetSlot(cli.out(), slot, egg);
    cli.readUntil(p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == slot
        && p.items.get(0).itemId == 383 && p.items.get(0).count == cnt
        && p.items.get(0).damage == mobType,
        5000, "Egg SetSlot 0x67 type=" + mobType);
    Protocol29WireWrite.sendHeldItem(cli.out(), hotbarIdx);
    Protocol29WireWrite.sendPlace(cli.out(), gx, groundY, gz, 1, egg);
    final int ex = gx * 32 + 16;
    final int ez = gz * 32 + 16;
    return cli.readUntil(
        p -> p.id == 0x18 && p.intAt(1) == mobType
            && Math.abs(p.intAt(2) - ex) <= 96 && Math.abs(p.intAt(4) - ez) <= 96,
        5000, "MobSpawn type=" + mobType);
  }
}
