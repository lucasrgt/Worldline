import java.nio.file.Path;
import java.util.Map;

/**
 * Positive and fail-closed negative synthetic bytecode tests for Phase-4++ rules (part 2:
 * canpush-before-extend, playblock-event-enum, self-noncube-nonpower, self-notify-above,
 * dowhile-exit-postcond, and closed-field-exhaust).
 */
final class UnreachablePhase4PlusOpsTest {
    private UnreachablePhase4PlusOpsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = UnreachableNewRulesTest.compileFixture(
                temp, "phase4-plus-b", "P4PBMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // 6. canpush-before-extend + playblock-event-enum (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Pist#play(LP4PWld;IIIII)V", "event in {0,1}");
        UnreachableNewRulesTest.assertBranch(f, "P4Pist#tryExt(LP4PWld;IIII)Z", "prechecked");
        UnreachableNewRulesTest.assertNone(f, "P4BadPist#play(LP4PWld;IIIII)V");

        // 7. self-noncube-nonpower (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Pist#isPow(LP4PWld;IIII)Z", "P4Pist");
        UnreachableNewRulesTest.assertNone(f, "P4Solid#isPow(LP4PWld;IIII)Z");

        // 8. self-notify-above (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Door#neighbor(LP4PWld;IIII)V", "y+1 cleared");
        UnreachableNewRulesTest.assertNone(f, "P4BadDoor#neighbor(LP4PWld;IIII)V");

        // 9. dowhile-exit-postcond (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Item#deadPick(LP4Inv;)V", "P4Stk#cnt:I<=0");
        UnreachableNewRulesTest.assertNone(f, "P4Item#livePick(LP4Inv;)V");

