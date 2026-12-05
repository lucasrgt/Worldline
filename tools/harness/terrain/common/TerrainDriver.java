import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Shared single-threaded terrain generation driver for both mapped and official twins across
 * Beta 1.7.3 ({@code terrain-trace 1}) and Minecraft 1.2.5 ({@code terrain-trace 2}).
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
      game.drainIo();
      return;
    }
    game.create(config.seed, config.dimension, config.worldType, config.worldDir.toFile());
    for (int cx = config.loadMinCx; cx <= config.loadMaxCx; cx++)
      for (int cz = config.loadMinCz; cz <= config.loadMaxCz; cz++)
        game.loadAndLight(cx, cz);
    writeTrace(config, game);
    if (config.emitM111Metrics)
      TerrainM111Metrics.emit(game);
    game.drainIo();
  }

  private static void runRealStart(TerrainConfig config, TerrainGame game) throws Exception {
    game.createRealStart(config.seed, config.worldDir.toFile());
    int[] dims = game.realStartDims();
    int[] walkCounts = new int[dims.length];
    for (int i = 0; i < dims.length; i++)
      walkCounts[i] = game.loadedChunks(i).size();
    for (int dimIndex = 0; dimIndex < dims.length; dimIndex++) {
      int[] spawn = game.spawnPoint(dimIndex);
      for (int dx = -PRELOAD_RADIUS; dx <= PRELOAD_RADIUS; dx += 16)
        for (int dz = -PRELOAD_RADIUS; dz <= PRELOAD_RADIUS; dz += 16)
          game.loadAndLight(dimIndex, (spawn[0] + dx) >> 4, (spawn[2] + dz) >> 4);
    }
    writeRealStartTrace(config, game, 0, dims[0], walkCounts[0], config.tracePath);
    if (dims.length > 1 && config.netherTracePath != null)
      writeRealStartTrace(config, game, 1, dims[1], walkCounts[1], config.netherTracePath);
  }

  private static void writeRealStartTrace(TerrainConfig config, TerrainGame game, int dimIndex,
      int dim, int walkCount, Path tracePath) throws Exception {
    int[] spawn = game.spawnPoint(dimIndex);
    int minCx = (spawn[0] - PRELOAD_RADIUS) >> 4;
    int maxCx = (spawn[0] + 188) >> 4;
    int minCz = (spawn[2] - PRELOAD_RADIUS) >> 4;
    int maxCz = (spawn[2] + 188) >> 4;
    List<TerrainGame.ChunkData> chunks = new ArrayList<TerrainGame.ChunkData>(
        game.loadedChunks(dimIndex));
    Collections.sort(chunks, new Comparator<TerrainGame.ChunkData>() {
      @Override
      public int compare(TerrainGame.ChunkData a, TerrainGame.ChunkData b) {
        return a.cx != b.cx ? Integer.compare(a.cx, b.cx) : Integer.compare(a.cz, b.cz);
      }
    });
    validateRealStartChunks(chunks, minCx, maxCx, minCz, maxCz);
    boolean is125 = "1.2.5".equals(game.gameId());
    Files.createDirectories(tracePath.toAbsolutePath().getParent());
    try (BufferedWriter out = Files.newBufferedWriter(tracePath, StandardCharsets.UTF_8)) {
      if (is125) {
        writeLine(out, "terrain-trace 2");
        writeLine(out, "game " + game.gameId());
        writeLine(out, "mode real-start");
        writeLine(out, "world_type " + config.worldType);
      } else {
        writeLine(out, "terrain-trace 1");
        writeLine(out, "mode real-start");
      }
      writeLine(out, "seed " + config.seed);
      writeLine(out, "dimension " + dim);
      writeLine(out, "spawn " + spawn[0] + " " + spawn[1] + " " + spawn[2]);
      writeLine(out, "preload " + PRELOAD_RADIUS + " region " + minCx + " " + maxCx + " "
          + minCz + " " + maxCz + " walk " + walkCount);
      writeLine(out, "aux_seeds rand=" + TerrainConfig.RAND_SEED
          + " dist=" + TerrainConfig.DIST_SEED + " math=" + TerrainConfig.MATH_SEED
          + " entity=" + TerrainConfig.ENTITY_SEED + " container=" + TerrainConfig.CONTAINER_SEED);
      writeLine(out, "jdk " + javaFeature());
      writeLine(out, "jar_sha256 " + config.jarSha256);
      for (TerrainGame.ChunkData chunk : chunks)
        writeChunkRecord(out, game, dimIndex, chunk, null, config.observeEntities);
      writeLine(out, "end " + chunks.size());
    }
    String traceSha = HexDigest.sha256Hex(Files.readAllBytes(tracePath));
    System.out.println("TERRAIN_REAL_START_DIM" + dim + "_SHA256=" + traceSha
        + " spawn=" + spawn[0] + "," + spawn[1] + "," + spawn[2]
        + " walk=" + walkCount + " chunks=" + chunks.size());
  }

  private static void validateRealStartChunks(List<TerrainGame.ChunkData> chunks,
      int minCx, int maxCx, int minCz, int maxCz) {
    Map<Long, TerrainGame.ChunkData> byCoord =
        new HashMap<Long, TerrainGame.ChunkData>(chunks.size() * 2);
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
    boolean is125 = "1.2.5".equals(game.gameId());
    Map<String, Integer> biomeCounts = config.biomeSummary
        ? new TreeMap<String, Integer>() : null;
    try (BufferedWriter out = Files.newBufferedWriter(config.tracePath, StandardCharsets.UTF_8)) {
      if (is125) {
        writeLine(out, "terrain-trace 2");
        writeLine(out, "game " + game.gameId());
        writeLine(out, "world_type " + config.worldType);
      } else {
        writeLine(out, "terrain-trace 1");
      }
      writeLine(out, "seed " + config.seed);
      writeLine(out, "dimension " + config.dimension);
      writeLine(out, "region " + config.minCx + " " + config.maxCx + " "
          + config.minCz + " " + config.maxCz + " load "
          + config.loadMinCx + " " + config.loadMaxCx + " "
          + config.loadMinCz + " " + config.loadMaxCz);
      writeLine(out, "aux_seeds rand=" + TerrainConfig.RAND_SEED
          + " dist=" + TerrainConfig.DIST_SEED + " math=" + TerrainConfig.MATH_SEED
          + " entity=" + TerrainConfig.ENTITY_SEED + " container=" + TerrainConfig.CONTAINER_SEED);
      writeLine(out, "jdk " + javaFeature());
      writeLine(out, "jar_sha256 " + config.jarSha256);
      for (int cx = config.minCx; cx <= config.maxCx; cx++)
        for (int cz = config.minCz; cz <= config.maxCz; cz++) {
          TerrainGame.ChunkData chunk = game.chunk(cx, cz);
          TerrainConfig.require(chunk.populated, "target chunk not populated: " + cx + "," + cz);
          writeChunkRecord(out, game, 0, chunk, biomeCounts, config.observeEntities);
          count++;
        }
      writeLine(out, "end " + count);
    }
    String traceSha = HexDigest.sha256Hex(Files.readAllBytes(config.tracePath));
    System.out.println("TERRAIN_TRACE_SHA256=" + traceSha);
    if (biomeCounts != null)
      System.out.println("BIOME_SUMMARY=" + biomeCounts);
  }

  private static void writeChunkRecord(BufferedWriter out, TerrainGame game, int dimIndex,
      TerrainGame.ChunkData chunk, Map<String, Integer> biomeCounts, boolean observeEntities)
      throws Exception {
    if (chunk.anvil) {
      validateAnvilChunk(chunk);
      byte[] expectedBiomes = game.biomeIds(dimIndex, chunk.cx, chunk.cz);
      TerrainConfig.require(Arrays.equals(chunk.biomeBytes, expectedBiomes),
          "chunk Biomes array diverged from WorldChunkManager at " + chunk.cx + "," + chunk.cz);
      if (biomeCounts != null)
        tallyBiomes(game, chunk.biomeBytes, biomeCounts);
      StringBuilder line = new StringBuilder();
      line.append(chunk.cx).append(' ').append(chunk.cz)
          .append(" sections=").append(String.format("%04x", Integer.valueOf(chunk.sectionMask)))
          .append(" blocks=").append(HexDigest.sha256Hex(chunk.blocks));
      if (chunk.add != null)
        line.append(" add=").append(HexDigest.sha256Hex(chunk.add));
      line.append(" meta=").append(HexDigest.sha256Hex(chunk.meta))
          .append(" skylight=").append(HexDigest.sha256Hex(chunk.skylight))
          .append(" blocklight=").append(HexDigest.sha256Hex(chunk.blocklight))
          .append(" height=").append(HexDigest.sha256Hex(chunk.height))
          .append(" biomes=").append(HexDigest.sha256Hex(chunk.biomeBytes))
          .append(" populated=").append(chunk.populated ? 1 : 0);
      if (observeEntities) {
        String ents = game.chunkEntities(dimIndex, chunk.cx, chunk.cz);
        if (ents != null) line.append(" entities=").append(ents);
      }
      writeLine(out, line + noise(game, dimIndex, chunk));
      return;
    }
    validateLegacyChunk(chunk);
    String[] biomes = game.biomes(dimIndex, chunk.cx, chunk.cz);
    TerrainConfig.require(biomes.length == 256,
        "expected 256 biome entries at " + chunk.cx + "," + chunk.cz);
    writeLine(out, chunk.cx + " " + chunk.cz
        + " blocks=" + HexDigest.sha256Hex(chunk.blocks)
        + " meta=" + HexDigest.sha256Hex(chunk.meta)
        + " skylight=" + HexDigest.sha256Hex(chunk.skylight)
        + " blocklight=" + HexDigest.sha256Hex(chunk.blocklight)
        + " height=" + HexDigest.sha256Hex(chunk.height)
        + " biomes=" + hashBiomes(biomes)
        + " populated=" + (chunk.populated ? 1 : 0) + noise(game, dimIndex, chunk));
  }

  private static String noise(TerrainGame game, int dimIndex, TerrainGame.ChunkData chunk) throws Exception {
    String digest = TerrainNoise.enabled() ? TerrainNoise.digest(game, dimIndex, chunk.cx, chunk.cz) : null;
    return digest == null ? "" : " noise=" + digest;
  }

  private static void tallyBiomes(TerrainGame game, byte[] ids, Map<String, Integer> counts) {
    for (int i = 0; i < ids.length; i++) {
      String name = game.biomeNameForId(ids[i] & 0xFF);
      Integer prev = counts.get(name);
      counts.put(name, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
    }
  }

  private static void validateLegacyChunk(TerrainGame.ChunkData c) {
    TerrainConfig.require(c.blocks.length == 32768 && c.meta.length == 16384
        && c.skylight.length == 16384 && c.blocklight.length == 16384
        && c.height.length == 256, "unexpected b1.7.3 chunk array lengths at " + c.cx + "," + c.cz);
  }

  private static void validateAnvilChunk(TerrainGame.ChunkData c) {
    TerrainConfig.require(c.blocks.length == 65536 && (c.add == null || c.add.length == 32768)
        && c.meta.length == 32768 && c.skylight.length == 32768
        && c.blocklight.length == 32768 && c.height.length == 1024
        && c.biomeBytes != null && c.biomeBytes.length == 256,
        "unexpected Anvil chunk array lengths at " + c.cx + "," + c.cz);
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

  private static int javaFeature() {
    String spec = System.getProperty("java.specification.version", "0");
    if (spec.startsWith("1."))
      return Integer.parseInt(spec.substring(2));
    return Integer.parseInt(spec);
  }

  private static void writeLine(BufferedWriter out, String line) throws Exception {
    out.write(line);
    out.write('\n');
  }
}
