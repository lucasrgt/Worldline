import java.io.IOException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

/** Aggregates all mechanically computed documentation values in sorted key order. */
final class DocValueCatalog {
    private DocValueCatalog() { }

    static Map<String, String> compute(Path root) throws IOException {
        Map<String, String> values = new TreeMap<>();
        DocValueEvidence.collect(root, values);
        DocValueDomains.collect(root, values);
        DocValueCoverage.collect(root, values);
        DocValueCensus.collect(root, values);
        DocValueBackport.collect(root, values);
        DocValueTables.collect(root, values);
        DocValuePlaytest.collect(root, values);
        DocValueAtlas.collect(root, values);
        return Collections.unmodifiableMap(values);
    }
}
