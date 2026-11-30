import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared single-threaded terrain generation driver for both mapped and official twins.
 *
 * <p>Supports two modes:
 * <ul>
 *   <li>Declared load-sequence region mode ({@code origin-halo} and targeted regions), emitting
 *       {@code terrain-trace 1} files over the target grid.</li>
 *   <li>Real server start mode ({@code --real-start}), mirroring {@code MinecraftServer.initWorld}
 *       with no pre-written {@code level.dat}, {@code World.generateSpawnPoint}, and the exact
 *       196-block preload loop across Overworld ({@code dim 0}) and Nether ({@code dim -1}).</li>
 * </ul>
 */
final class TerrainDriver {
  private static final int PRELOAD_RADIUS = 196;

  private TerrainDriver() {
  }

  static void run(String[] arguments, TerrainGame game) throws Exception {
    TerrainConfig config = TerrainConfig.parse(arguments);
    TerrainReflect.seedMathRandom(TerrainConfig.MATH_SEED);
    TerrainRandom.configure(game);
    if (config.realStart) {
      runRealStart(config, game);
      return;
    }
    game.create(config.seed, config.dimension, config.worldDir.toFile());
    for (int cx = config.loadMinCx; cx <= config.loadMaxCx; cx++)
      for (int cz = config.loadMinCz; cz <= config.loadMaxCz; cz++)
        game.loadAndLight(cx, cz);
    writeTrace(config, game);
    if (config.emitM111Metrics)
      TerrainM111Metrics.emit(game);
  }

  private static void runRealStart(TerrainConfig config, TerrainGame game) throws Exception {
    game.createRealStart(config.seed, config.worldDir.toFile());
    int[] walkCounts = {
        game.loadedChunks(0).size(),
        game.loadedChunks(1).size()
    };
    for (int dimIndex = 0; dimIndex < 2; dimIndex++) {
      int[] spawn = game.spawnPoint(dimIndex);
      for (int dx = -PRELOAD_RADIUS; dx <= PRELOAD_RADIUS; dx += 16)
        for (int dz = -PRELOAD_RADIUS; dz <= PRELOAD_RADIUS; dz += 16)
          game.loadAndLight(dimIndex, (spawn[0] + dx) >> 4, (spawn[2] + dz) >> 4);
    }
    writeRealStartTrace(config, game, 0, 0, walkCounts[0], config.tracePath);
    writeRealStartTrace(config, game, 1, -1, walkCounts[1], config.netherTracePath);
  }

  private static void writeRealStartTrace(TerrainConfig config, TerrainGame game, int dimIndex,
      int dim, int walkCount, Path tracePath) throws Exception {
    int[] spawn = game.spawnPoint(dimIndex);
    int minCx = (spawn[0] - PRELOAD_RADIUS) >> 4;
    int maxCx = (spawn[0] + 188) >> 4;
    int minCz = (spawn[2] - PRELOAD_RADIUS) >> 4;
    int maxCz = (spawn[2] + 188) >> 4;
    List<TerrainGame.ChunkData> chunks = new ArrayList<>(game.loadedChunks(dimIndex));
    chunks.sort(Comparator.comparingInt((TerrainGame.ChunkData c) -> c.cx)
        .thenComparingInt(c -> c.cz));
    validateRealStartChunks(chunks, minCx, maxCx, minCz, maxCz);
    Files.createDirectories(tracePath.toAbsolutePath().getParent());
    try (BufferedWriter out = Files.newBufferedWriter(tracePath, StandardCharsets.UTF_8)) {
      writeLine(out, "terrain-trace 1");
      writeLine(out, "mode real-start");
      writeLine(out, "seed " + config.seed);
      writeLine(out, "dimension " + dim);
      writeLine(out, "spawn " + spawn[0] + " " + spawn[1] + " " + spawn[2]);
      writeLine(out, "preload " + PRELOAD_RADIUS + " region " + minCx + " " + maxCx + " "
          + minCz + " " + maxCz + " walk " + walkCount);
      writeLine(out, "aux_seeds rand=" + TerrainConfig.RAND_SEED
          + " dist=" + TerrainConfig.DIST_SEED + " math=" + TerrainConfig.MATH_SEED
          + " entity=" + TerrainConfig.ENTITY_SEED + " container=" + TerrainConfig.CONTAINER_SEED);
      writeLine(out, "jdk " + Runtime.version().feature());
      writeLine(out, "jar_sha256 " + config.jarSha256);
      for (TerrainGame.ChunkData chunk : chunks) {
        validateChunkArrays(chunk, chunk.cx, chunk.cz);
        String[] biomes = game.biomes(dimIndex, chunk.cx, chunk.cz);
        TerrainConfig.require(biomes.length == 256,
            "expected 256 biome entries at " + chunk.cx + "," + chunk.cz);
        writeChunkLine(out, chunk, biomes);
      }
      writeLine(out, "end " + chunks.size());
    }
    String traceSha = HexDigest.sha256Hex(Files.readAllBytes(tracePath));
    System.out.println("TERRAIN_REAL_START_DIM" + dim + "_SHA256=" + traceSha
        + " spawn=" + spawn[0] + "," + spawn[1] + "," + spawn[2]
        + " walk=" + walkCount + " chunks=" + chunks.size());
  }

