import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/** Validates the canonical behavior/Playtest identity and explicit runner descriptor schema. */
final class SmokeDescriptorSchemaCheck {
    private static final Pattern TOKEN = Pattern.compile("[a-z][a-z0-9-]{0,62}");
    private SmokeDescriptorSchemaCheck() { }
    static void execute(Path root) throws Exception {
        StrictProperties.selfTest();
        tokenSelfTest();
        int legacy = 0, qualification = 0, narratives = 0;
        for (SmokeDiscovery.Entry smoke : SmokeDiscovery.discover(root)) {
            Properties values = load(root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(smoke.id)
                    .resolve("smoke.properties"));
            require("1".equals(values.getProperty("smoke.schema")), "invalid smoke schema: " + smoke.id);
            require(smoke.id.equals(values.getProperty("id")), "smoke identity drift: " + smoke.id);
            require(smoke.runner.equals(SmokeDiscovery.normalizeRunner(values.getProperty("runner.source", ""))),
                    "runner declaration drift: " + smoke.id);
            require(hash(values, "expected.signature") && present(values, "expected.signal"),
                    "behavior identity incomplete: " + smoke.id);
            require((present(values, "playtest.contract") || present(values, "behavior")
                            || present(values, "milestone.census.claims"))
                            && present(values, "playtest.fixture")
                            && present(values, "playtest.actions") && present(values, "playtest.observations")
                            && present(values, "playtest.binding") && present(values, "playtest.evidence"),
                    "Playtest identity incomplete: " + smoke.id);
            require(token(values.getProperty("playtest.fixture")), "invalid fixture: " + smoke.id);
            require(tokenList(values.getProperty("playtest.actions")), "invalid actions: " + smoke.id);
            require(tokenList(values.getProperty("playtest.observations")),
                    "invalid observations: " + smoke.id);
            String era = values.getProperty("smoke.era", "");
            if (era.equals("qualification-v1")) {
                qualification++; require("1".equals(values.getProperty("qualification.schema")),
                        "qualification era drift: " + smoke.id);
                require("1".equals(values.getProperty("narrative.schema")),
                        "missing narrative: " + smoke.id);
                narratives++;
            } else { require(era.equals("legacy"), "unknown smoke era: " + smoke.id); legacy++; }
        }
        int total = SmokeDiscovery.discover(root).size();
        require(qualification == total - legacy && narratives == qualification,
                "smoke descriptor schema census drift");
        System.out.println("  smoke schema: " + total + " descriptors; " + narratives
                + " generated narratives");
    }
    private static boolean present(Properties values, String key) {
        return !values.getProperty(key, "").trim().isEmpty();
    }
    private static boolean hash(Properties values, String key) {
        return values.getProperty(key, "").matches("[0-9a-f]{64}");
    }
    private static boolean token(String value) { return TOKEN.matcher(value).matches(); }
    private static boolean tokenList(String value) {
        Set<String> seen = new HashSet<String>();
        for (String item : value.split(",", -1)) if (!token(item) || !seen.add(item)) return false;
        return true;
    }
    private static void tokenSelfTest() {
        require(token("arrival-contact") && tokenList("exit,reentry"), "token self-test failed");
        require(!token("Uppercase") && !token(new String(new char[64]).replace('\0', 'a')),
                "token bound self-test failed");
        require(!tokenList("exit,exit") && !tokenList("exit,"), "token list self-test failed");
    }
    private static Properties load(Path path) throws Exception {
        return PlaytestKeys.read(StrictProperties.load(path));
    }
    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
