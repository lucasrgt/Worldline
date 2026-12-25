package org.lazuria.playtest;

import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The text form of a fixture: a line with its name and size, then one line per block that is not air. */
final class FixtureFile {
    private static final Pattern HEADER = Pattern.compile("# *(\\S+) +(\\d+) *x *(\\d+) *x *(\\d+)");
    private static final Pattern BLOCK =
            Pattern.compile("(\\d+) +(\\d+) +(\\d+) +([^\\s:{]+:[^\\s:{]+)(?::(\\d+))?(?: +(\\{.*}))?");

    private FixtureFile() {}

    static Fixture read(Path file) { return parse(file.getFileName().toString(), ProjectSources.lines(file)); }

    /** {@code file} names the lines in a message, such as {@code pump_line.fixture:4}. */
    static Fixture parse(String file, List<String> lines) {
        Fixture fixture = null;
        Map<Pos, Fixture.Cell> blocks = new HashMap<>();
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim(), source = file + ":" + (index + 1);
            try {
                if (fixture == null) fixture = header(line);
                else if (!line.isEmpty() && !line.startsWith("#")) block(fixture, blocks, line, source);
            } catch (IllegalArgumentException failure) {
                throw new IllegalStateException(source + ": " + failure.getMessage(), failure);
            }
        }
        if (fixture == null) throw new IllegalStateException(file + " is empty");
        return fixture.with(blocks);
    }

    private static Fixture header(String line) {
        Matcher header = HEADER.matcher(line);
        if (!header.matches())
            throw new IllegalArgumentException("expected # <name> <W> x <H> x <D>, found " + line);
        return Fixture.empty(Integer.parseInt(header.group(2)), Integer.parseInt(header.group(3)),
                Integer.parseInt(header.group(4)));
    }

    private static void block(Fixture fixture, Map<Pos, Fixture.Cell> blocks, String line, String source) {
        Matcher block = BLOCK.matcher(line);
        if (!block.matches())
            throw new IllegalArgumentException("expected <x> <y> <z>  <namespace>:<block>[:<meta>]  [{<data>}], found "
                    + line);
        Pos at = new Pos(Integer.parseInt(block.group(1)), Integer.parseInt(block.group(2)),
                Integer.parseInt(block.group(3)));
        if (!fixture.holds(at.x(), at.y(), at.z())) throw new IllegalArgumentException(at + " is outside " + fixture);
        BlockType type = Playtest.block(block.group(4))
                .meta(block.group(5) == null ? 0 : Integer.parseInt(block.group(5)));
        if (type.key().equals("b1.7.3:air")) throw new IllegalArgumentException("air is never written");
        Map<String, Object> data = block.group(6) == null ? null : SavedText.compound(block.group(6));
        if (blocks.put(at, new Fixture.Cell(type, data, Collections.emptyList(), source)) != null)
            throw new IllegalArgumentException(at + " is written twice");
    }
}
