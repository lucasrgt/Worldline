import java.io.IOException;
import java.io.Reader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Validates the proof, documentation, semantic-map, and behavior-atlas contract of one milestone. */
final class MilestoneContract {
    private static final String HASH = "[0-9a-f]{64}";
    private final Path root, directory, build;
    private final String id;
    private final Properties descriptor = new Properties();

    MilestoneContract(Path root, String id, Path build) throws IOException {
        this.root = root; this.id = id; this.build = build;
        this.directory = root.resolve("evidence/b1.7.3/vanilla/protocol/smokes").resolve(id).normalize();
        load(directory.resolve("smoke.properties"), descriptor);
        PlaytestKeys.read(descriptor);
    }

    boolean officialRuntime() {
        return !"tooling-cycle".equals(descriptor.getProperty("qualification.proof"));
    }

    boolean tooling() { return "tooling".equals(descriptor.getProperty("candidate.kind")); }
    String signature() { return descriptor.getProperty("expected.signature", "").trim(); }

    private void validateMappingHashes() {
        for (String key : descriptor.stringPropertyNames()) {
            String normalized = key.toLowerCase();
            if (normalized.contains("mapping") && normalized.endsWith(".sha256"))
                require(value(key).matches(HASH), key + " must be a frozen SHA-256");
        }
    }

    void validateAtlas(Path apiOutput) throws Exception {
        require(Files.isDirectory(apiOutput), "candidate API output is missing");
        try (URLClassLoader loader = new URLClassLoader(new URL[] {apiOutput.toUri().toURL()}, null)) {
            Class<?> type = Class.forName("worldline.api.WorldlineBehavior", true, loader);
            Method require = type.getMethod("require", String.class);
            Object progress = atlasValue(require, id);
            String explicit = descriptor.getProperty("behavior");
            if (progress != null) require(explicit != null && !explicit.isBlank(),
                    id + " resolves in the behavior Atlas but smoke.properties has no behavior key");
            if (explicit == null || explicit.isBlank()) return;
            Object behavior = atlasValue(require, explicit.trim());
            require(behavior != null, "behavior Atlas has no token " + explicit.trim());
            require(progress == null || progress.equals(behavior),
                    id + " conflicts with its explicit Atlas behavior " + explicit.trim());
            String atlas = (String) type.getMethod("atlasId").invoke(behavior);
            require(atlas.equals("atlas.scenario." + explicit.trim()), "behavior Atlas id drifted: " + atlas);
        }
    }

