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

  /** The running {@code Minecraft} instance, for the name-independent {@link RenderProbe}. */
  Object client();

  int entityId(Object entity);

  int blockId(Object block);

  void boot(Path runDir, RenderScene scene) throws Exception;

  void loadWorld(Path runDir, RenderScene scene) throws Exception;

  void applyWorldEdits(RenderScene scene) throws Exception;

  void applyTimeAndWeather(RenderScene scene) throws Exception;

  void setupPlayer(RenderScene scene) throws Exception;

  void spawnEntities(RenderScene scene) throws Exception;

  void openScreen(RenderScene scene) throws Exception;

  /** The settle ticks before the scene's probes act (RenderRunLoop); no-op without a world. */
  void settle(RenderScene scene) throws Exception;

  void renderFrame(RenderScene scene) throws Exception;

  void prepareRender(RenderScene scene) throws Exception;

  void applyEvent(RenderScene scene, RenderScene.EventOp event) throws Exception;

  void advanceTick(RenderScene scene) throws Exception;

  void renderPartial(float partialTicks) throws Exception;

  void shutdown();
}
