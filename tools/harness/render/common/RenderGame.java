import java.nio.file.Path;
import java.util.Map;

/**
 * Name-independent Beta 1.7.3 client rendering interface implemented once against RetroMCP mapped
 * classes and once against the untouched official client JAR.
 */
public interface RenderGame {
  int WIDTH = 854;
  int HEIGHT = 480;

  Map<String, String> randomRoles();

  int entityId(Object entity);

  int blockId(Object block);

  void boot(Path runDir, RenderScene scene) throws Exception;

  void loadWorld(Path runDir, RenderScene scene) throws Exception;

  void applyWorldEdits(RenderScene scene) throws Exception;

  void applyTimeAndWeather(RenderScene scene) throws Exception;

  void setupPlayer(RenderScene scene) throws Exception;

  void spawnEntities(RenderScene scene) throws Exception;

  void openScreen(RenderScene scene) throws Exception;

  void renderFrame(RenderScene scene) throws Exception;

  void shutdown();
}