    void validateCompiledAtlas() throws Exception {
        String[] modules = {"api", "extensions", "invariants", "semantics", "trace",
                "minimization", "atlas"};
        List<URL> urls = new ArrayList<>();
        for (String module : modules) {
            Path output = build.resolve("classes").resolve(module);
            require(Files.isDirectory(output), "candidate " + module + " output is missing");
            urls.add(output.toUri().toURL());
        }
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            Class<?> sync = Class.forName("worldline.atlas.AtlasSynchronization", true, loader);
            Method validate = sync.getMethod("validate", Path.class, String.class);
            try { validate.invoke(null, root, id); }
            catch (InvocationTargetException error) {
                Throwable cause = error.getCause();
                if (cause instanceof Exception) throw (Exception) cause;
                throw error;
            }
        }
    }

    static void validateAllCompiledAtlas(Path root, Path build) throws Exception {
        String[] modules = {"api", "extensions", "invariants", "semantics", "trace",
                "minimization", "atlas"};
        List<URL> urls = new ArrayList<>();
        for (String module : modules) urls.add(build.resolve("classes").resolve(module)
                .toUri().toURL());
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), null)) {
            Class<?> sync = Class.forName("worldline.atlas.AtlasSynchronization", true, loader);
            Method validate = sync.getMethod("validateAll", Path.class);
            try { validate.invoke(null, root); }
            catch (InvocationTargetException error) {
                Throwable cause = error.getCause();
                if (cause instanceof Exception) throw (Exception) cause;
                throw error;
            }
        }
    }

    void validatePlaytest(Path api, Path testmodel, Path testapi) throws Exception {
        String behavior = descriptor.getProperty("behavior");
        if (behavior == null || behavior.isBlank()) {
            validateToolingContract(api);
            return;
        }
        require("behavior-evidence".equals(descriptor.getProperty("qualification.playtest"))
                        || "equatable".equals(descriptor.getProperty("playtest.evidence")),
                "Atlas behavior must expose equatable Playtest evidence");
        URL[] urls = {api.toUri().toURL(), testmodel.toUri().toURL(), testapi.toUri().toURL()};
        try (URLClassLoader loader = new URLClassLoader(urls, null)) {
            Class<?> expectation = Class.forName("org.lazuria.playtest.BehaviorExpectation", true, loader);
            Class<?> atlas = Class.forName("worldline.api.WorldlineBehavior", true, loader);
            expectation.getMethod("toMatchVanilla", atlas, String.class, String.class);
            expectation.getMethod("toMatchVanilla", String.class, String.class, String.class);
        }
    }

    private void validateToolingContract(Path api) throws Exception {
        String contract = descriptor.getProperty("playtest.contract");
        if (contract == null || contract.isBlank()) return;
        try (URLClassLoader loader = new URLClassLoader(new URL[] {api.toUri().toURL()}, null)) {
            Class<?> type = Class.forName("worldline.api.WorldlineContract", true, loader);
            Object resolved = type.getMethod("require", String.class).invoke(null, contract.trim());
            require(resolved != null, "Playtest contract did not resolve " + contract.trim());
        }
    }

    static void selfTest() {
        validateToolingQualification("m1-example", "trace-divergence",
                "atlas.experiment.m1-example", "contract-evidence", "", "");
        validateToolingQualification("m1-draft", null, "not-applicable", "not-applicable",
                "draft has no experiment", "draft has no contract");
        expectQualificationFailure("m1-example", "trace-divergence",
                "atlas.experiment.wrong", "contract-evidence", "", "");
        expectQualificationFailure("m1-example", null,
                "atlas.experiment.m1-example", "contract-evidence", "", "");
    }

    private static void validateToolingQualification(String milestone, String contract,
            String atlas, String testkit, String atlasReason, String testkitReason) {
        if ("contract-evidence".equals(testkit)) {
            require(contract != null && !contract.isBlank(),
                    "contract-evidence requires playtest.contract");
            require(("atlas.experiment." + milestone).equals(atlas),
                    "tooling contract qualification must name its Atlas experiment");
            return;
        }
        require("not-applicable".equals(atlas),
                "qualification.atlas must name the tooling experiment or be not-applicable");
        require(atlasReason != null && !atlasReason.isBlank(),
                "Atlas non-applicability requires qualification.atlas.reason");
        require("not-applicable".equals(testkit),
                "qualification.playtest must be contract-evidence or not-applicable");
        require(testkitReason != null && !testkitReason.isBlank(),
                "Playtest non-applicability requires qualification.playtest.reason");
    }

    private static void expectQualificationFailure(String milestone, String contract,
            String atlas, String testkit, String atlasReason, String testkitReason) {
        try {
            validateToolingQualification(milestone, contract, atlas, testkit, atlasReason, testkitReason);
            throw new IllegalStateException("invalid tooling qualification was accepted");
        } catch (IllegalStateException expected) {
            if ("invalid tooling qualification was accepted".equals(expected.getMessage())) throw expected;
        }
    }

    private static Object atlasValue(Method method, String value) throws Exception {
        try { return method.invoke(null, value); }
        catch (InvocationTargetException error) {
            if (error.getCause() instanceof IllegalArgumentException) return null;
            throw error;
        }
    }

    private boolean strict() throws Exception {
        if (descriptor.getProperty("qualification.schema") != null) return true;
        int ordinal = ordinal();
        if (ordinal >= 470) return true;
        String base = System.getenv("WORLDLINE_CANDIDATE_BASE");
        if (base == null || base.isBlank()) return false;
        return status(List.of("git", "cat-file", "-e",
                base + ":evidence/b1.7.3/vanilla/protocol/smokes/" + id + "/smoke.properties")) != 0;
    }

    private int ordinal() {
        if (!id.startsWith("m")) return -1;
        int end = 1; while (end < id.length() && Character.isDigit(id.charAt(end))) end++;
        try { return Integer.parseInt(id.substring(1, end)); }
        catch (NumberFormatException error) { return -1; }
    }

    private Path qualifiedPath(String key) {
        Path path = root.resolve(value(key)).normalize();
        require(path.startsWith(root), key + " escapes the repository");
        return path;
    }

    private int status(List<String> command) throws Exception {
        Process process = new ProcessBuilder(new ArrayList<>(command)).directory(root.toFile())
                .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
        if (!process.waitFor(60, TimeUnit.SECONDS)) {
            process.destroyForcibly(); throw new IllegalStateException(command.get(0) + " timed out");
        }
        return process.exitValue();
    }

    private String value(String key) { return descriptor.getProperty(key, "").trim(); }
    private String relative(Path path) { return root.relativize(path).toString().replace('\\', '/'); }
    private static void load(Path path, Properties target) throws IOException {
        StrictProperties.load(path, target);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
