import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

/**
 * Entry point: {@code java contracts/tools/Contracts.java check|generate}. It compiles the other sources of this
 * directory and runs them; {@code check} is the gate step (drift check, self-test, generator compiled for Java 8).
 */
public final class Contracts {
    private Contracts() {}

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 0 || !List.of("check", "drift", "generate", "hook-coverage").contains(arguments[0])) {
            System.err.println("usage: java contracts/tools/Contracts.java check|generate [--verify]|drift [FORMAT...]|hook-coverage");
            System.exit(2);
        }
        Path root = Path.of("").toAbsolutePath().normalize();
        Path classes = compile(root);
        try (URLClassLoader loader = new URLClassLoader(new URL[] {classes.toUri().toURL()},
                Contracts.class.getClassLoader())) {
            if (arguments[0].equals("generate")) {
                run(loader, "ContractGenerate", java.util.Arrays.copyOfRange(arguments, 1, arguments.length));
                return;
            }
            if (arguments[0].equals("hook-coverage")) { run(loader, "HookCoverage", new String[0]); return; }
            if (arguments[0].equals("drift")) {
                run(loader, "ContractsCheck", java.util.Arrays.copyOfRange(arguments, 1, arguments.length));
                return;
            }
            run(loader, "ContractsCheck", new String[0]);
            run(loader, "ContractsSelfTest", new String[0]);
            run(loader, "ContractGenerate", new String[] {"--verify"});
        } catch (InvocationTargetException error) {
            Throwable cause = error.getCause();
            System.err.println("contracts failed: " + cause.getMessage());
            System.exit(1);
        }
    }

    private static Path compile(Path root) throws Exception {
        Path classes = root.resolve(".worldline/contracts-tool/classes");
        Files.createDirectories(classes);
        List<String> arguments = new ArrayList<>(List.of("--release", "21", "-encoding", "UTF-8", "-Xlint:all",
                "-Werror", "-d", classes.toString()));
        try (Stream<Path> stream = Files.list(root.resolve("contracts/tools"))) {
            stream.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !path.getFileName().toString().equals("Contracts.java"))
                    .sorted().forEach(path -> arguments.add(path.toString()));
        }
        arguments.add(root.resolve("oracles/harness/HexDigest.java").toString());
        arguments.add(root.resolve("oracles/harness/MiniJson.java").toString());
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null || compiler.run(null, null, null, arguments.toArray(String[]::new)) != 0)
            throw new IllegalStateException("contracts/tools does not compile");
        return classes;
    }

    private static void run(ClassLoader loader, String type, String[] arguments) throws Exception {
        java.lang.reflect.Method main = loader.loadClass(type).getDeclaredMethod("main", String[].class);
        main.setAccessible(true);
        main.invoke(null, (Object) arguments);
    }
}
