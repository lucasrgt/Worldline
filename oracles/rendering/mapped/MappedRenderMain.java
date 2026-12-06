/** Entry point for the RetroMCP-mapped client twin invoked per scene by {@code RenderLauncher}. */
public final class MappedRenderMain {
  private MappedRenderMain() {
  }

  public static void runScene(
      String scenePath, String outDir, String dumpDir, String clientJarSha) throws Exception {
    RenderDriver.runScene(new MappedRenderGame(), scenePath, outDir, dumpDir, clientJarSha);
  }
}
