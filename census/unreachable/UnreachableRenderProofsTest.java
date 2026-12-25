import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative synthetic fixtures for {@link UnreachableStringPrefixProofs}
 * and {@link UnreachableListElemProofs}.
 */
final class UnreachableRenderProofsTest {
    private UnreachableRenderProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        require(f.containsKey("method\tRenderProofFixture$TexCache#deadUnwrap()V"),
                "missed deadUnwrap under impossible ## prefix: " + f);
        require(!f.containsKey("method\tRenderProofFixture$TexCache#liveClamp()V"),
                "live %clamp% path falsely marked dead: " + f);
        require(!f.containsKey("method\tRenderProofFixture$TexCache#liveOpenPrefix()V"),
                "open runtime prefix falsely marked dead: " + f);
        require(!f.containsKey("method\tRenderProofFixture$TexCache#liveEscapedMap()V"),
                "escaped map key prefix falsely marked dead: " + f);

        require(f.containsKey("method\tRenderProofFixture$SlotHelper#deadAction(LRenderProofFixture$Btn;)V"),
                "missed dead SlotHelper.deadAction after exhaustive list IDs: " + f);
        require(!f.containsKey("method\tRenderProofFixture$SlotHelper#liveDynamicAction(LRenderProofFixture$Btn;)V"),
                "dynamic button ID list falsely marked dead: " + f);
        require(!f.containsKey("method\tRenderProofFixture$SlotHelper#liveEscapedAction(LRenderProofFixture$Btn;)V"),
                "escaped button list falsely marked dead: " + f);
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new IllegalStateException(msg);
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        Path dir = Files.createTempDirectory(temp, "render-proofs-");
        Path file = dir.resolve("RenderProofFixture.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        require(javac != null, "JDK compiler unavailable");
        int rc = javac.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", dir.toString(), file.toString());
        require(rc == 0, "render proofs fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(dir)) {
            for (Path p : stream.filter(x -> x.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls c = UnreachableClassFile.read(Files.readAllBytes(p));
                map.put(c.name(), c);
            }
        }
        return map;
    }

    private static final String SOURCE = """
            import java.util.ArrayList;
            import java.util.HashMap;
            import java.util.Iterator;
            import java.util.List;
            public class RenderProofFixture {
                static class TexCache {
                    private final HashMap<String, Integer> map = new HashMap<>();
                    private final HashMap<String, Integer> escaped = new HashMap<>();
                    void load(String s) {
                        if (s.startsWith("##")) deadUnwrap();
                        else if (s.startsWith("%clamp%")) liveClamp();
                        map.put(s, 1);
                    }
                    void refresh() {
                        for (Iterator<String> it = map.keySet().iterator(); it.hasNext(); ) {
                            String k = it.next();
                            if (k.startsWith("##")) deadUnwrap();
                        }
                    }
                    void checkOpen(String runtime) {
                        if (runtime.startsWith("##")) liveOpenPrefix();
                    }
                    void checkEscaped(HashMap<String, Integer> ext, String runtime) {
                        escaped.put("/ok.png", 1);
                        ext.putAll(escaped);
                        escaped.put(runtime, 2);
                        for (String k : escaped.keySet()) {
                            if (k.startsWith("##")) liveEscapedMap();
                        }
                    }
                    private void deadUnwrap() {}
                    private void liveClamp() {}
                    private void liveOpenPrefix() {}
                    private void liveEscapedMap() {}
                }
                static class Btn {
                    final int id;
                    Btn(int id) { this.id = id; }
                }
                static class SmallBtn extends Btn {
                    SmallBtn(int id, int w) { super(id); }
                }
                static class SlotHelper {
                    void register(List<Btn> unused, int a, int b) {}
                    void deadAction(Btn b) {}
                    void liveDynamicAction(Btn b) {}
                    void liveEscapedAction(Btn b) {}
                }
                static class Screen {
                    protected List<Btn> controls = new ArrayList<>();
                    void click(int idx) {
                        Btn b = controls.get(idx);
                        actionPerformed(b);
                    }
                    protected void actionPerformed(Btn b) {}
                }
                static class ClosedScreen extends Screen {
                    SlotHelper slot = new SlotHelper();
                    void init() {
                        slot.register(controls, 4, 5);
                        controls.add(new Btn(1));
                        controls.add(new SmallBtn(2, 100));
                    }
                    @Override protected void actionPerformed(Btn b) {
                        if (b.id == 1) return;
                        else if (b.id == 2) return;
                        else slot.deadAction(b);
                    }
                }
                static class DynamicScreen extends Screen {
                    SlotHelper slot = new SlotHelper();
                    void init(int n) {
                        for (int i = 0; i < n; i++) controls.add(new Btn(i));
                    }
                    @Override protected void actionPerformed(Btn b) {
                        if (b.id == 1) return;
                        else slot.liveDynamicAction(b);
                    }
                }
                static class EscapedScreen {
                    protected List<Btn> controls2 = new ArrayList<>();
                    SlotHelper slot = new SlotHelper();
                    void click(int idx) { actionPerformed(controls2.get(idx)); }
                    void init(List<Btn> sink) {
                        controls2.add(new Btn(1));
                        sink.addAll(controls2);
                    }
                    protected void actionPerformed(Btn b) {
                        if (b.id == 1) return;
                        else slot.liveEscapedAction(b);
                    }
                }
                public static void main(String[] args) {
                    TexCache tc = new TexCache();
                    tc.load("/terrain.png");
                    tc.load("%clamp%/shadow.png");
                    tc.load(new StringBuilder().append("/armor/").append(args.length).toString());
                    tc.refresh();
                    if (args.length > 0) {
                        tc.checkOpen(args[0]);
                        tc.checkEscaped(new HashMap<>(), args[0]);
                    }
                    ClosedScreen cs = new ClosedScreen(); cs.init(); cs.click(0);
                    DynamicScreen ds = new DynamicScreen(); ds.init(args.length); ds.click(0);
                    EscapedScreen es = new EscapedScreen(); es.init(new ArrayList<>()); es.click(0);
                }
            }
            """;
}
