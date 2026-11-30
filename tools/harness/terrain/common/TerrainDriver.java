import java.io.BufferedWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * Shared single-threaded terrain generation driver for both mapped and official twins.
 *
 * <p>Generates and populates all chunks in the load region in exact {@code MinecraftServer}
 * preload order ({@code cx} outer ascending, {@code cz} inner ascending, draining the lighting
 * queue after each {@code loadChunk}), then emits a {@code terrain-trace 1} file over the target
 * region in {@code (cx, cz)} lexicographic order.
 */
final class TerrainDriver {
  private TerrainDriver() {
  }

  static void run(String[] arguments, TerrainGame game) throws Exception {
    TerrainConfig config = TerrainConfig.parse(arguments);
    TerrainReflect.seedMathRandom(TerrainConfig.MATH_SEED);
    TerrainRandom.configure(game);
    game.create(config.seed, config.dimension, config.worldDir.toFile());
    for (int cx = config.loadMinCx; cx <= config.loadMaxCx; cx++)
      for (int cz = config.loadMinCz; cz <= config.loadMaxCz; cz++)
        game.loadAndLight(cx, cz);
    writeTrace(config, game);
    if (config.emitM111Metrics)
      TerrainM111Metrics.emit(game);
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
          validateChunk(chunk, cx, cz);
          String[] biomes = game.biomes(cx, cz);
          TerrainConfig.require(biomes.length == 256,
              "expected 256 biome entries at " + cx + "," + cz);
          writeLine(out, cx + " " + cz
              + " blocks=" + HexDigest.sha256Hex(chunk.blocks)
              + " meta=" + HexDigest.sha256Hex(chunk.meta)
              + " skylight=" + HexDigest.sha256Hex(chunk.skylight)
              + " blocklight=" + HexDigest.sha256Hex(chunk.blocklight)
              + " height=" + HexDigest.sha256Hex(chunk.height)
              + " biomes=" + hashBiomes(biomes)
              + " populated=" + (chunk.populated ? 1 : 0));
          count++;
        }
      writeLine(out, "end " + count);
    }
    String traceSha = HexDigest.sha256Hex(Files.readAllBytes(config.tracePath));
    System.out.println("TERRAIN_TRACE_SHA256=" + traceSha);
  }

  private static void validateChunk(TerrainGame.ChunkData chunk, int cx, int cz) {
    TerrainConfig.require(chunk.cx == cx && chunk.cz == cz,
        "chunk coordinates drifted: expected " + cx + "," + cz);
    TerrainConfig.require(chunk.blocks.length == 32768 && chunk.meta.length == 16384
        && chunk.skylight.length == 16384 && chunk.blocklight.length == 16384
        && chunk.height.length == 256, "unexpected chunk array lengths at " + cx + "," + cz);
    TerrainConfig.require(chunk.populated, "target chunk not populated: " + cx + "," + cz);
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
