package org.lazuria.playtest;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.lazuria.playtest.vanilla.Blocks;
import worldline.api.GameWorld;

/** The machine maps of a run by the id their block has in the game. */
final class Machines {
    private static final class Known {
        final MachineMap map; final String block;
        Known(MachineMap map, String block) { this.map = map; this.block = block; }
    }

    private final Map<Integer, Known> machines = new HashMap<>();

    /** The maps of the extensions, then those of the project, which replace them. */
    Machines(Registry registry) {
        add(registry.machines());
        add(project());
    }

    private static List<MachineMap> project() {
        Path folder = ProjectSources.folder().resolve("machines");
        List<MachineMap> maps = new ArrayList<>();
        if (!Files.isDirectory(folder)) return maps;
        try (Stream<Path> files = Files.list(folder)) {
            for (Path file : files.filter(name -> name.toString().endsWith(".toml")).sorted()
                    .collect(Collectors.toList()))
                maps.add(MachineMap.parse(file.getFileName().toString(), ProjectSources.lines(file)));
        } catch (IOException error) { throw new UncheckedIOException("cannot read " + folder, error); }
        return maps;
    }

    private void add(List<MachineMap> maps) {
        Map<Integer, Known> added = new HashMap<>();
        for (MachineMap map : maps) for (String block : map.blocks) {
            int id;
            try { id = Playtest.block(block).legacyId(); }
            catch (IllegalArgumentException unknown) {
                throw new IllegalStateException("machine map " + map.file + ": unknown block " + block, unknown);
            }
            Known other = added.put(id, new Known(map, block));
            if (other != null) throw new IllegalStateException("two machine maps for " + block + ": " + other.map.file
                    + " and " + map.file);
        }
        machines.putAll(added);
    }

    /** Null when no map has this block. */
    MachineMap find(BlockAt block) {
        Known known = machines.get(block.state().legacyId());
        return known == null ? null : known.map;
    }

    MachineMap of(BlockAt block) {
        MachineMap map = find(block);
        if (map == null) throw new IllegalStateException("no machine map for " + name(block) + ": add one to "
                + ProjectSources.shown(ProjectSources.folder().resolve("machines")));
        return map;
    }

    /** The key of a block as its map gives it, or as the game or its mod names it. */
    String name(BlockAt block) {
        int id = block.state().legacyId();
        Known known = machines.get(id);
        if (known != null) return known.block;
        GameWorld world = block.context().runtime().world();
        for (String name : world.modNames()) if (world.blockId(name) == id) return name;
        return Blocks.keyOf(block.state());
    }
}
