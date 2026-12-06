/** Entry point for the untouched official client twin invoked per scene by RenderLauncher. */
public final class OfficialRenderMain {
  private OfficialRenderMain() {
  }

  public static void runScene(
      String scenePath, String outDir, String dumpDir, String clientJarSha) throws Exception {
    RenderDriver.runScene(new OfficialRenderGame(), scenePath, outDir, dumpDir, clientJarSha);
  }
}
