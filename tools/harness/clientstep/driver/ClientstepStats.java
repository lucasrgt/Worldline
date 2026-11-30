package net.minecraft.src;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code client-trace 5} statistics and achievements. Every {@code StatFileWriter.readStat} is
 * written with the counter before and after ({@code st}), a first achievement unlock adds
 * {@code au}, and a trigger that {@code EntityPlayerSP.addStat} refuses because the parent
 * achievement is locked adds {@code ar}. The stats file is written by the vanilla
 * {@code StatsSyncher} into {@code RUN_DIR/stats}; ClientstepStatsFile records it. The syncher's
 * two background threads are run on the main thread at the point vanilla would start them.
 */
final class ClientstepStats {
  private static final StackWalker WALKER = StackWalker.getInstance(StackWalker.Option.RETAIN_CLASS_REFERENCE);
  private static final String[] ADD_STAT = member("@m:net/minecraft/src/EntityPlayerSP:addStat:"
      + "(Lnet/minecraft/src/StatBase;I)V");
  private static final String[] TRIGGER = member("@m:net/minecraft/src/EntityPlayer:triggerAchievement:"
      + "(Lnet/minecraft/src/StatBase;)V");
  /** The methods that trigger achievements in Beta 1.7.3, with the site code written in {@code ar}. */
  private static final Object[][] SITES = {
      {EntityItem.class, member("@m:net/minecraft/src/EntityItem:onCollideWithPlayer:"
          + "(Lnet/minecraft/src/EntityPlayer;)V"), "pickup"},
      {SlotCrafting.class, member("@m:net/minecraft/src/SlotCrafting:onPickupFromSlot:"
          + "(Lnet/minecraft/src/ItemStack;)V"), "craft"},
      {SlotFurnace.class, member("@m:net/minecraft/src/SlotFurnace:onPickupFromSlot:"
          + "(Lnet/minecraft/src/ItemStack;)V"), "smelt"},
      {EntityPlayer.class, member("@m:net/minecraft/src/EntityPlayer:onKillEntity:"
          + "(Lnet/minecraft/src/EntityLiving;)V"), "kill"},
      {EntityPig.class, member("@m:net/minecraft/src/EntityPig:fall:(F)V"), "pig"},
      {EntityPlayer.class, member("@m:net/minecraft/src/EntityPlayer:addMountedMovementStat:(DDD)V"), "rail"}};
  /** The site of each AchievementList entry (index = statId - 5242880). */
  private static final String SITE = "inventory pickup craft craft craft smelt craft craft craft craft smelt rail"
      + " craft kill pickup pig";
  private static final int CRAFT = 16842752, ACHIEVEMENT = 5242880;
  private final List<String> lines = new ArrayList<>();
  final ClientstepStatsFile file;
  private int tick;
  private Achievement pending;
  private String pendingLine;
  private StatBase lastCraft;

  ClientstepStats(File directory) {
    file = new ClientstepStatsFile(new File(directory, "stats"));
  }

  void tick(int value) {
    tick = value;
  }

  /** StatFileWriter.readStat finished: counter OLD became NOW. */
  void changed(StatBase stat, int old, int now) {
    if (stat == pending)
      pending = null; // addStat's own "already unlocked?" check, followed by the unlock
    else
      flush();
    if (stat.statId >= CRAFT && stat.statId < CRAFT + 32000)
      lastCraft = stat;
    lines.add("st " + tick + " " + stat.statId + " " + old + " " + now + " " + stat.statName);
    if (stat instanceof Achievement && old == 0)
      lines.add("au " + tick + " " + stat.statId + " " + stat.statName);
  }

  /**
   * StatFileWriter.hasAchievementUnlocked answered. Inside EntityPlayerSP.addStat a locked answer
   * is either the parent check (the trigger is refused and addStat returns) or the check of the
   * achievement itself (an unlock, and readStat of that achievement follows at once).
   */
  void queried(Achievement achievement, boolean unlocked) {
    if (unlocked)
      return;
    String site = site();
    if (site == null)
      return;
    flush();
    pending = achievement;
    pendingLine = tick + " " + child(achievement, site) + " " + achievement.statId + " " + site;
  }

  /** The pending locked answer was not followed by its unlock: it was a refused trigger. */
  private void flush() {
    if (pending != null)
      lines.add("ar " + pendingLine);
    pending = null;
  }

  void observe(ClientstepObserver out) throws IOException {
    flush();
    for (String line : lines)
      out.line(line);
    lines.clear();
    file.observe(out, tick);
  }

  /** The refused achievement: a child of PARENT triggered from SITE; crafting and smelting pick by item. */
  private String child(Achievement parent, String site) {
    String[] sites = SITE.split(" ");
    Achievement found = null;
    int matches = 0;
    for (Object value : AchievementList.achievementList) {
      Achievement candidate = (Achievement) value;
      if (candidate.parentAchievement != parent || !sites[candidate.statId - ACHIEVEMENT].equals(site))
        continue;
      if ((site.equals("craft") || site.equals("smelt"))
          && StatList.field_25158_z[candidate.theItemStack.itemID] != lastCraft)
        continue;
      found = candidate;
      matches++;
    }
    return matches == 1 ? Integer.toString(found.statId) : "?";
  }

  /** The vanilla trigger site of the addStat call on the stack, or null outside EntityPlayerSP.addStat. */
  private static String site() {
    return WALKER.walk(frames -> {
      boolean inside = false;
      for (StackWalker.StackFrame frame : (Iterable<StackWalker.StackFrame>) frames::iterator) {
        if (is(frame, EntityPlayerSP.class, ADD_STAT) || is(frame, EntityPlayer.class, TRIGGER)) {
          inside = true;
          continue;
        }
        if (!inside)
          continue;
        for (Object[] row : SITES)
          if (is(frame, (Class<?>) row[0], (String[]) row[1]))
            return (String) row[2];
        return "?";
      }
      return null;
    });
  }

  private static boolean is(StackWalker.StackFrame frame, Class<?> owner, String[] member) {
    return frame.getDeclaringClass() == owner && frame.getMethodName().equals(member[0])
        && frame.getDescriptor().equals(member[1]);
  }

  /** NAME and DESC of an {@code @m:OWNER:NAME:DESC} marker. */
  private static String[] member(String marker) {
    String[] part = marker.split(":");
    return new String[] {part[2], part[3]};
  }
}
