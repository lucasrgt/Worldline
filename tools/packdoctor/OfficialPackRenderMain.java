/** RenderLauncher entry point for Pack Doctor offscreen client pack rendering checks. */
public final class OfficialPackRenderMain {
  private OfficialPackRenderMain() {}

  public static void runScene(
      String scenePath, String outDir, String dumpDir, String clientJarSha) throws Exception {
    RenderDriver.runScene(new OfficialPackRenderGame(), scenePath, outDir, dumpDir, clientJarSha);
  }
}