  private static void validateRealStartChunks(List<TerrainGame.ChunkData> chunks,
      int minCx, int maxCx, int minCz, int maxCz) {
    Map<Long, TerrainGame.ChunkData> byCoord = new HashMap<>(chunks.size() * 2);
    for (TerrainGame.ChunkData c : chunks) {
      long key = (((long) c.cx) << 32) | (c.cz & 0xFFFFFFFFL);
      TerrainConfig.require(byCoord.put(key, c) == null,
          "duplicate loaded chunk at " + c.cx + "," + c.cz);
    }
    for (int cx = minCx; cx <= maxCx; cx++)
      for (int cz = minCz; cz <= maxCz; cz++) {
        long key = (((long) cx) << 32) | (cz & 0xFFFFFFFFL);
        TerrainGame.ChunkData found = byCoord.get(key);
        TerrainConfig.require(found != null, "missing preloaded chunk at " + cx + "," + cz);
        if (cx < maxCx && cz < maxCz)
          TerrainConfig.require(found.populated,
              "interior preloaded chunk not populated at " + cx + "," + cz);
      }
  }

  private static void writeTrace(TerrainConfig config, TerrainGame game) throws Exception {
    Files.createDirectories(config.tracePath.toAbsolutePath().getParent());
    int count = 0;
    try (BufferedWriter out = Files.newBufferedWriter(config.tracePath, StandardCharsets.UTF_8)) {
      writeLine(out, "terrain-trace 1");
      writeLine(out, "seed " + config.seed);
      writeLine(out, "dimension " + config.dimension);
      writeLine(out, "region " + config.minCx + " " + config.maxCx + " "
          + config.minCz + " " + config.maxCz + " load "
          + config.loadMinCx + " " + config.loadMaxCx + " "
          + config.loadMinCz + " " + config.loadMaxCz);
      writeLine(out, "aux_seeds rand=" + TerrainConfig.RAND_SEED
          + " dist=" + TerrainConfig.DIST_SEED + " math=" + TerrainConfig.MATH_SEED
          + " entity=" + TerrainConfig.ENTITY_SEED + " container=" + TerrainConfig.CONTAINER_SEED);
      writeLine(out, "jdk " + Runtime.version().feature());
      writeLine(out, "jar_sha256 " + config.jarSha256);
      for (int cx = config.minCx; cx <= config.maxCx; cx++)
        for (int cz = config.minCz; cz <= config.maxCz; cz++) {
          TerrainGame.ChunkData chunk = game.chunk(cx, cz);
          validateChunkArrays(chunk, cx, cz);
          TerrainConfig.require(chunk.populated, "target chunk not populated: " + cx + "," + cz);
          String[] biomes = game.biomes(cx, cz);
          TerrainConfig.require(biomes.length == 256,
              "expected 256 biome entries at " + cx + "," + cz);
          writeChunkLine(out, chunk, biomes);
          count++;
        }
      writeLine(out, "end " + count);
    }
    String traceSha = HexDigest.sha256Hex(Files.readAllBytes(config.tracePath));
    System.out.println("TERRAIN_TRACE_SHA256=" + traceSha);
  }

  private static void writeChunkLine(BufferedWriter out, TerrainGame.ChunkData chunk,
      String[] biomes) throws Exception {
    writeLine(out, chunk.cx + " " + chunk.cz
        + " blocks=" + HexDigest.sha256Hex(chunk.blocks)
        + " meta=" + HexDigest.sha256Hex(chunk.meta)
        + " skylight=" + HexDigest.sha256Hex(chunk.skylight)
        + " blocklight=" + HexDigest.sha256Hex(chunk.blocklight)
        + " height=" + HexDigest.sha256Hex(chunk.height)
        + " biomes=" + hashBiomes(biomes)
        + " populated=" + (chunk.populated ? 1 : 0));
  }

  private static void validateChunkArrays(TerrainGame.ChunkData chunk, int cx, int cz) {
    TerrainConfig.require(chunk.cx == cx && chunk.cz == cz,
        "chunk coordinates drifted: expected " + cx + "," + cz);
    TerrainConfig.require(chunk.blocks.length == 32768 && chunk.meta.length == 16384
        && chunk.skylight.length == 16384 && chunk.blocklight.length == 16384
        && chunk.height.length == 256, "unexpected chunk array lengths at " + cx + "," + cz);
  }

  private static String hashBiomes(String[] biomes) {
    MessageDigest digest = HexDigest.sha256();
    for (String name : biomes) {
      TerrainConfig.require(name != null && !name.isEmpty(), "missing biome name");
      digest.update(name.getBytes(StandardCharsets.UTF_8));
      digest.update((byte) '\n');
    }
    return HexDigest.hex(digest.digest());
  }

  private static void writeLine(BufferedWriter out, String line) throws Exception {
    out.write(line);
    out.write('\n');
  }
}
