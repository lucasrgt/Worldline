import java.io.File;
import java.io.IOException;

/**
 * Extended persistence-coverage operations implemented identically by the mapped and official
 * server twins for Beta 1.7.3 and Minecraft 1.2.5.
 */
interface SavesPersistExt {
  String runRegionCacheEviction(File tmpDir, int regionCount) throws IOException;

  void spawnExtraEntity(int dim, String entityName, double x, double y, double z, int variant,
      String extraTag);

  String inspectChunkEntities(int dim, int minCx, int maxCx, int minCz, int maxCz);

  String probeNbtAndPersistenceEdges(int dim, File tmpDir) throws IOException;

  String probeMapBoundsAndSync(int dim, File tmpDir, String userA, String userB)
      throws IOException;

  default String probeAnvilUpgradeEdges(File tmpDir) throws IOException {
    throw new UnsupportedOperationException("1.2.5 only");
  }
}
