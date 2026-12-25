import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative synthetic bytecode fixtures for wrapped-interface narrowing,
 * host-field subtype narrowing across constructor dispatch, and closed button-list cascades.
 */
final class UnreachableModTailProofsTest {
    private UnreachableModTailProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        require(hasDeadMethod(f, "WrappedGenProv#unusedOp()I"),
                "missed WrappedGenProv#unusedOp narrowing: " + f);
        require(!hasDeadMethod(f, "WrappedGenProv#liveOp()I"),
                "live WrappedGenProv#liveOp falsely marked dead: " + f);
        require(!hasDeadMethod(f, "OpenWrappedProv#unusedOp()I"),
                "escaping OpenWrappedProv#unusedOp falsely narrowed: " + f);
        require(!hasDeadMethod(f, "LeakyCarvedProv#unusedOp()I"),
                "subtype-reading LeakyCarvedProv#unusedOp falsely narrowed: " + f);

        require(hasDeadClass(f, "DeadSkyGen"),
                "missed DeadSkyGen unreachable via overridden world getProv: " + f);
        require(hasDeadMethod(f, "DeadSkyProvider#getProv()LIProv;"),
                "missed DeadSkyProvider#getProv zero callers: " + f);
        require(!hasDeadClass(f, "LiveOverworldGen"),
                "live OverworldGen falsely marked dead: " + f);
        require(!hasDeadMethod(f, "LiveSuperTarget#ping()I"),
                "super-invoked host method target falsely blocked: " + f);

