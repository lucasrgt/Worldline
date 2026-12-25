import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for Rules 1-6: non-null fields,
 * arbitrary bitmasks and interprocedural masked args, closed {@code Class} registry narrowing,
 * load-exclusive field exclusion, dereference-refined storage, and whole-JAR non-null ctor params.
 */
final class UnreachableNewRulesTest {
    private UnreachableNewRulesTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes =
                compileFixture(temp, "new-rules", "NewRulesMain.java", SOURCE);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        // Rule 1: constructor-initialized non-null field + constant boolean return cascade
        assertBranch(f, "NonNullArr#isValid()Z", "nonnull-field:NonNullArr#data:[B");
        assertBranch(f, "NewRulesMain#useArr(LNonNullArr;)I", "const-call-ret:NonNullArr#isValid()Z=1");
        assertNone(f, "MaybeNullArr#isValid()Z");

        // Rule 2: arbitrary bitmasks (& 255) and interprocedural masked args (& 31)
        assertBranch(f, "MaskFix#byteSlot(B)I", "bitmask-range:mask=255");
        assertNone(f, "MaskFix#byteSlotLive(B)I");
        assertBranch(f, "MaskFix#outOfBounds(II)Z", "bitmask-range:arg0in[0,31]");
        assertBranch(f, "MaskFix#outOfBounds(II)Z", "bitmask-range:arg1in[0,31]");
        assertBranch(f, "MaskFix#readChunk(II)I", "const-call-ret:MaskFix#outOfBounds(II)Z=0");
        assertNone(f, "MaskFix#openBounds(I)Z");

        // Rule 3: closed Class registry map narrowing + cascading const-field-zero
        assertPresent(f, "method\tUnregEnt#readHook()V", "dead-method:rta-zero-callers");
        assertPresent(f, "method\tUnregEnt#writeHook()V", "dead-method:rta-zero-callers");
        assertBranch(f, "UnregEnt#tick()I", "const-field-zero:UnregEnt#inGround:Z");
        assertAbsent(f, "method\tRegEnt#readHook()V");
        assertAbsent(f, "method\tPlayerEnt#readHook()V");

        // Rule 4: load-exclusive field mutual exclusion (positive & fail-closed negative)
        assertBranch(f, "SnowFix#collide(Ljava/lang/Object;)I", "load-excl-field:");
        assertNone(f, "SnowMut#collide(Ljava/lang/Object;)I");

        // Rule 5: dereference-refined DataWatcher-style non-null string storage
        assertBranch(f, "WolfFix#save()I", "nonnull-ref:");
        assertNone(f, "OpenWolfFix#save()I");

