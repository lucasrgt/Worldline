import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed synthetic fixtures for {@link UnreachableShadowedCallerProofs}: a
 * {@code this.m()} call inside a base method that every subclass overrides is no caller of the
 * subclass's {@code m}; a {@code super} call, a call on another receiver or an inherited caller is.
 */
final class UnreachableShadowedCallerProofsTest {
    private UnreachableShadowedCallerProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(compile(temp)).findings();
        require(f.containsKey("method\tScClient#weather()V"), "missed shadowed ScClient#weather: " + f);
        require(!f.containsKey("method\tScSuper#weather()V"), "super-called ScSuper#weather marked dead: " + f);
        require(!f.containsKey("method\tScOther#weather()V"), "ScOther#weather, called on a field, marked dead: " + f);
        require(!f.containsKey("method\tScInherit#weather()V"), "ScInherit#weather, inherited tick, marked dead: " + f);
        require(!f.containsKey("method\tScBase#weather()V"), "live ScBase#weather marked dead: " + f);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("JDK compiler unavailable");
        Path src = Files.createDirectories(temp.resolve("sc-src"));
        Path bin = Files.createDirectories(temp.resolve("sc-bin"));
        Path file = src.resolve("ScMain.java");
        Files.writeString(file, SOURCE, StandardCharsets.UTF_8);
        int exit = compiler.run(null, null, null, "-encoding", "UTF-8", "--release", "21",
                "-d", bin.toString(), file.toString());
        if (exit != 0) throw new IllegalStateException("shadowed-caller fixture compile failed");
        Map<String, UnreachableClassFile.Cls> map = new LinkedHashMap<>();
        try (var stream = Files.list(bin)) {
            for (Path cls : stream.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                UnreachableClassFile.Cls info = UnreachableClassFile.read(Files.readAllBytes(cls));
                map.put(info.name(), info);
            }
        }
        return map;
    }

    private static final String SOURCE = """
            public final class ScMain {
                public static void main(String[] args) {
                    ScBase[] all = {new ScBase(), new ScClient(), new ScOther(), new ScInherit()};
                    for (ScBase b : all) b.tick();
                    ScBase2[] other = {new ScBase2(), new ScSuper()};
                    for (ScBase2 b : other) b.tick();
                    new ScHolder().run(args.length);
                }
            }
            class ScBase {
                int rain;
                void tick() { weather(); rain++; }
                void weather() { if (rain > 3) rain = 0; }
            }
            class ScClient extends ScBase {
                void tick() { rain += 2; }
                void weather() { if (rain > 9) rain = 1; }
            }
            class ScBase2 {
                int rain;
                void tick() { weather(); rain++; }
                void weather() { if (rain > 3) rain = 0; }
            }
            class ScSuper extends ScBase2 {
                void tick() { super.tick(); }
                void weather() { if (rain > 7) rain = 2; }
            }
            class ScOther extends ScBase {
                void tick() { rain += 3; }
                void weather() { if (rain > 5) rain = 4; }
            }
            class ScInheritBase extends ScBase {
                void weather() { if (rain > 6) rain = 5; }
            }
            class ScInherit extends ScInheritBase {
                void weather() { if (rain > 8) rain = 6; }
            }
            class ScHolder {
                ScOther held = new ScOther();
                void run(int n) { if (n > 0) held.weather(); }
            }
            """;
}
