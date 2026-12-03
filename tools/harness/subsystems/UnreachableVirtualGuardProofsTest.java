import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Positive and fail-closed negative synthetic fixtures for {@link UnreachableVirtualGuardProofs}.
 */
final class UnreachableVirtualGuardProofsTest {
    private UnreachableVirtualGuardProofsTest() { }

    static void run(Path temp) throws Exception {
        Map<String, UnreachableClassFile.Cls> classes = compile(temp);
        Map<String, UnreachableAnalyzer.Finding> f = UnreachableAnalyzer.analyze(classes).findings();

        require(hasDeadMethod(f, "VirtualGuardFixture$AnimBase#legacyFind()I"),
                "missed Animal legacy method under isAI=true: " + f);
        require(hasDeadMethod(f, "VirtualGuardFixture$AnimBase#legacyHelper()V"),
                "missed Animal legacy helper called only from legacyFind: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$CreatureBase#legacyFind()I"),
                "Monster still uses CreatureBase#legacyFind: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$OpenAnim#openFind()I"),
                "non-constant subclass guard falsely pruned OpenAnim: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$AliasedAnim#aliasedFind()I"),
                "aliased non-this virtual call falsely pruned AliasedAnim: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$TrySub#caughtFind()I"),
                "try-catch join after guard falsely pruned TrySub: " + f);
        require(hasDeadMethod(f, "VirtualGuardFixture$UnusedBlk#tex()I"),
                "missed field-type-narrowed orphan override UnusedBlk#tex: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$WoodBlk#tex()I"),
                "live Stairs target WoodBlk#tex falsely marked dead: " + f);
        require(!hasDeadMethod(f, "VirtualGuardFixture$MutableBlk#mtex()I"),
                "mutable field falsely narrowed MutableHolder#blk: " + f);
    }

    private static boolean hasDeadMethod(Map<String, UnreachableAnalyzer.Finding> f, String target) {
        return f.containsKey("method\t" + target);
    }

    private static void require(boolean cond, String msg) {
        if (!cond) throw new IllegalStateException(msg);
    }

    private static Map<String, UnreachableClassFile.Cls> compile(Path temp) throws Exception {
        Path dir = Files.createTempDirectory(temp, "vguard-");
        String src = """
                public class VirtualGuardFixture {
                    static boolean runtimeFlag = true;
                    static class CreatureBase {
                        boolean isNewAi() { return false; }
                        void update() {
                            if (this.isNewAi()) newAi(); else legacyTick();
                        }
                        void newAi() {}
                        void legacyTick() { legacyFind(); }
                        int legacyFind() { return 1; }
                    }
                    static class MonsterSub extends CreatureBase {}
                    static class AnimBase extends CreatureBase {
                        @Override boolean isNewAi() { return true; }
                        @Override int legacyFind() { legacyHelper(); return 2; }
                        void legacyHelper() {}
                    }
                    static class OpenBase {
                        boolean flag() { return false; }
                        void tick() { if (!flag()) openFind(); }
                        int openFind() { return 0; }
                    }
                    static class OpenAnim extends OpenBase {
                        @Override boolean flag() { return VirtualGuardFixture.runtimeFlag; }
                        @Override int openFind() { return 3; }
                    }
                    static class AliasedBase {
                        boolean flag() { return false; }
                        void tick(AliasedBase other) {
                            if (!this.flag()) this.aliasedFind();
                            if (other != null) other.aliasedFind();
                        }
                        int aliasedFind() { return 1; }
                    }
                    static class AliasedAnim extends AliasedBase {
                        @Override boolean flag() { return true; }
                        @Override int aliasedFind() { return 4; }
                    }
                    static class TryBase {
                        boolean flag() { return false; }
                        void tick(int x) {
                            try {
                                if (!this.flag()) { if (x > 0) throw new RuntimeException(); }
                                else { if (x == 0) throw new RuntimeException(); }
                            } catch (RuntimeException ex) {
                                this.caughtFind();
                            }
                        }
                        int caughtFind() { return 5; }
                    }
                    static class TrySub extends TryBase {
                        @Override boolean flag() { return true; }
                        @Override int caughtFind() { return 6; }
                    }
                    static class Blk {
                        Blk chain(int x) { return this; }
                        int tex() { return 0; }
                    }
                    static class WoodBlk extends Blk {
                        @Override int tex() { return 1; }
                    }
                    static class UnusedBlk extends Blk {
                        @Override int tex() { return 2; }
                    }
                    static class MBlk {
                        MBlk chain(int x) { return this; }
                        int mtex() { return 0; }
                    }
                    static class MutableBlk extends MBlk {
                        @Override int mtex() { return 3; }
                    }
                    static final Blk WOOD = new WoodBlk().chain(7);
                    static final Blk UNUSED = new UnusedBlk().chain(8);
                    static final MBlk MUT = new MutableBlk().chain(9);
                    static class StairsHolder {
                        Blk b;
                        StairsHolder(Blk b) { this.b = b; }
                        int callTex() { return b.tex(); }
                    }
                    static class MutableHolder {
                        MBlk b;
                        MutableHolder(MBlk b) { this.b = b; }
                        int callTex(MBlk alt) { this.b = alt; return b.mtex(); }
                    }
                    public static void main(String[] args) {
                        new MonsterSub().update();
                        new AnimBase().update();
                        new OpenAnim().tick();
                        AliasedAnim a = new AliasedAnim();
                        a.tick(a);
                        new TrySub().tick(0);
                        new TrySub().tick(1);
                        new StairsHolder(WOOD).callTex();
                        if (UNUSED != null) UNUSED.toString();
                        new MutableHolder(MUT).callTex(MUT);
                    }
                }
                """;
        Path file = dir.resolve("VirtualGuardFixture.java");
        Files.writeString(file, src, StandardCharsets.UTF_8);
        JavaCompiler jc = ToolProvider.getSystemJavaCompiler();
        if (jc == null || jc.run(null, null, null, "-d", dir.toString(), file.toString()) != 0) {
            throw new IllegalStateException("javac failed");
        }
        try (var stream = Files.list(dir)) {
            Map<String, UnreachableClassFile.Cls> out = new java.util.TreeMap<>();
            for (Path p : stream.filter(x -> x.toString().endsWith(".class")).toList()) {
                UnreachableClassFile.Cls c = UnreachableClassFile.read(Files.readAllBytes(p));
                out.put(c.name(), c);
            }
            return out;
        }
    }
}
