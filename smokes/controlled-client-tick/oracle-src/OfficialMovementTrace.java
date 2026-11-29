/**
 * Official obfuscated-client twin of worldline.b173.B173MovementTrace: the same scenario matrix
 * driven through the unmodified client's player update (sn.w_), recorded as exact IEEE-754 bits.
 */
final class OfficialMovementTrace {
  private static final int X = 8, Y = 65, Z = 8;
  private static final String[] SCENARIOS = {
    "walk,1,0,flat,0.5,0,0,0,1,0,0,20", "jump,1,0,flat,0.5,0,0,0,1,1,0,20",
    "fall,1,0,flat,0.5,12,0,0,0,0,0,30", "ice,79,0,flat,0.5,0,0,0,1,0,0,20",
    "soulsand,88,0,flat,0.5,0,0,0,1,0,0,20", "web,1,30,flat,0.5,0,0,0,1,0,0,20",
    "water,1,9,deep,0.5,0,0,0,1,1,0,30", "lava,1,11,flat,0.5,0,0,0,1,0,0,20",
    "ladder,1,0,ladder,1.45,0,90,0,1,0,0,20", "step,1,0,slab,0.5,0,0,0,1,0,0,20",
    "sneakedge,1,0,edge,0.5,0,0,0,1,0,1,60", "strafe,1,0,flat,0.5,0,30,1,1,0,0,20",
    "wall,1,0,wall,0.5,0,0,0,1,0,0,20",
  };

  private OfficialMovementTrace() {
  }

  static String trace(fd world, dc player) {
    uo previous = player.a;
    StringBuilder out = new StringBuilder();
    try {
      for (String row : SCENARIOS) {
        if (out.length() > 0)
          out.append('|');
        out.append(scenario(world, player, row.split(",")));
      }
    } finally {
      player.a = previous;
    }
    return out.toString();
  }

  private static String scenario(fd world, dc player, String[] s) {
    build(world, Integer.parseInt(s[1]), Integer.parseInt(s[2]), s[3]);
    player.a = new Scripted(Float.parseFloat(s[7]), Float.parseFloat(s[8]), "1".equals(s[9]),
        "1".equals(s[10]));
    reset(player, X + Double.parseDouble(s[4]), Y + Double.parseDouble(s[5]), Z + 0.5D,
        Float.parseFloat(s[6]));
    StringBuilder out = new StringBuilder(s[0]).append(':');
    int ticks = Integer.parseInt(s[11]);
    for (int tick = 0; tick < ticks; tick++) {
      player.w_();
      if (tick > 0)
        out.append(';');
      out.append(bits(player.aM)).append(',').append(bits(player.aN)).append(',')
          .append(bits(player.aO)).append(',').append(bits(player.aP)).append(',')
          .append(bits(player.aQ)).append(',').append(bits(player.aR)).append(',')
          .append(player.aX ? 1 : 0);
    }
    return out.toString();
  }

  private static void build(fd world, int floor, int body, String fixture) {
    // Clear the whole volume first so no fluid from the previous scenario touches the new
    // fixture while it is written (lava beside leftover water would harden to obsidian).
    for (int x = X - 4; x <= X + 4; x++)
      for (int z = Z - 4; z <= Z + 24; z++)
        for (int y = Y + 16; y >= Y - 4; y--)
          set(world, x, y, z, 0, 0);
    for (int x = X - 4; x <= X + 4; x++)
      for (int z = Z - 4; z <= Z + 24; z++)
        for (int y = Y - 6; y <= Y + 16; y++) {
          int id = y < Y - 4 ? 1 : y == Y - 1 ? floorAt(fixture, floor, x, z) : 0;
          if (y == Y && x == X || y == Y + 1 && x == X && "deep".equals(fixture))
            id = body == 0 ? id : body;
          set(world, x, y, z, id, 0);
        }
    if ("wall".equals(fixture)) {
      set(world, X, Y, Z + 3, 1, 0);
      set(world, X, Y + 1, Z + 3, 1, 0);
    }
    if ("slab".equals(fixture))
      set(world, X, Y, Z + 3, 44, 0);
    if ("ladder".equals(fixture))
      for (int y = Y; y <= Y + 3; y++) {
        set(world, X, y, Z, 1, 0);
        if (y <= Y + 1)
          set(world, X + 1, y, Z, 65, 5);
      }
  }

  private static int floorAt(String fixture, int floor, int x, int z) {
    if ("edge".equals(fixture) && (z > Z + 2 || x != X))
      return 0;
    return floor;
  }

  private static void set(fd world, int x, int y, int z, int id, int meta) {
    boolean changed = meta == 0 ? world.f(x, y, z, id) : world.b(x, y, z, id, meta);
    if (!changed && world.a(x, y, z) != id)
      throw new IllegalStateException("movement fixture write failed at " + x + "," + y + "," + z);
  }

  private static void reset(dc player, double x, double y, double z, float yaw) {
    player.c(x, y, z, yaw, 0F);
    player.aP = 0D;
    player.aQ = 0D;
    player.aR = 0D;
    player.aX = false;
    player.aY = false;
    player.bc = false;
    player.bv = 0;
    player.bk = 0F;
  }

  private static String bits(double value) {
    return Long.toHexString(Double.doubleToRawLongBits(value));
  }

  /** Constant scripted movement keys for one scenario (official uo). */
  private static final class Scripted extends uo {
    private final float strafe, forward;
    private final boolean jumping, sneaking;

    Scripted(float strafe, float forward, boolean jumping, boolean sneaking) {
      this.strafe = strafe;
      this.forward = forward;
      this.jumping = jumping;
      this.sneaking = sneaking;
    }

    @Override
    public void a(gs player) {
      a = strafe;
      b = forward;
      d = jumping;
      e = sneaking;
      if (sneaking) {
        a = (float) ((double) a * 0.3D);
        b = (float) ((double) b * 0.3D);
      }
    }
  }
}
