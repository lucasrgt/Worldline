import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Selects physical-line-budgeted tools while smoke runners use statement budgets. */
final class VerificationRoots {
    private VerificationRoots() { }

    static List<Path> read(Path root) throws IOException {
        List<Path> roots = new ArrayList<>();
        for (String tree : HarnessLayout.TOOLS) add(root, root.resolve(tree), roots);
        return roots;
    }

    /** A tool tree, split around the smoke runners, which keep statement budgets instead. */
    private static void add(Path root, Path tree, List<Path> roots) throws IOException {
        if (!Files.isDirectory(tree)) return;
        Path runners = root.resolve(HarnessLayout.RUNNERS);
        if (tree.equals(runners)) return;
        if (!runners.startsWith(tree)) { roots.add(tree); return; }
        try (Stream<Path> paths = Files.list(tree)) {
            for (Path child : paths.sorted().toList())
                if (Files.isDirectory(child)) add(root, child, roots);
                else roots.add(child);
        }
    }
}
