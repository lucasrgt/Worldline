package worldline.atlas;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Reads the frozen render scenes, which the evidence manifest does not list. */
final class AtlasRenderCases {
    private static final String SCENES = "oracles/rendering/scenes/";
    private static final String SUFFIX = ".evidence";

    private AtlasRenderCases() {}

    static List<AtlasCaseFiles.Case> read(Path root) throws IOException {
        AtlasCaseFiles.Case origin = new AtlasCaseFiles.Case(AtlasSchema.SCOPE, "vanilla", "rendering");
        List<Path> files = new ArrayList<Path>();
        try (DirectoryStream<Path> found = Files.newDirectoryStream(root.resolve(origin.folder()),
                "*" + SUFFIX)) {
            for (Path file : found) files.add(file);
        }
        Collections.sort(files);
        List<AtlasCaseFiles.Case> cases = new ArrayList<AtlasCaseFiles.Case>();
        for (Path file : files) {
            String name = file.getFileName().toString();
            name = name.substring(0, name.length() - SUFFIX.length());
            Path scene = root.resolve(SCENES + name + ".scene");
            cases.add(origin.with(name, AtlasHashes.sha256(Files.readAllBytes(file)),
                    origin.folder() + "/" + name + SUFFIX,
                    Files.isRegularFile(scene) ? AtlasCaseFiles.comment(scene) : ""));
        }
        return cases;
    }
}