        require(hasDeadMethod(f, "SlotFixture#actionPerformed(LBtnBase;)V"),
                "missed SlotFixture#actionPerformed zero callers: " + f);
        require(!hasDeadMethod(f, "LiveSlot#actionPerformed(LBtnBase;)V"),
                "live LiveSlot#actionPerformed falsely marked dead: " + f);
    }

    private static boolean hasDeadMethod(Map<String, UnreachableAnalyzer.Finding> f, String t) {
        return f.containsKey("method\t" + t);
    }

    private static boolean hasDeadClass(Map<String, UnreachableAnalyzer.Finding> f, String c) {
        return f.containsKey("class\t" + c);
    }

    private static void require(boolean ok, String msg) {
        if (!ok) throw new IllegalStateException(msg);
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        require(jc != null, "JDK compiler unavailable");
        Path sDir = Files.createDirectories(temp.resolve("tail-src"));
        Path bDir = Files.createDirectories(temp.resolve("tail-bin"));
        Path file = sDir.resolve("TailFixtureMain.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        if (jc.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bDir.toString(), file.toString()) != 0) {
            throw new IllegalStateException("tail fixture compile failed");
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

    private static final String SOURCE = """
            import java.util.ArrayList;
            import java.util.List;
            public final class TailFixtureMain {
                public static void main(String[] args) {
                    int dim = args.length > 0 ? Integer.parseInt(args[0]) : 0;
                    WorldHost ow = new WorldHost(null);
                    WorldHost nether = new WorldHost(DimBase.of(-1));
                    WorldClientHost client = new WorldClientHost(DimBase.of(dim));
                    ow.tick(ow.root);
                    nether.tick(nether.root);
                    client.tick(null);
                    OpenWrappedProv open = new OpenWrappedProv();
                    System.out.println(open.unusedOp());
                    ScreenA sa = new ScreenA();
                    sa.init();
                    sa.click(0);
                    ScreenOpen so = new ScreenOpen();
                    so.init();
                    so.click(0);
                    BaseCarver bc = args.length > 1 ? new LeakyCarver() : new BaseCarver();
                    System.out.println(new LeakyCarvedProv(bc).liveOp());
                    System.out.println(new SuperHostChild(new LiveSuperTarget()).callPing());
                }
            }
            class LiveSuperTarget { int ping() { return 11; } }
            class SuperHostBase {
                final LiveSuperTarget target;
                SuperHostBase(LiveSuperTarget t) { this.target = t; }
                int callPing() { return target.ping(); }
            }
            class SuperHostChild extends SuperHostBase {
                SuperHostChild(LiveSuperTarget t) { super(t); }
                int callPing() { return super.callPing(); }
            }
            interface IProv { int liveOp(); int unusedOp(); }
            class SafeCarver { void carve(IProv p, int x) { System.out.println(x); } }
            class BaseCarver { void carve(IProv p, int x) { System.out.println(x); } }
            class LeakyCarver extends BaseCarver {
                void carve(IProv p, int x) { System.out.println(p.unusedOp() + x); }
            }
            class WrappedGenProv implements IProv {
                final SafeCarver carver = new SafeCarver();
                public int liveOp() { carver.carve(this, 1); return 7; }
                public int unusedOp() { return 9; }
            }
            class LeakyCarvedProv implements IProv {
                final BaseCarver carver;
                LeakyCarvedProv(BaseCarver c) { this.carver = c; }
                public int liveOp() { carver.carve(this, 2); return 8; }
                public int unusedOp() { return 10; }
            }
            class OpenWrappedProv implements IProv {
                public int liveOp() { return 1; }
                public int unusedOp() { return 2; }
            }
            class WrappedHolder implements IProv {
                private final int tag;
                private final IProv inner;
                WrappedHolder(int tag, IProv inner) { this.tag = tag; this.inner = inner; }
                public int liveOp() { return inner.liveOp(); }
                public int unusedOp() { return tag; }
            }
            abstract class DimBase {
                abstract IProv getProv();
                static DimBase of(int d) {
                    if (d == -1) return new HellDim();
                    if (d == 0) return new OverDim();
                    if (d == 1) return new DeadSkyProvider();
                    return null;
                }
            }
            class LiveOverworldGen implements IProv {
                public int liveOp() { return 3; }
                public int unusedOp() { return 4; }
            }
            class OverDim extends DimBase { IProv getProv() { return new WrappedGenProv(); } }
            class HellDim extends DimBase { IProv getProv() { return new WrappedGenProv(); } }
            class DeadSkyGen implements IProv {
                public int liveOp() { return 5; }
                public int unusedOp() { return 6; }
            }
            class DeadSkyProvider extends DimBase { IProv getProv() { return new DeadSkyGen(); } }
            class WorldHost {
                final DimBase dim;
                final IProv root;
                WorldHost(DimBase d) {
                    if (d != null) this.dim = d;
                    else this.dim = DimBase.of(0);
                    this.root = makeRoot();
                }
                WorldHost(DimBase d, int unused) { this.dim = d; this.root = makeRoot(); }
                IProv makeRoot() { return new WrappedHolder(1, dim.getProv()); }
                void tick(IProv p) { if (p != null) System.out.println(p.liveOp()); }
            }
            class WorldClientHost extends WorldHost {
                WorldClientHost(DimBase d) { super(d, 0); }
                IProv makeRoot() { return new LiveOverworldGen(); }
            }
            class BtnBase {
                final int id; boolean enabled = true;
                BtnBase(int id) { this.id = id; }
            }
            class ScreenBase {
                protected List buttons = new ArrayList();
                void click(int i) {
                    BtnBase b = (BtnBase) buttons.get(i);
                    actionPerformed(b);
                }
                void actionPerformed(BtnBase b) { }
            }
            class SlotFixture {
                void init(List l, int a, int b) { }
                void actionPerformed(BtnBase b) { if (b.enabled) System.out.println(b.id); }
            }
            class LiveSlot {
                void actionPerformed(BtnBase b) { if (b.enabled) System.out.println(b.id); }
            }
            class ScreenA extends ScreenBase {
                final SlotFixture slot = new SlotFixture();
                void init() {
                    buttons.add(new BtnBase(0));
                    buttons.add(new BtnBase(1));
                    slot.init(buttons, 4, 5);
                }
                void actionPerformed(BtnBase b) {
                    if (!b.enabled) return;
                    if (b.id == 0) System.out.println(0);
                    else if (b.id == 1) System.out.println(1);
                    else slot.actionPerformed(b);
                }
            }
            class ScreenOpen extends ScreenBase {
                final LiveSlot slot = new LiveSlot();
                void init() { buttons.add(new BtnBase(0)); }
                void actionPerformed(BtnBase b) {
                    if (!b.enabled) return;
                    if (b.id == 1) System.out.println(1);
                    else slot.actionPerformed(b);
                }
            }
            """;
}