        // Rule 6: whole-JAR non-null constructor parameter flow
        assertBranch(f, "ProvFix#work()I", "nonnull-field:ProvFix#loader:LILoader;");
        assertNone(f, "OpenProvFix#work()I");
    }

    static Map<String, UnreachableClassFile.Cls> compileFixture(Path temp, String dir,
            String fileName, String src) throws Exception {
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        if (jc == null) throw new IllegalStateException("JDK compiler unavailable");
        Path sDir = Files.createDirectories(temp.resolve(dir + "-src"));
        Path bDir = Files.createDirectories(temp.resolve(dir + "-bin"));
        Path file = sDir.resolve(fileName);
        Files.writeString(file, src, StandardCharsets.UTF_8);
        if (jc.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bDir.toString(), file.toString()) != 0) {
            throw new IllegalStateException("fixture compile failed: " + fileName);
        }
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var st = Files.list(bDir)) {
            for (Path cls : st.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls parsed = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(parsed.name(), parsed);
            }
        }
        return map;
    }

    static void assertBranch(Map<String, UnreachableAnalyzer.Finding> f, String pre, String sub) {
        assertKind(f, "branch", pre, sub);
    }

    static void assertKind(Map<String, UnreachableAnalyzer.Finding> f, String kind,
            String pre, String sub) {
        if (f.values().stream().noneMatch(x -> kind.equals(x.kind())
                && x.obfTarget().startsWith(pre) && x.proof().contains(sub))) {
            throw new IllegalStateException("missed " + kind + " " + sub + " on " + pre + ": " + f);
        }
    }

    static void assertNone(Map<String, UnreachableAnalyzer.Finding> f, String pre) {
        if (f.values().stream().anyMatch(x -> x.obfTarget().startsWith(pre))) {
            throw new IllegalStateException("falsely proved dead on " + pre + ": " + f);
        }
    }

    static void assertPresent(Map<String, UnreachableAnalyzer.Finding> f, String key, String proof) {
        UnreachableAnalyzer.Finding found = f.get(key);
        if (found == null || !found.proof().equals(proof)) {
            throw new IllegalStateException("missed " + key + " [" + proof + "]: " + f);
        }
    }

    static void assertAbsent(Map<String, UnreachableAnalyzer.Finding> f, String key) {
        if (f.containsKey(key)) throw new IllegalStateException("falsely dead " + key + ": " + f);
    }

    private static final String SOURCE = """
            import java.util.*;

            public class NewRulesMain {
                public static void main(String[] args) {
                    int n = args.length;
                    System.out.println(useArr(new NonNullArr(4)) + useArr(new NonNullArr(new byte[4])));
                    MaybeNullArr m1 = new MaybeNullArr(new byte[2]);
                    MaybeNullArr m2 = new MaybeNullArr();
                    System.out.println((m1.isValid() ? 1 : 0) + (m2.isValid() ? 2 : 0));
                    MaskFix mf = new MaskFix();
                    int m = n + 1;
                    System.out.println(mf.byteSlot((byte) n) + mf.byteSlotLive((byte) n)
                            + mf.readChunk(n & 31, m & 31) + (mf.openBounds(n) ? 1 : 0));
                    RegBase loaded = RegMap.load(n == 0 ? "reg" : (n == 1 ? "snow" : "mut"));
                    if (loaded != null) { loaded.saveChecked(); }
                    UnregEnt ue = new UnregEnt();
                    ue.saveChecked();
                    System.out.println(ue.tick());
                    PlayerEnt pe = new PlayerEnt();
                    pe.readDispatch();
                    pe.saveChecked();
                    SnowFix sf = new SnowFix("hero");
                    SnowMut sm = new SnowMut("hero");
                    sm.setOwner("alt");
                    System.out.println(sf.collide("p") + sm.collide("p"));
                    if (loaded instanceof SnowFix) System.out.println(((SnowFix) loaded).collide("p"));
                    if (loaded instanceof SnowMut) System.out.println(((SnowMut) loaded).collide("p"));
                    WolfFix wf = new WolfFix(); wf.setOwner("alice");
                    OpenWolfFix owf = new OpenWolfFix(); owf.setOwner(n == 0 ? null : "bob");
                    System.out.println(wf.save() + owf.save());
                    IHandler h = n == 0 ? new HandlerA() : new HandlerB();
                    ProvFix pf = new ProvFix(h.getLoader());
                    IOpenHandler oh = n == 0 ? new OpenHandlerA() : new OpenHandlerB();
                    OpenProvFix opf = new OpenProvFix(oh.getLoader());
                    System.out.println(pf.work() + opf.work());
                }
                static int useArr(NonNullArr a) { return a.isValid() ? 1 : 2; }
            }

            class NonNullArr {
                final byte[] data;
                NonNullArr(int sz) { this.data = new byte[sz]; }
                NonNullArr(byte[] b) { this.data = b; }
                boolean isValid() { return this.data != null; }
            }

            class MaybeNullArr {
                byte[] data;
                MaybeNullArr() { }
                MaybeNullArr(byte[] b) { this.data = b; }
                boolean isValid() { return this.data != null; }
            }

            class MaskFix {
                int byteSlot(byte b) {
                    int s = b & 255;
                    if (s >= 0 && s < 27) return s;
                    return -1;
                }
                int byteSlotLive(byte b) {
                    int s = b & 255;
                    return s < 128 ? 1 : 0;
                }
                boolean outOfBounds(int x, int z) { return x < 0 || x >= 32 || z < 0 || z >= 32; }
                int readChunk(int x, int z) { return outOfBounds(x, z) ? -1 : x + z; }
                boolean openBounds(int x) { return x < 0 || x >= 32; }
            }

            class RegMap {
                private static Map<String, Class<?>> strToCls = new HashMap<>();
                private static Map<Class<?>, String> clsToStr = new HashMap<>();
                static {
                    add(RegEnt.class, "reg");
                    add(SnowFix.class, "snow");
                    add(SnowMut.class, "mut");
                }
                private static void add(Class<?> c, String s) { strToCls.put(s, c); clsToStr.put(c, s); }
                static RegBase load(String k) {
                    RegBase e = null;
                    try {
                        Class<?> c = (Class<?>) strToCls.get(k);
                        if (c != null) e = (RegBase) c.getConstructor(new Class<?>[]{String.class}).newInstance("w");
                    } catch (Exception ex) { }
                    if (e != null) e.readDispatch();
                    return e;
                }
                static String keyOf(RegBase e) { return (String) clsToStr.get(e.getClass()); }
            }

            abstract class RegBase {
                String world;
                RegBase(String w) { this.world = w; }
                void readDispatch() { readHook(); }
                void writeDispatch() { writeHook(); }
                String idStr() { return RegMap.keyOf(this); }
                boolean saveChecked() {
                    String s = idStr();
                    if (s == null) return false;
                    writeDispatch();
                    return true;
                }
                abstract void readHook();
                abstract void writeHook();
            }

            class RegEnt extends RegBase {
                boolean flag;
                public RegEnt(String w) { super(w); }
                void readHook() { flag = true; }
                void writeHook() { if (flag) System.out.println(1); }
            }

            class UnregEnt extends RegBase {
                boolean inGround;
                UnregEnt() { super("w"); }
                void readHook() { inGround = true; }
                void writeHook() { if (inGround) System.out.println(2); }
                int tick() { return inGround ? 9 : 1; }
            }

            class PlayerEnt extends RegBase {
                boolean loaded;
                PlayerEnt() { super("w"); }
                void readHook() { loaded = true; }
                void writeHook() { if (loaded) System.out.println(3); }
            }

            class SnowFix extends RegBase {
                boolean inGround;
                Object owner;
                public SnowFix(String w) { super(w); }
                SnowFix(Object o) { super("w"); this.owner = o; }
                void readHook() { inGround = true; }
                void writeHook() { }
                int collide(Object p) {
                    if (this.inGround && this.owner == p) return 42;
                    return 0;
                }
            }

            class SnowMut extends RegBase {
                boolean inGround;
                Object owner;
                public SnowMut(String w) { super(w); }
                SnowMut(Object o) { super("w"); this.owner = o; }
                void setOwner(Object o) { this.owner = o; }
                void readHook() { inGround = true; }
                void writeHook() { }
                int collide(Object p) {
                    if (this.inGround && this.owner == p) return 42;
                    return 0;
                }
            }

            class WatchObj {
                Object val;
                WatchObj(Object v) { this.val = v; }
                Object getVal() { return val; }
                void setVal(Object v) { this.val = v; }
            }

            class WatcherFix {
                WatchObj slot;
                void add(Object v) { v.getClass(); slot = new WatchObj(v); }
                void update(Object v) { if (!v.equals(slot.getVal())) slot.setVal(v); }
                String getStr() { return (String) slot.getVal(); }
            }

            class WolfFix {
                WatcherFix dw = new WatcherFix();
                WolfFix() { dw.add(""); }
                void setOwner(String s) { dw.update(s); }
                String getOwner() { return dw.getStr(); }
                int save() { return getOwner() == null ? 1 : 2; }
            }

            class OpenWatchObj {
                Object val;
                OpenWatchObj(Object v) { this.val = v; }
                Object getVal() { return val; }
                void setVal(Object v) { this.val = v; }
            }

            class OpenWolfFix {
                OpenWatchObj slot = new OpenWatchObj("");
                void setOwner(String s) { slot.setVal(s); }
                String getOwner() { return (String) slot.getVal(); }
                int save() { return getOwner() == null ? 1 : 2; }
            }

            interface ILoader { int load(); }
            class LoaderA implements ILoader { public int load() { return 1; } }
            class LoaderB implements ILoader { public int load() { return 2; } }
            interface IHandler { ILoader getLoader(); }
            class HandlerA implements IHandler { public ILoader getLoader() { return new LoaderA(); } }
            class HandlerB implements IHandler { public ILoader getLoader() { return new LoaderB(); } }
            class ProvFix {
                ILoader loader;
                ProvFix(ILoader l) { this.loader = l; }
                int work() { return this.loader == null ? 0 : this.loader.load(); }
            }

            interface IOpenHandler { ILoader getLoader(); }
            class OpenHandlerA implements IOpenHandler { public ILoader getLoader() { return new LoaderA(); } }
            class OpenHandlerB implements IOpenHandler { public ILoader getLoader() { return null; } }
            class OpenProvFix {
                ILoader loader;
                OpenProvFix(ILoader l) { this.loader = l; }
                int work() { return this.loader == null ? 0 : this.loader.load(); }
            }
            """;
}
