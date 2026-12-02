/** Reads the stored light of a loaded Beta cell in this twin's namespace. */
final class OfficialLightAccess implements LockstepLightSteps.Access {
  public LockstepLightSteps.Box box(Object entry) {
    var box = (lv) entry;
    return new LockstepLightSteps.Box(box.b, box.c, box.d, box.e, box.f, box.g);
  }

  public int dimension(Object world) {
    return ((dj) world).t.g;
  }

  public int levels(Object world, int x, int y, int z) {
    var w = (dj) world;
    if (!w.g(x, y, z)) return -1;
    return w.a(co.a, x, y, z) << 4
        | w.a(co.b, x, y, z);
  }
}
