import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Generates both sides from {@code contracts/}: Java 8 sources for Worldline and the Java lazuli-loader, and Rust
 * modules for lazuli-oracle and lazuli-hooks, under the ignored {@code .worldline/contracts/}.
 */
final class ContractGenerate {
    static final String OUTPUT = ".worldline/contracts";
    private static final String WORLDLINE = "worldline.contracts";
    private static final String LOADER = "lazuli.loader.contracts";
    private static final String HOOKS = "lazuli.loader.hooks";

    private final Path root;
    private final Path output;
    final List<Path> written = new ArrayList<>();

    ContractGenerate(Path root) {
        this.root = root;
        this.output = root.resolve(OUTPUT);
    }

    /** {@code generate [--verify]}: write the output; with --verify, also compile the Java with --release 8. */
    public static void main(String[] arguments) throws Exception {
        ContractGenerate generate = new ContractGenerate(Path.of("").toAbsolutePath().normalize());
        generate.run();
        if (List.of(arguments).contains("--verify")) {
            generate.compileJava();
            HookCoverage.check(generate.root, generate.output);
        }
        System.out.println("  contracts generator: " + generate.written.size() + " files under " + OUTPUT);
    }

    void run() throws IOException {
        clear();
        List<ContractSchema> schemas = ContractSchema.readAll(root);
        List<String> modules = new ArrayList<>();
        for (ContractSchema schema : schemas) {
            String name = ContractJava.className(schema) + ".java";
            write("java/worldline/" + WORLDLINE.replace('.', '/') + "/" + name, ContractJava.emit(schema, WORLDLINE));
            write("java/lazuli-loader/" + LOADER.replace('.', '/') + "/" + name, ContractJava.emit(schema, LOADER));
            write("rust/lazuli-oracle/src/contracts/" + ContractRust.module(schema) + ".rs", ContractRust.emit(schema));
            modules.add(ContractRust.module(schema));
        }
        StringBuilder mod = new StringBuilder("//! Generated from contracts/formats. Do not edit.\n\n");
        mod.append("pub mod runtime;\n");
        for (String module : modules) mod.append("pub mod ").append(module).append(";\n");
        write("rust/lazuli-oracle/src/contracts/mod.rs", mod.toString());
        write("rust/lazuli-oracle/src/contracts/runtime.rs",
                Files.readString(root.resolve("tools/contracts/rust/runtime.rs"), StandardCharsets.UTF_8));
        write("rust/lazuli-oracle/src/lib.rs",
                "//! Generated crate root for compiling the contracts alone.\n\npub mod contracts;\n");
        HookSurface surface = HookSurface.read(root.resolve("contracts/hooks/surface.idl"));
        write("java/lazuli-loader/" + HOOKS.replace('.', '/') + "/HookSurface.java", HookEmit.java(surface, HOOKS));
        HookCensus census = HookCensus.read(root, surface.census);
        write("hooks/bindings.tsv", census.manifest());
        write("java/lazuli-loader/" + HOOKS.replace('.', '/') + "/CensusHooks.java", HookCensusEmit.java(census));
        write("rust/lazuli-hooks/Cargo.toml", "[package]\nname = \"lazuli-hooks\"\nversion = \"0.1.0\"\nedition = \"2021\"\npublish = false\n");
        write("rust/lazuli-hooks/src/census.rs", HookCensusEmit.rust(census));
        write("rust/lazuli-hooks/src/lib.rs", HookEmit.rust(surface) + "\npub mod census;\n");
    }

    /** Compiles every generated Java source for Java 8, proving the emitters produce valid code. */
    void compileJava() throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) throw new IllegalStateException("contracts: no system Java compiler");
        Path classes = output.resolve("classes");
        Files.createDirectories(classes);
        List<String> arguments = new ArrayList<>(List.of("--release", "8", "-Xlint:-options", "-encoding", "UTF-8",
                "-d", classes.toString()));
        for (Path path : written) if (path.toString().endsWith(".java")) arguments.add(path.toString());
        if (compiler.run(null, null, null, arguments.toArray(String[]::new)) != 0)
            throw new IllegalStateException("contracts: generated Java does not compile");
    }

    private void write(String relative, String text) throws IOException {
        Path path = output.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
        written.add(path);
    }

    private void clear() throws IOException {
        if (!output.startsWith(root.resolve(".worldline")) || !Files.exists(output)) return;
        try (Stream<Path> stream = Files.walk(output)) {
            for (Path path : stream.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
        }
    }
}
