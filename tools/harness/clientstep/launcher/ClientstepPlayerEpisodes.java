/** Script episodes about the player: combat, container screens, vehicles, beds, eating and the hotbar. */
final class ClientstepPlayerEpisodes {
  private static final int A = ClientstepTimeline.A;
  private final ClientstepTimeline t;

  ClientstepPlayerEpisodes(ClientstepTimeline timeline) {
    t = timeline;
  }

  void combat(String mob, int weapon) {
    t.arena("2:0", 0F, 8F);
    t.op(t.tick, "fill -5 " + A + " -5 5 " + (A + 2) + " -5 85 0");
    t.op(t.tick, "fill -5 " + A + " 5 5 " + (A + 2) + " 5 85 0");
    t.op(t.tick, "spawn " + mob + " 0 " + A + " 3");
    t.give(0, weapon, weapon == 261 ? 1 : weapon == 351 ? 8 : 1, weapon == 351 ? 1 : 0);
    if (weapon == 261)
      t.give(1, 262, 32);
    t.pass(2);
    for (int hit = 0; hit < 12 && t.tick < t.limit - 10; hit++) {
      t.click(t.random.nextInt(4) == 0 ? 1 : 0);
      t.pass(2 + t.random.nextInt(8));
      if (t.random.nextInt(3) == 0)
        t.op(t.tick, "turn " + (t.random.nextInt(81) - 40) + " " + (t.random.nextInt(21) - 10));
    }
    t.wander(40);
  }

  /** 0 inventory with 2x2 crafting, 1 workbench, 2 chest, 3 furnace smelting, 4 dispenser. */
  void gui(int kind) {
    t.arena("1:0", 0F, 45F);
    t.give(0, 17, 16);
    t.give(1, 5, 64);
    t.give(2, 280, 32);
    t.give(3, 15, 8);
    t.give(4, 263, 8);
    t.give(5, 4, 32);
    t.give(9, 35, 20);
    t.give(10, 332, 16);
    int[] block = {0, 58, 54, 61, 23};
    if (kind == 0) {
      t.press("inventory", 1);
      t.pass(2);
      t.clickSlot(36, 0); // hotbar 0: logs to the cursor
      t.clickSlot(1, 1); // one log into the crafting grid
      t.clickSlot(36, 0);
      t.clickSlot(0, 0); // take planks
      t.clickSlot(9, 0); // drop them into the main inventory
    } else {
      t.op(t.tick, "set 0 " + A + " 1 " + block[kind] + " 0");
      t.pass(2);
      t.click(1);
      t.pass(3);
      if (kind == 1) { // wooden pickaxe: planks 1,2,3, sticks 5,8
        t.clickSlot(38, 0);
        for (int slot : new int[] {1, 2, 3})
          t.clickSlot(slot, 1);
        t.clickSlot(38, 0);
        t.clickSlot(39, 0);
        t.clickSlot(5, 1);
        t.clickSlot(8, 1);
        t.clickSlot(39, 0);
        t.clickSlot(0, 0);
        t.clickSlot(12, 0);
      } else if (kind == 3) { // iron ore and coal, then wait for the smelt
        t.clickSlot(33, 0);
        t.clickSlot(0, 0);
        t.clickSlot(34, 0);
        t.clickSlot(1, 0);
        t.pass(450);
        t.clickSlot(2, 0);
        t.clickSlot(5, 0);
      }
    }
    int slots = kind == 0 ? 45 : kind == 1 ? 46 : kind == 2 ? 63 : kind == 3 ? 39 : 45;
    for (int click = 0; click < 20 && t.tick < t.limit - 20; click++) {
      boolean shift = t.random.nextInt(4) == 0;
      if (shift)
        t.op(t.tick, "key sneak down");
      t.pass(1);
      if (t.random.nextInt(10) == 0)
        t.op(t.tick, "outside " + t.random.nextInt(2));
      else
        t.op(t.tick, "slot " + t.random.nextInt(slots) + " " + t.random.nextInt(2));
      t.pass(1);
      if (shift)
        t.op(t.tick, "key sneak up");
    }
    t.press("escape", 1);
    t.pass(10);
    if (kind == 4) { // fire the dispenser with redstone next to it
      t.op(t.tick, "set 1 " + A + " 1 76 5");
      t.pass(10);
    }
  }

  /** 0 minecart on rails, 1 boat on water. */
  void vehicle(int kind) {
    t.arena("1:0", 0F, 50F);
    if (kind == 0) {
      t.op(t.tick, "fill 0 " + A + " 1 0 " + A + " 5 66 0");
      t.op(t.tick, "fill 0 " + A + " 6 0 " + A + " 10 27 0");
      t.op(t.tick, "fill 1 " + A + " 6 1 " + A + " 10 76 5");
      t.give(0, 328, 1);
    } else {
      t.op(t.tick, "fill -3 " + (A - 2) + " 1 3 " + (A - 1) + " 5 9 0");
      t.give(0, 333, 1);
    }
    t.pass(2);
    t.click(1);
    t.pass(5);
    t.click(1); // mount
    t.pass(3);
    t.hold("forward");
    t.pass(30 + t.random.nextInt(60));
    t.release();
    t.turn();
    t.hold(t.random.nextBoolean() ? "left" : "back");
    t.pass(30);
    t.release();
    t.click(1);
    t.wander(40);
  }

  void bed(boolean night) {
    t.arena("1:0", 0F, 60F);
    t.give(0, 355, 1);
    t.op(t.tick, night ? "time 13800" : "time 6000");
    t.pass(2);
    t.click(1);
    t.pass(3);
    t.click(1);
    t.pass(night ? 140 : 20);
    t.wander(30);
  }

  void eat(String food) {
    t.arena("1:0", 0F, 0F);
    t.op(t.tick, "health " + (4 + t.random.nextInt(10)));
    t.give(0, Integer.parseInt(food), 2);
    t.pass(2);
    t.click(1);
    t.pass(3);
    t.click(1);
    t.pass(10);
  }

  void hotbar() {
    t.arena("1:0", 0F, 30F);
    for (int slot = 0; slot < 9; slot++)
      t.give(slot, 1 + slot, 4 + slot);
    for (int step = 0; step < 15; step++) {
      int choice = t.random.nextInt(3);
      if (choice == 0)
        t.press("h" + (1 + t.random.nextInt(9)), 1);
      else if (choice == 1)
        t.op(t.tick, "wheel " + (t.random.nextBoolean() ? 120 : -120));
      else
        t.press("drop", 1);
      t.pass(1 + t.random.nextInt(4));
    }
    t.wander(20);
  }
}
