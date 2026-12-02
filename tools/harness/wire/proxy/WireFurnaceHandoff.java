import java.nio.file.Files;
import java.nio.file.Path;

/** Branch from one partially smelted world. Each leg gets a fresh server and official TCP client. */
final class WireFurnaceHandoff {
  private record Save(Path world, long fuelEndTick) {}

  interface Client {
    int play(String phase, int port, int stepPort, Path state, Path directory) throws Exception;
  }

  static void run(Path out, Path classes, Path jar, String candidate, Client client) throws Exception {
    Path fixture = WireServerHandle.ensureFixtureWorld(out, classes, jar, "b1.7.3", false, true);
    Path run = Files.createTempDirectory(out, "furnace-handoff-");
    Save loaded = leg(run, "shared-load", "load", fixture, null, classes, jar, client);
    arm(run, "control", loaded, null, classes, jar, client);
    if (candidate == null) {
      System.out.println("FURNACE_CONTROL_MATCH report=" + run);
      return;
    }
    arm(run, "candidate", loaded, candidate, classes, jar, client);
    for (String leg : new String[] {"middle", "final"}) {
      if (Files.mismatch(run.resolve("control-" + leg + "/state"), run.resolve("candidate-" + leg + "/state")) != -1)
        throw new IllegalStateException("furnace " + leg + " state differs: " + run);
    }
    System.out.println("FURNACE_HANDOFF_MATCH middle=" + candidate + " report=" + run);
  }

  private static void arm(Path run, String name, Save loaded, String candidate,
      Path classes, Path jar, Client client) throws Exception {
    Save middle = leg(run, name + "-middle", "continue", loaded.world(), candidate, classes, jar, client);
    Save collected = leg(run, name + "-final", "collect", middle.world(), null, classes, jar, client);
    if (loaded.fuelEndTick() != middle.fuelEndTick() || loaded.fuelEndTick() != collected.fuelEndTick())
      throw new IllegalStateException("furnace fuel disagrees with elapsed world ticks: " + name + " in " + run);
  }

  private static Save leg(Path run, String name, String phase, Path input, String candidate,
      Path classes, Path jar, Client client) throws Exception {
    Path dir = Files.createDirectory(run.resolve(name));
    Path serverDir = dir.resolve("server");
    var reservation = GameSlots.reserve(2, "furnace handoff " + name);
    try (WireServerHandle server = candidate == null
        ? WireServerHandle.startGame(serverDir, classes, jar, input, "b1.7.3", false, true, null)
        : WireServerHandle.startExternal(serverDir, candidate, input, "b1.7.3", false);
        WireRecorder recorder = new WireRecorder("127.0.0.1", server.port())) {
      recorder.start();
      int status = client.play(phase, recorder.listenPort(), server.stepPort(), dir.resolve("state"), dir);
      recorder.awaitFinished(15);
      var transcript = WireNormalizer.normalize(recorder.packets(), 14, "b1.7.3");
      Files.writeString(dir.resolve("wire.trace"), transcript.rawDumpText);
      if (!recorder.errors().isEmpty()) throw new IllegalStateException("wire: " + recorder.errors());
      if (status != 0)
        throw new IllegalStateException("furnace client failed in " + dir + "\n" + server.tail());
      server.finishSave(dir.resolve("server-output.log"));
    } finally {
      reservation.close();
    }
    Path saved = serverDir.resolve("world");
    if (!Files.isRegularFile(saved.resolve("level.dat")))
      throw new IllegalStateException("missing saved world: " + dir);
    return new Save(saved, WireFurnaceSave.verify(saved, phase, dir.resolve("furnace-nbt.txt")));
  }

  private WireFurnaceHandoff() {}
}
