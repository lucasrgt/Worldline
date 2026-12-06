import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * Protocol 29 player abilities ({@code 0xCA}), creative inventory set/clear/drop & survival
 * rejection ({@code 0x6B}), experience ({@code 0x2B}), health/food/saturation ({@code 0x08}),
 * eating animation/finish ({@code 0x12}/{@code 0x26}), and statistics ({@code 0xC8}).
 */
final class ScenariosAbilitiesCreative {
  private ScenariosAbilitiesCreative() {
  }

  static List<Protocol29Scenario.Spec> all() {
    return Collections.singletonList(
        new Protocol29Scenario.Spec("p29-abilities-creative-xp-health", "abilities-creative",
            ScenariosAbilitiesCreative::abilitiesCreativeXpHealth));
  }

  private static Protocol29Scenario.Outcome abilitiesCreativeXpHealth(Path workDir, Path jar)
      throws Exception {
    Protocol29Server.Config cfg = new Protocol29Server.Config();
    cfg.gameMode = 1;
    cfg.ops = new String[] {"ProtoAbil"};
    try (Protocol29Server srv = Protocol29Server.start(workDir, "abil-cre", jar, cfg)) {
      StringBuilder trace = new StringBuilder();
      trace.append("scenario=p29-abilities-creative-xp-health\n");
      try (Protocol29Client cli = Protocol29Client.connect(srv.port(), 5000)) {
        cli.loginAndSync("ProtoAbil", srv.port(), 0, false);

        // 1) Creative login 0xCA flags: invuln=1, flying=0, allowFly=1, creative=1
        Protocol29Packet creAbil = cli.findOrRead(p -> p.id == 0xCA, 5000, "Creative 0xCA");
        Protocol29Scenario.require(creAbil.intAt(0) == 1 && creAbil.intAt(1) == 0
            && creAbil.intAt(2) == 1 && creAbil.intAt(3) == 1,
            "unexpected creative abilities: " + creAbil.intAt(0) + "," + creAbil.intAt(1));
        // C2S 0xCA flying toggle on & off
        Protocol29WireExtra.sendPlayerAbilities(cli.out(), true, true, true, true);
        Protocol29WireExtra.sendPlayerAbilities(cli.out(), true, false, true, true);
        cli.chatFence("ABIL_TOGGLED");
        trace.append("abilities_creative_0xCA=inv:1,fly:0,allow:1,cre:1 c2s_toggle:ok\n");

        // 2) CreativeSetSlot 0x6B: create plain, create NBT, clear slot, outside drop (slot=-1)
        Protocol29Packet.ItemSlot beef = Protocol29WireWrite.plainItem(364, 4, 0);
        Protocol29Packet.ItemSlot cobble = Protocol29WireWrite.plainItem(4, 1, 0);
        Protocol29Packet.ItemSlot sword = Protocol29WireWrite.enchantedItem(276, 1, 0, 16, 3);
        Protocol29Packet.ItemSlot dropCob = Protocol29WireWrite.plainItem(4, 2, 0);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 36, beef);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 38, cobble);
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37, sword);
        cli.findOrRead(p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == 37
            && sword.nbtRawSha.equals(p.items.get(0).nbtRawSha), 5000, "0x6B NBT sword");
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37, Protocol29Packet.ItemSlot.empty());
        cli.readUntil(p -> p.id == 0x67 && p.intAt(0) == 0 && p.intAt(1) == 37
            && p.items.get(0).isEmpty(), 5000, "0x6B clear slot 37");
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), -1, dropCob);
        cli.readUntil(p -> p.id == 0x15 && p.intAt(1) == 4 && p.intAt(2) == 2,
            5000, "0x6B slot=-1 creative drop 0x15");
        trace.append("creative_0x6B=create_plain:364:4,create_nbt:276,clear:empty,drop_neg1:4:2\n");

        // 3) Switch to Survival -> 0x46(3,0) + 0xCA(0,0,0,0); verify 0x6B rejected in survival!
        Protocol29Helpers.switchGameMode(srv, cli, "ProtoAbil", 0);
        Protocol29Packet survAbil = cli.findOrRead(
            p -> p.id == 0xCA && p.intAt(0) == 0 && p.intAt(2) == 0 && p.intAt(3) == 0,
            5000, "Survival 0xCA(0,0,0,0)");
        Protocol29Scenario.require(survAbil.intAt(1) == 0, "survival flying must be 0");
        // Attempt creative cheat slot 37 = Diamond Block (57) in survival -> must stay empty!
        Protocol29WireWrite.sendCreativeSetSlot(cli.out(), 37,
            Protocol29WireWrite.plainItem(57, 1, 0));
        Protocol29WireExtra.sendPlayerAbilities(cli.out(), false, true, false, false);
        cli.chatFence("SURV_REJECT_CHECK");
        // Verify slot 37 is still empty via window 0 click expecting empty!
        Protocol29Helpers.clickAccept(cli, 0, 37, 0, 1, false, Protocol29Packet.ItemSlot.empty());
        trace.append("survival_0xCA=inv:0,fly:0,allow:0,cre:0 surv_0x6B_rejected:true\n");

        // 4) Experience 0x2B via xp command
        srv.command("xp ProtoAbil 200");
        Protocol29Packet xp = cli.readUntil(
            p -> p.id == 0x2B && p.intAt(1) == 200, 5000, "Experience 0x2B total=200");
        Protocol29Scenario.require(xp.intAt(0) > 0 && xp.floats[0] >= 0.0f && xp.floats[0] < 1.0f,
            "unexpected XP bar/level: lvl=" + xp.intAt(0) + " bar=" + xp.floats[0]);
        trace.append("xp_0x2B=total:200 level:").append(xp.intAt(0)).append(" bar_valid:true\n");

        // 5) UpdateHealth 0x08 (health + food + saturation): drain food via sprint-jumps,
        //    then eat Cooked Beef (364) -> 0x12(5) eat anim + 0x26(9) finish + 0x08 restored!
        Protocol29Packet initHp = cli.findOrRead(p -> p.id == 0x08, 5000, "Initial 0x08");
        Protocol29Scenario.require(initHp.intAt(0) == 20 && initHp.intAt(1) == 20
            && initHp.floats[0] == 5.0f, "unexpected initial health/food/sat");
        Protocol29WireWrite.sendEntityAction(cli.out(), cli.entityId, 4); // start sprinting
        // Sprinting adds 0.1F exhaustion/m; 320m (80 legal 4m steps) drains 5.0 sat + >=2 food
        Protocol29Helpers.moveTo(cli, cli.posX + 320.0D, 4.0D, cli.posZ, true);
        Protocol29WireWrite.sendEntityAction(cli.out(), cli.entityId, 5); // stop sprinting
        Protocol29Packet hungry = cli.readUntil(
            p -> p.id == 0x08 && p.intAt(1) < 20 && p.floats[0] == 0.0f,
            8000, "Hungry UpdateHealth 0x08");
        int hungryFood = hungry.intAt(1);
        Protocol29Helpers.consumeHeldItem(cli, 0, beef);
        cli.findOrRead(p -> p.id == 0x12 && p.intAt(0) == cli.entityId && p.intAt(1) == 5,
            5000, "Eat Animation 0x12(5)");
        Protocol29Packet fed = cli.readUntil(
            p -> p.id == 0x08 && p.intAt(1) > hungryFood && p.floats[0] > 0.0f,
            5000, "Fed UpdateHealth 0x08");
        Protocol29Scenario.require(fed.intAt(1) == 20, "beef should restore food to 20");
        trace.append("health_0x08=init(20,20,5.0)->hungry(food<20,sat=0.0)->ate_beef(food=20,sat>0)\n");

        // 6) Statistic 0xC8: place 1 Cobblestone -> ItemStack.useItem fires objectUseStats[4]
        //    (isIndependent=false) which EntityPlayerMP.addStat sends immediately as 0xC8!
        int sx = cli.floorX() + 2;
        int sz = cli.floorZ();
        Protocol29Helpers.awaitChunk(cli, sx, sz);
        int markStat = cli.received().size();
        Protocol29Helpers.placeBlock(cli, 2, cobble, sx, 3, sz, 1, 4);
        Protocol29Packet stat = Protocol29Helpers.findOrReadSince(cli, markStat,
            p -> p.id == 0xC8 && p.intAt(1) > 0, 5000, "Statistic 0xC8");
        trace.append("stat_0xC8=received_positive:true\n");
        Protocol29Scenario.require(stat.intAt(1) > 0, "stat delta expected positive");

        cli.disconnect("Quitting");
      }
      String sig = "abil0xCA=cre+surv,cre0x6B=crud+survReject,xp0x2B=200,hp0x08=food+sat,stat0xC8=ok";
      return new Protocol29Scenario.Outcome(trace.toString(), sig);
    }
  }
}
