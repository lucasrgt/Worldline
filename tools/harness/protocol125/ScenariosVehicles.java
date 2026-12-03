import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/**
 * Protocol 29 {@code 0x17} VehicleSpawn (all vehicle, projectile, and falling-block types),
 * {@code 0x19} EntityPainting, {@code 0x27} AttachEntity (Minecart/Boat/Pig riding & dismount),
 * {@code 0x29}/{@code 0x2A} potion effects + milk removal, and Eye of Ender signal ({@code 0x17}
 * type 72 in a structures-enabled DEFAULT world).
 */
final class ScenariosVehicles {
  private ScenariosVehicles() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Arrays.asList(
        new Protocol29Scenario.Spec("p29-entity-vehicles-projectiles-painting", "entities",
            ScenariosVehicles::vehiclesProjectilesPainting),
        new Protocol29Scenario.Spec("p29-entity-eye-of-ender-signal", "entities",
            ScenariosVehicles::eyeOfEnderSignal));
  }

  private static Protocol29Scenario.Outcome vehiclesProjectilesPainting(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.spawnAnimals = true;
    cfg.ops = new String[] {"ProtoVeh"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-vpp", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-vehicles-projectiles-painting\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoVeh", srv.port(), 0, false);
        int fx = cli.floorX(), fz = cli.floorZ();

        // 1) Minecart types 10/11/12 + Boat type 1 + AttachEntity 0x27 mount/ride/dismount
        Protocol29Packet.ItemSlot rail = Protocol29WireWrite.plainItem(66, 8, 0);
        Protocol29Packet.ItemSlot c0 = Protocol29WireWrite.plainItem(328, 1, 0);
        Protocol29Packet.ItemSlot c1 = Protocol29WireWrite.plainItem(342, 1, 0);
        Protocol29Packet.ItemSlot c2 = Protocol29WireWrite.plainItem(343, 1, 0);
        Protocol29Packet.ItemSlot boat = Protocol29WireWrite.plainItem(333, 1, 0);
        Protocol29Packet.ItemSlot pigEgg = Protocol29WireWrite.plainItem(383, 1, 90);
        Protocol29Packet.ItemSlot saddle = Protocol29WireWrite.plainItem(329, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, rail);
        Protocol29Helpers.giveHotbar(cli, 1, c0);
        Protocol29Helpers.giveHotbar(cli, 2, c1);
        Protocol29Helpers.giveHotbar(cli, 3, c2);
        Protocol29Helpers.giveHotbar(cli, 4, boat);
        Protocol29Helpers.giveHotbar(cli, 5, pigEgg);
        Protocol29Helpers.giveHotbar(cli, 6, saddle);
        cli.chatFence("VEH_SET1");

        Protocol29Helpers.placeBlock(cli, 0, rail, fx + 2, 3, fz - 1, 1, 66);
        Protocol29Helpers.placeBlock(cli, 0, rail, fx + 2, 3, fz, 1, 66);
        Protocol29Helpers.placeBlock(cli, 0, rail, fx + 2, 3, fz + 1, 1, 66);
        int cart0Eid = placeVehicle(cli, 1, c0, fx + 2, 4, fz - 1, 10);
        placeVehicle(cli, 2, c1, fx + 2, 4, fz, 11);
        placeVehicle(cli, 3, c2, fx + 2, 4, fz + 1, 12);

        // Boat (type 1): look steeply down at block (fx-2, 3, fz) so ItemBoat raycast hits ground
        cli.lookAt(90.0f, 65.0f);
        Protocol29WireWrite.sendHeldItem(cli.out(), 4);
        Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, boat);
        Protocol29Packet boatPkt = cli.readUntil(
            p -> p.id == 0x17 && p.intAt(1) == 1, 5000, "Boat VehicleSpawn 0x17");
        int boatEid = boatPkt.intAt(0);

        // AttachEntity 0x27: Minecart + riding movement 0x0D(-999,-999), Boat, and Saddled Pig
        mountRideDismount(cli, cart0Eid, true);
        mountRideDismount(cli, boatEid, false);
        Protocol29Packet pig = Protocol29Helpers.spawnEgg(cli, 5, 90, fx + 1, 3, fz + 2);
        int pigEid = pig.intAt(0);
        Protocol29WireWrite.sendHeldItem(cli.out(), 6);
        Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, pigEid, 0);
        cli.readUntil(p -> p.id == 0x28 && p.intAt(0) == pigEid && p.strAt(0).contains("16:0=1"),
            5000, "Pig saddled 0x28");
        mountRideDismount(cli, pigEid, false);
        trace.append("vehicles_0x17=boat:1,carts:10|11|12\n")
            .append("attach_0x27=cart(ride+dismount),boat(mount+dismount),pig(mount+dismount)\n");

        // 2) EntityPainting 0x19 on a 3x3 cobble wall + FallingSand types 70/71/74
        Protocol29Packet.ItemSlot cob = Protocol29WireWrite.plainItem(4, 16, 0);
        Protocol29Packet.ItemSlot paint = Protocol29WireWrite.plainItem(321, 1, 0);
        Protocol29Packet.ItemSlot sand = Protocol29WireWrite.plainItem(12, 1, 0);
        Protocol29Packet.ItemSlot gravel = Protocol29WireWrite.plainItem(13, 1, 0);
        Protocol29Packet.ItemSlot degg = Protocol29WireWrite.plainItem(122, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, cob);
        Protocol29Helpers.giveHotbar(cli, 1, paint);
        Protocol29Helpers.giveHotbar(cli, 2, sand);
        Protocol29Helpers.giveHotbar(cli, 3, gravel);
        Protocol29Helpers.giveHotbar(cli, 4, degg);
        cli.chatFence("VEH_SET2");

        int wx = fx + 3, wz = fz - 3;
        for (int dy = 0; dy < 3; dy++) {
          for (int dz = -1; dz <= 1; dz++) {
            Protocol29Helpers.placeBlock(cli, 0, cob, wx, 3 + dy, wz + dz, 1, 4);
          }
        }
        Protocol29WireWrite.sendHeldItem(cli.out(), 1);
        Protocol29WireWrite.sendPlace(cli.out(), wx, 5, wz, 4, paint);
        Protocol29Packet pnt = cli.readUntil(p -> p.id == 0x19, 5000, "EntityPainting 0x19");
        Protocol29Scenario.require(!pnt.strAt(0).isEmpty() && pnt.intAt(4) == 1,
            "unexpected painting 0x19: title=" + pnt.strAt(0) + " dir=" + pnt.intAt(4));
        trace.append("painting_0x19=dir:1 has_title:true\n");

        // Attach Sand(12), Gravel(13), DragonEgg(122) to side face at y=6 over air -> 70/71/74
        placeFalling(cli, 2, sand, wx, 6, wz - 1, 4, 70);
        placeFalling(cli, 3, gravel, wx, 6, wz, 4, 71);
        placeFalling(cli, 4, degg, wx, 6, wz + 1, 4, 74);
        trace.append("falling_0x17=sand:70,gravel:71,dragonegg:74\n");

        // 3) Projectiles: Snowball(61), Egg(62), ExpBottle(75), FishingFloat(90), EnderPearl(65),
        //    SplashPotion(73) + 0x29 EntityEffect + Milk -> 0x2A RemoveEntityEffect,
        //    SmallFireball(64) via Dispenser + FireCharge(385), PrimedTnt(50)
        cli.lookAt(0.0f, -15.0f);
        throwProj(cli, 0, Protocol29WireWrite.plainItem(332, 1, 0), 61);
        throwProj(cli, 1, Protocol29WireWrite.plainItem(344, 1, 0), 62);
        throwProj(cli, 3, Protocol29WireWrite.plainItem(384, 1, 0), 75);
        throwProj(cli, 4, Protocol29WireWrite.plainItem(346, 1, 0), 90);
        // ItemEnderPearl refuses Creative mode (ItemEnderPearl.java:10); throw straight down in
        // Survival, wait for landing 0x0D teleport, and echo 0x0D so hasMoved stays true!
        Protocol29Packet.ItemSlot pearl = Protocol29WireWrite.plainItem(368, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 2, pearl);
        cli.readUntil(p -> p.id == 0x67 && p.intAt(1) == 38 && p.items.get(0).itemId == 368,
            5000, "EnderPearl SetSlot 0x67");
        cli.lookAt(0.0f, 85.0f);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoVeh", 0);
        int markPearl = cli.received().size();
        Protocol29WireWrite.sendHeldItem(cli.out(), 2);
        Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, pearl);
        Protocol29Helpers.findOrReadSince(cli, markPearl, p -> p.id == 0x17 && p.intAt(1) == 65,
            5000, "EnderPearl type=65");
        Protocol29Helpers.findOrReadSince(cli, markPearl, p -> p.id == 0x0D,
            5000, "EnderPearl landing 0x0D");
        cli.echoPosition(true);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoVeh", 1);

        // Splash Swiftness (373:1:16386) thrown straight down -> 0x17(73, th=16386) + 0x29(eff=1)
        cli.lookAt(0.0f, 89.0f);
        Protocol29Packet.ItemSlot splash = Protocol29WireWrite.plainItem(373, 1, 16386);
        Protocol29Packet.ItemSlot milk = Protocol29WireWrite.plainItem(335, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 5, splash);
        Protocol29Helpers.giveHotbar(cli, 6, milk);
        cli.chatFence("POTION_READY");
        Protocol29WireWrite.sendHeldItem(cli.out(), 5);
        Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, splash);
        Protocol29Packet potPkt = cli.readUntil(
            p -> p.id == 0x17 && p.intAt(1) == 73 && p.intAt(5) == 16386,
            5000, "SplashPotion VehicleSpawn 0x17");
        Protocol29Packet effAdd = cli.findOrRead(
            p -> p.id == 0x29 && p.intAt(0) == cli.entityId && p.intAt(1) == 1,
            5000, "EntityEffect 0x29 Swiftness");
        Protocol29Helpers.consumeHeldItem(cli, 6, milk);
        Protocol29Packet effRem = cli.findOrRead(
            p -> p.id == 0x2A && p.intAt(0) == cli.entityId && p.intAt(1) == 1,
            5000, "RemoveEntityEffect 0x2A Swiftness");
        trace.append("projectiles_0x17=snow:61,egg:62,pearl:65,expbottle:75,hook:90,")
            .append("potion:73(dmg:").append(potPkt.intAt(5)).append(")\n")
            .append("effects=add_0x29(eff:").append(effAdd.intAt(1))
            .append(")->milk->rem_0x2A(eff:").append(effRem.intAt(1)).append(")\n");

        // Dispenser + FireCharge(385) -> SmallFireball(64); TNT(46) + RedstoneTorch(76) -> 50
        Protocol29Packet.ItemSlot disp = Protocol29WireWrite.plainItem(23, 1, 0);
        Protocol29Packet.ItemSlot fchg = Protocol29WireWrite.plainItem(385, 2, 0);
        Protocol29Packet.ItemSlot rtorch = Protocol29WireWrite.plainItem(76, 4, 0);
        Protocol29Packet.ItemSlot tnt = Protocol29WireWrite.plainItem(46, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, disp);
        Protocol29Helpers.giveHotbar(cli, 1, fchg);
        Protocol29Helpers.giveHotbar(cli, 2, rtorch);
        Protocol29Helpers.giveHotbar(cli, 3, tnt);
        cli.chatFence("DISP_TNT_READY");
        int dx = fx - 2, dz = fz + 2;
        Protocol29Helpers.placeBlock(cli, 0, disp, dx, 3, dz, 1, 23);
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoVeh", 0);
        Protocol29WireWrite.sendPlace(cli.out(), dx, 4, dz, 1, Protocol29Packet.ItemSlot.empty());
        Protocol29Packet dOpen = cli.readUntil(p -> p.id == 0x64, 5000, "Disp OpenWindow");
        int dWin = dOpen.intAt(0);
        cli.readUntil(p -> p.id == 0x68 && p.intAt(0) == dWin, 5000, "Disp WindowItems");
        Protocol29Helpers.movePair(cli, dWin, 37, fchg, 0, 1);
        Protocol29WireWrite.sendCloseWindow(cli.out(), dWin);
        int markF = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 2, rtorch, dx, 3, dz + 1, 1, 76);
        Protocol29Helpers.findOrReadSince(cli, markF, p -> p.id == 0x17 && p.intAt(1) == 64,
            5000, "SmallFireball 0x17 type 64");
        int markT = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 3, tnt, dx - 1, 3, dz + 1, 1, -1);
        Protocol29Helpers.findOrReadSince(cli, markT, p -> p.id == 0x17 && p.intAt(1) == 50,
            5000, "PrimedTnt 0x17 type 50");
        trace.append("dispenser_tnt_0x17=smallfireball:64,primedtnt:50\n");
        cli.disconnect("Quitting");
      }
      String sig = "veh=1|10|11|12|50|61|62|64|65|70|71|73|74|75|90,paint=0x19,attach=3,eff=0x29+0x2A";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }

  private static Protocol29Scenario.Outcome eyeOfEnderSignal(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.levelType = "DEFAULT";
    cfg.generateStructures = true;
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoEye"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "ent-eye", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-entity-eye-of-ender-signal\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoEye", srv.port(), 0, false);
        Protocol29Packet.ItemSlot eye = Protocol29WireWrite.plainItem(381, 1, 0);
        Protocol29Helpers.giveHotbar(cli, 0, eye);
        cli.chatFence("EYE_READY");
        Protocol29WireWrite.sendHeldItem(cli.out(), 0);
        Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, eye);
        Protocol29Packet pkt = cli.readUntil(
            p -> p.id == 0x17 && p.intAt(1) == 72, 5000, "EyeOfEnderSignal 0x17 type 72");
        Protocol29Scenario.require(pkt.intAt(5) == 0, "EyeOfEnder thrower expected 0");
        trace.append("eye_0x17=type:72 thrower:0\n");
        cli.disconnect("Quitting");
      }
      return new Protocol29Scenario.Outcome(trace.toString(), "eyeOfEnder0x17=type72");
    }
  }

  private static int placeVehicle(Protocol29Client cli, int slot, Protocol29Packet.ItemSlot item,
      int x, int y, int z, int expectType) throws Exception {
    Protocol29WireWrite.sendHeldItem(cli.out(), slot);
    Protocol29WireWrite.sendPlace(cli.out(), x, y, z, 1, item);
    Protocol29Packet p = cli.readUntil(
        pkt -> pkt.id == 0x17 && pkt.intAt(1) == expectType,
        5000, "VehicleSpawn type=" + expectType);
    return p.intAt(0);
  }

  private static void mountRideDismount(Protocol29Client cli, int vehEid, boolean sendRideMove)
      throws Exception {
    Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, vehEid, 0);
    cli.readUntil(p -> p.id == 0x27 && p.intAt(0) == cli.entityId && p.intAt(1) == vehEid,
        5000, "AttachEntity mount " + vehEid);
    if (sendRideMove) {
      Protocol29WireExtra.sendRidingMove(cli.out(), 0.1D, 0.0D, cli.yaw, cli.pitch, false);
      cli.chatFence("RIDE_MOVED");
    }
    Protocol29WireWrite.sendUseEntity(cli.out(), cli.entityId, vehEid, 0);
    cli.readUntil(p -> p.id == 0x27 && p.intAt(0) == cli.entityId && p.intAt(1) == -1,
        5000, "AttachEntity dismount " + vehEid);
    cli.readUntil(p -> p.id == 0x0D, 5000, "Dismount teleport 0x0D");
    cli.echoPosition(true);
  }

  private static void placeFalling(Protocol29Client cli, int slot, Protocol29Packet.ItemSlot item,
      int sx, int sy, int sz, int face, int expectType) throws Exception {
    Protocol29WireWrite.sendHeldItem(cli.out(), slot);
    Protocol29WireWrite.sendPlace(cli.out(), sx, sy, sz, face, item);
    cli.readUntil(p -> p.id == 0x17 && p.intAt(1) == expectType,
        5000, "FallingSand type=" + expectType);
  }

  private static void throwProj(Protocol29Client cli, int slot, Protocol29Packet.ItemSlot item,
      int expectType) throws Exception {
    int winSlot = 36 + slot;
    Protocol29WireWrite.sendCreativeSetSlot(cli.out(), winSlot, Protocol29Packet.ItemSlot.empty());
    Protocol29WireWrite.sendCreativeSetSlot(cli.out(), winSlot, item);
    cli.readUntil(p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == winSlot
        && p.items.get(0).itemId == item.itemId, 5000, "Proj SetSlot " + item.itemId);
    Protocol29WireWrite.sendHeldItem(cli.out(), slot);
    Protocol29WireWrite.sendPlace(cli.out(), -1, 255, -1, 255, item);
    cli.readUntil(p -> p.id == 0x17 && p.intAt(1) == expectType,
        5000, "Projectile type=" + expectType);
  }
}
