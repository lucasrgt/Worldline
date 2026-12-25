package worldline.cli;

import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import worldline.testkit.OfficialClientSpecs;

/** {@code test run --official}: the same specs, inside the official client with its loader and mods. */
final class OfficialSpecsCommand {
    /** Options this process has answered, or names again with absolute paths. */
    private static final List<String> ANSWERED = List.of("--official", "--root", "--mod", "--mod-config", "--loader",
            "--provider", "--auto-runtime", "--acquire-runtime", "--use-project-mods", "--matrix", "--only",
            "--without", "--classpath", "--world", "--artifacts", "--snapshots", "--sources", "--runtime-lock",
            "--json", "--junit", "--html");

    private OfficialSpecsCommand() {}

    static int run(String[] arguments, TestOptions parsed, PrintStream output) throws IOException {
        if (parsed.providerExplicit && !OfficialClientSpecs.PROVIDER.equals(parsed.providerName))
            throw new IllegalArgumentException("--official has its own runtime; leave --provider out");
        OfficialClientSpecs client = OfficialClientSpecs.of(parsed.root, parsed.mods, parsed.modConfig,
                parsed.loaderName);
        try (TestSpecLoader loader = new TestSpecLoader(parsed.source, parsed.classpath)) {
            List<Path> specs = new ArrayList<>(List.of(loader.path()));
            for (Path entry : parsed.classpath) specs.add(entry.toRealPath());
            return client.run(inside(arguments, parsed, client.loader(), specs), specs,
                    absolute(parsed.artifacts).resolve("official-client"), output);
        } catch (IOException | RuntimeException failure) {
            throw failure;
        } catch (Exception failure) {
            throw new IOException("the official client did not run: " + failure.getMessage(), failure);
        }
    }

    /** The command line of the test runner in the game process, whose current folder is another one. */
    private static List<String> inside(String[] arguments, TestOptions parsed, String loader, List<Path> specs) {
        List<String> line = new ArrayList<>(List.of("test", "run", specs.get(0).toString()));
        List<String> rest = Arrays.asList(arguments).subList(3, arguments.length);
        for (int index = 0; index < rest.size(); index++) {
            String option = rest.get(index), name = option.replaceFirst("=.*", "");
            if (!ANSWERED.contains(name)) line.add(option);
            else if (option.equals("--only") || option.equals("--without")) index++;
        }
        line.addAll(List.of("--provider=" + OfficialClientSpecs.PROVIDER, "--loader=" + loader,
                "--world=" + absolute(parsed.world), "--artifacts=" + absolute(parsed.artifacts),
                "--snapshots=" + absolute(parsed.snapshots), "--sources=" + absolute(parsed.sources),
                "--runtime-lock=" + absolute(parsed.runtimeLock),
                "--json=" + absolute(parsed.json), "--junit=" + absolute(parsed.junit)));
        if (parsed.html != null) line.add("--html=" + absolute(parsed.html));
        if (specs.size() > 1) line.add("--classpath=" + String.join(File.pathSeparator,
                specs.subList(1, specs.size()).stream().map(Path::toString).toList()));
        return line;
    }

    private static Path absolute(Path path) { return path.toAbsolutePath().normalize(); }
}