        // 10. closed-field-exhaust (pos & neg)
        UnreachableNewRulesTest.assertBranch(f, "P4Ply#deadRide()I", "P4Ent#mount:LP4Ent;<:P4Pig");
        UnreachableNewRulesTest.assertNone(f, "P4Ply2#liveRide()I");
    }

    private static final String SOURCE = """
            public class P4PBMain {
                public static void main(String[] args) {
                    int n = args.length;
                    P4PWld w = new P4PWld(n);
                    P4Pist p = new P4Pist();
                    p.upd(w, n, n, n, n & 3);
                    p.isPow(w, n, n, n, 1);
                    new P4NoteBlk().makeTe().trigger(w, n, n, n);
                    P4BadPist bp = new P4BadPist();
                    bp.upd(w, n, n, n, n & 3);
                    P4Solid sol = new P4Solid();
                    sol.isPow(w, n, n, n, 1);
                    P4Door dr = new P4Door();
                    dr.neighbor(w, n, n, n, 1);
                    P4BadDoor bdr = new P4BadDoor();
                    bdr.neighbor(w, n, n, n, 1);
                    P4Inv inv = new P4Inv(n);
                    P4Item it = new P4Item(new P4Stk(n + 1));
                    it.deadPick(inv);
                    it.livePick(inv);
                    P4Ply pl = new P4Ply();
                    new P4Cart().interact(pl);
                    new P4Boat().interact(pl);
                    new P4Pig().interact(pl);
                    P4Ply2 pl2 = new P4Ply2();
                    new P4Cart().interact2(pl2);
                    new P4Boat().interact2(pl2);
                    new P4Pig().interact2(pl2);
                    new P4Cow().interact2(pl2);
                    System.out.println(pl.deadRide() + pl2.liveRide());
                }
            }
            class P4PBlk {
                static final P4PBlk[] TBL = new P4PBlk[4];
                int id = 1;
                boolean renderNormal() { return true; }
                boolean powering(P4PWld w, int x, int y, int z, int d) { return false; }
                void play(P4PWld w, int x, int y, int z, int ev, int d) { }
                void neighbor(P4PWld w, int x, int y, int z, int src) { }
            }
            class P4PWld {
                int k;
                P4PWld(int k) { this.k = k; }
                int getId(int x, int y, int z) { return (x + y + z + k) & 3; }
                int getMeta(int x, int y, int z) { return (x + k) & 15; }
                boolean isNormalCube(int x, int y, int z) {
                    P4PBlk b = P4PBlk.TBL[getId(x, y, z)];
                    return b != null && b.renderNormal();
                }
                boolean isIndirectPow(int x, int y, int z, int d) {
                    if (isNormalCube(x, y, z)) return k > 0;
                    int id = getId(x, y, z);
                    return id != 0 && P4PBlk.TBL[id].powering(this, x, y, z, d);
                }
                void playNote(int x, int y, int z, int ev, int d) {
                    P4PBlk.TBL[getId(x, y, z)].play(this, x, y, z, ev, d);
                }
                void playNoteBad(int x, int y, int z, int ev, int d) {
                    P4BadBlk.TBL[getId(x, y, z)].play(this, x, y, z, ev, d);
                }
                boolean setNotify(int x, int y, int z, int id) {
                    this.k ^= id;
                    P4PBlk.TBL[getId(x, y + 1, z)].neighbor(this, x, y + 1, z, id);
                    return true;
                }
                boolean setNoNotify(int x, int y, int z, int id) { this.k ^= id; return true; }
            }
            class P4NoteTe {
                void trigger(P4PWld w, int x, int y, int z) { w.playNote(x, y, z, w.k, x); }
            }
            class P4NoteBlk extends P4PBlk {
                P4NoteTe makeTe() { return new P4NoteTe(); }
            }
            class P4Pist extends P4PBlk {
                boolean busy;
                boolean renderNormal() { return false; }
                static boolean canPushOne(int id) { return id != 2; }
                static boolean canPush(P4PWld w, int x, int y, int z, int d) {
                    int ny = y + 1;
                    for (int c = 0; c < 13; c++) {
                        if (ny <= 0 || ny >= 127) return false;
                        int id = w.getId(x, ny, z);
                        if (id == 0) break;
                        if (!canPushOne(id)) return false;
                        if (c == 12) return false;
                        ny++;
                    }
                    return true;
                }
                void upd(P4PWld w, int x, int y, int z, int d) {
                    if (d == 0) {
                        if (canPush(w, x, y, z, d)) w.playNote(x, y, z, 0, d);
                    } else w.playNote(x, y, z, 1, d);
                }
                void play(P4PWld w, int x, int y, int z, int ev, int d) {
                    this.busy = true;
                    if (ev == 0) {
                        if (this.tryExt(w, x, y, z, d)) w.k += x + y + z + d;
                    } else if (ev == 1) w.k -= x + y + z + d;
                    this.busy = false;
                }
                private boolean tryExt(P4PWld w, int x, int y, int z, int d) {
                    int ny = y + 1;
                    for (int c = 0; c < 13; c++) {
                        if (ny <= 0 || ny >= 127) return false;
                        int id = w.getId(x, ny, z);
                        if (id == 0) break;
                        if (!canPushOne(id)) return false;
                        if (c == 12) return false;
                        ny++;
                    }
                    return true;
                }
                boolean isPow(P4PWld w, int x, int y, int z, int d) {
                    if (w.isIndirectPow(x, y, z, 0)) return true;
                    return w.isIndirectPow(x, y + 1, z, 1);
                }
            }
            class P4BadBlk {
                static final P4BadBlk[] TBL = new P4BadBlk[4];
                void play(P4PWld w, int x, int y, int z, int ev, int d) { }
            }
            class P4BadPist extends P4BadBlk {
                boolean busy;
                void upd(P4PWld w, int x, int y, int z, int d) {
                    if (d == 0) w.playNoteBad(x, y, z, 0, d);
                    else w.playNoteBad(x, y, z, 2, d);
                }
                void play(P4PWld w, int x, int y, int z, int ev, int d) {
                    this.busy = true;
                    if (ev == 0) { if (this.tryExt(w, x, y, z, d)) w.k++; }
                    else if (ev == 1) w.k--;
                }
                private boolean tryExt(P4PWld w, int x, int y, int z, int d) { return w.k > 0; }
            }
            class P4Solid extends P4PBlk {
                boolean isPow(P4PWld w, int x, int y, int z, int d) {
                    if (w.isIndirectPow(x, y, z, 0)) return true;
                    return w.isIndirectPow(x, y + 1, z, 1);
                }
            }
            class P4Door extends P4PBlk {
                void neighbor(P4PWld w, int x, int y, int z, int src) {
                    int m = w.getMeta(x, y, z);
                    if ((m & 8) != 0) {
                        if (w.getId(x, y - 1, z) != this.id) w.setNotify(x, y, z, 0);
                    } else if (!w.isNormalCube(x, y - 1, z)) {
                        w.setNotify(x, y, z, 0);
                        if (w.getId(x, y + 1, z) == this.id) w.setNotify(x, y + 1, z, 0);
                    }
                }
            }
            class P4BadDoor extends P4PBlk {
                void neighbor(P4PWld w, int x, int y, int z, int src) {
                    int m = w.getMeta(x, y, z);
                    if ((m & 8) != 0) {
                        if (w.getId(x, y - 1, z) != this.id) w.setNoNotify(x, y, z, 0);
                    } else if (!w.isNormalCube(x, y - 1, z)) {
                        w.setNoNotify(x, y, z, 0);
                        if (w.getId(x, y + 1, z) == this.id) w.setNoNotify(x, y + 1, z, 0);
                    }
                }
            }
            class P4Stk { int cnt; P4Stk(int c) { this.cnt = c; } }
            class P4Inv {
                int cap;
                P4Inv(int c) { this.cap = c; }
                int store(P4Stk s) { return s.cnt > cap ? s.cnt - cap : 0; }
                boolean add(P4Stk s) {
                    int old;
                    do { old = s.cnt; s.cnt = store(s); } while (s.cnt > 0 && s.cnt < old);
                    return s.cnt < old;
                }
                boolean addBad(P4Stk s) { s.cnt--; return s.cnt != cap; }
            }
            class P4Item {
                P4Stk stk;
                boolean dead;
                P4Item(P4Stk s) { this.stk = s; }
                void deadPick(P4Inv inv) { if (inv.add(this.stk) && this.stk.cnt <= 0) this.dead = true; }
                void livePick(P4Inv inv) { if (inv.addBad(this.stk) && this.stk.cnt <= 0) this.dead = true; }
            }
            class P4Ent {
                P4Ent mount;
                void mountEnt(P4Ent e) { this.mount = e; }
            }
            class P4Ply extends P4Ent {
                int deadRide() {
                    int r = 0;
                    if (this.mount != null) {
                        if (this.mount instanceof P4Cart) r = 1;
                        else if (this.mount instanceof P4Boat) r = 2;
                        else if (this.mount instanceof P4Pig) r = 3;
                    }
                    return r;
                }
            }
            class P4Ply2 extends P4Ent {
                P4Ent mount2;
                void mountEnt2(P4Ent e) { this.mount2 = e; }
                int liveRide() {
                    int r = 0;
                    if (this.mount2 != null) {
                        if (this.mount2 instanceof P4Cart) r = 1;
                        else if (this.mount2 instanceof P4Boat) r = 2;
                        else if (this.mount2 instanceof P4Pig) r = 3;
                    }
                    return r;
                }
            }
            class P4Cart extends P4Ent {
                void interact(P4Ply p) { p.mountEnt(this); }
                void interact2(P4Ply2 p) { p.mountEnt2(this); }
            }
            class P4Boat extends P4Ent {
                void interact(P4Ply p) { p.mountEnt(this); }
                void interact2(P4Ply2 p) { p.mountEnt2(this); }
            }
            class P4Pig extends P4Ent {
                void interact(P4Ply p) { p.mountEnt(this); }
                void interact2(P4Ply2 p) { p.mountEnt2(this); }
            }
            class P4Cow extends P4Ent {
                void interact2(P4Ply2 p) { p.mountEnt2(this); }
            }
            """;
}
