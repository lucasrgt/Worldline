package worldline.stationapi.agent;

import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

/**
 * Harness-side Java agent enabling windowless StationAPI client boot and deterministic inline
 * resource/tag reloads without patching StationAPI sources.
 */
public final class StationApiHeadlessAgent {
  private StationApiHeadlessAgent() {
  }

  public static void premain(String agentArgs, Instrumentation inst) throws Exception {
    String bootstrap = System.getProperty("worldline.stationapi.bootstrapJar", "").trim();
    if (bootstrap.isEmpty() || !Files.isRegularFile(Path.of(bootstrap))) {
      throw new IllegalStateException("missing worldline.stationapi.bootstrapJar: " + bootstrap);
    }
    inst.appendToBootstrapClassLoaderSearch(new JarFile(bootstrap));
    inst.addTransformer(new StationApiTransformer(), false);
  }
}
