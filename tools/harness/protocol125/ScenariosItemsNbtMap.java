import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Item damage, GZIP NBT, equipment broadcast ({@code 0x05} {@code Packet5PlayerInventory}), dyed
 * wool, potions, stack split/merge, and filled map updates ({@code 0x83}
 * {@code Packet131MapData}).
 */
final class ScenariosItemsNbtMap {
  private ScenariosItemsNbtMap() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-items-damage-nbt-equipment-map", "items-nbt",
            ScenariosItemsNbtMap::itemsNbtAndMap));
  }

  private static Protocol29Scenario.Outcome itemsNbtAndMap(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ItemObs", "ItemAct"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "items-nbt", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-items-damage-nbt-equipment-map\n");
      try (Protocol29Client obs = Protocol29Client.connect(srv.port(), 5000);
          Protocol29Client act = Protocol29Client.connect(srv.port(), 5000)) {
        obs.loginAndSync("ItemObs", srv.port(), 0, false);
        act.loginAndSync("ItemAct", srv.port(), 0, false);

        // 1) Enchanted weapons/tools/armor (GZIP NBT roundtrip on 0x67) + damaged items
        Protocol29Packet.ItemSlot sword = Protocol29WireWrite.enchantedItem(276, 1, 25, 16, 5);
        Protocol29Packet.ItemSlot bow = Protocol29WireWrite.enchantedItem(261, 1, 10, 48, 4);
        Protocol29Packet.ItemSlot pick = Protocol29WireWrite.enchantedItem(278, 1, 500, 32, 3);
        Protocol29Packet.ItemSlot chest = Protocol29WireWrite.enchantedItem(311, 1, 120, 0, 4);
        Protocol29Packet.ItemSlot redWool = Protocol29WireWrite.plainItem(35, 16, 14);
        Protocol29Packet.ItemSlot potion = Protocol29WireWrite.plainItem(373, 1, 16385);
        Protocol29Packet.ItemSlot map = Protocol29WireWrite.plainItem(358, 1, 0);

        Protocol29Helpers.giveHotbar(act, 0, sword);
        Protocol29Helpers.giveHotbar(act, 1, bow);
        Protocol29Helpers.giveHotbar(act, 2, pick);
        Protocol29Helpers.giveHotbar(act, 3, chest);
        Protocol29Helpers.giveHotbar(act, 4, redWool);
        Protocol29Helpers.giveHotbar(act, 5, potion);
        Protocol29Helpers.giveHotbar(act, 6, map);

        verifySetSlotNbt(act, 36, sword);
        verifySetSlotNbt(act, 37, bow);
        verifySetSlotNbt(act, 38, pick);
        verifySetSlotNbt(act, 39, chest);
        trace.append("nbt_0x67=sword(276:25:").append(sword.nbtRawSha.substring(0, 12))
            .append("),bow(261:10:").append(bow.nbtRawSha.substring(0, 12))
            .append("),pick(278:500:").append(pick.nbtRawSha.substring(0, 12))
            .append("),chest(311:120:").append(chest.nbtRawSha.substring(0, 12)).append(")\n");

        // 2) Held-item & armor equipment broadcast 0x05 Packet5PlayerInventory to observer
        Protocol29WireWrite.sendHeldItem(act.out(), 0);
        Protocol29Packet eqHand = obs.readUntil(
            p -> p.id == 0x05 && p.intAt(0) == act.entityId && p.intAt(1) == 0
                && p.intAt(2) == 276 && p.intAt(3) == 25,
            5000, "PlayerInventory 0x05 held enchanted sword");
        Protocol29Helpers.switchGameMode(srv, act, "ItemAct", 0);
        // Move Diamond Chestplate from hotbar slot 39 -> armor chest slot 6 (ContainerPlayer)
        Protocol29Helpers.movePair(act, 0, 39, chest, 6, 1);
        Protocol29Packet eqArmor = obs.readUntil(
            p -> p.id == 0x05 && p.intAt(0) == act.entityId && p.intAt(1) == 3
                && p.intAt(2) == 311 && p.intAt(3) == 120,
            5000, "PlayerInventory 0x05 armor chestplate");
        trace.append("equip_0x05=slot0:").append(eqHand.intAt(2)).append(':').append(eqHand.intAt(3))
            .append(" slot3:").append(eqArmor.intAt(2)).append(':').append(eqArmor.intAt(3))
            .append('\n');

        // 3) Drop damaged tool, dyed wool, and splash potion -> verify 0x15 item/count/damage
        Protocol29WireWrite.sendHeldItem(act.out(), 2);
        Protocol29WireWrite.sendBlockDig(act.out(), 4, 0, 0, 0, 0);
        obs.readUntil(p -> p.id == 0x15 && p.intAt(1) == 278 && p.intAt(3) == 500,
            5000, "Damaged pickaxe PickupSpawn 0x15");
        Protocol29WireWrite.sendHeldItem(act.out(), 4);
        Protocol29WireWrite.sendBlockDig(act.out(), 4, 0, 0, 0, 0);
        obs.readUntil(p -> p.id == 0x15 && p.intAt(1) == 35 && p.intAt(3) == 14,
            5000, "Dyed red wool PickupSpawn 0x15");
        Protocol29WireWrite.sendHeldItem(act.out(), 5);
        Protocol29WireWrite.sendBlockDig(act.out(), 4, 0, 0, 0, 0);
        obs.readUntil(p -> p.id == 0x15 && p.intAt(1) == 373 && p.intAt(3) == 16385,
            5000, "Potion PickupSpawn 0x15");
        trace.append("drops_0x15=pick(278:500),wool(35:14),potion(373:16385)\n");

        // 4) Stack split (right-click) and merge in survival inventory on remaining 15 red wool
        Protocol29Packet.ItemSlot wool15 = Protocol29WireWrite.plainItem(35, 15, 14);
        Protocol29Packet.ItemSlot wool8 = Protocol29WireWrite.plainItem(35, 8, 14);
        Protocol29Helpers.clickAccept(act, 0, 40, 1, 10, false, wool15); // pick 8, leave 7
        Protocol29Helpers.clickAccept(act, 0, 9, 0, 11, false, Protocol29Packet.ItemSlot.empty());
        Protocol29Helpers.clickAccept(act, 0, 9, 0, 12, false, wool8);
        Protocol29Helpers.clickAccept(act, 0, 40, 0, 13, false,
            Protocol29WireWrite.plainItem(35, 7, 14)); // merge 8+7 -> 15
        trace.append("stack_ops=split(15->8+7),merge(8+7->15)\n");

        // 5) Filled Map 0x83 Packet131MapData: hold map in slot 6 -> observe pixels(0) + icon(1)
        Protocol29WireWrite.sendHeldItem(act.out(), 6);
        Protocol29Packet mapPixels = act.findOrRead(
            p -> p.id == 0x83 && p.intAt(0) == 358 && p.intAt(1) == 0
                && p.bytes.length >= 3 && p.bytes[0] == 0,
            8000, "MapData 0x83 pixel strip");
        Protocol29Packet mapIcons = act.findOrRead(
            p -> p.id == 0x83 && p.intAt(0) == 358 && p.intAt(1) == 0
                && p.bytes.length >= 4 && p.bytes[0] == 1,
            8000, "MapData 0x83 player icon");
        trace.append("map_0x83=item:358 map:0 pixel_strip_len_ge_3:")
            .append(mapPixels.bytes.length >= 3)
            .append(" icon_type1_len:").append(mapIcons.bytes.length).append('\n');

        act.disconnect("Quitting");
        obs.disconnect("Quitting");
      }
      String sig = "nbt=4items,equip0x05=hand+armor,drops=pick+wool+potion,splitMerge=ok,map0x83=0+1";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static void verifySetSlotNbt(Protocol29Client cli, int slot,
      Protocol29Packet.ItemSlot expected) throws Exception {
    Protocol29Packet pkt = cli.findOrRead(
        p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == slot
            && p.items.get(0).itemId == expected.itemId
            && expected.nbtRawSha.equals(p.items.get(0).nbtRawSha),
        5000, "SetSlot 0x67 NBT slot=" + slot);
    Protocol29Scenario.require(pkt.items.get(0).damage == expected.damage,
        "damage mismatch on slot " + slot);
  }
}
