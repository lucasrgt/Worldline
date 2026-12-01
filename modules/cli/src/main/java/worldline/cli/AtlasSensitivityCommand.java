package worldline.cli;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

/** Displays the case observations from a local mapped-twin sensitivity run. */
final class AtlasSensitivityCommand {
    private static final String HEADER = "game\tdomain\tmutant\tcase\tstatus\tline\ttick\tobservation";
    private static final List<String> STATUS = Arrays.asList("detected", "survived", "not-exercised", "inconclusive");

    private AtlasSensitivityCommand() {}

    static int show(Path directory, PrintStream output) throws IOException {
        Path table = directory.resolve("sensitivity.tsv");
        try (BufferedReader data = Files.newBufferedReader(table, StandardCharsets.UTF_8)) {
            if (!HEADER.equals(data.readLine())) throw new IOException("unknown sensitivity format in " + table);
            output.println(HEADER);
            String line;
            while ((line = data.readLine()) != null) {
                String[] fields = line.split("\t", -1);
                if (fields.length != 8 || !STATUS.contains(fields[4]))
                    throw new IOException("invalid sensitivity observation in " + table);
                output.println(line);
            }
        }
        return 0;
    }
}
