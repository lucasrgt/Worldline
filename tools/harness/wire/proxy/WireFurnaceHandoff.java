import java.nio.file.Files;
import java.nio.file.Path;

/** Branch from one partially smelted world. Each leg gets a fresh server and official TCP client. */
final class WireFurnaceHandoff {
  private record Save(Path world, long fuelEndTick) {}

  interface Client {
    int play(String phase, int port, int stepPort, Path state, Path directory) throws Exception;
  }

  static void run(Path out, Path classes, Path jar, String candidate, boolean stepped, TwinJava twin,
      Client client) throws Exception {
    Path fixture = WireFixture.ensureFixtureWorld(out, classes, jar, "b1.7.3", "base", true, twin);
    Path run = Files.createTempDirectory(out, "furnace-handoff-");
    Exception lifecycleFailure = null;
    if (stepped) {
      WireFurnaceStepTest.run(run.resolve("official-lifecycle"), fixture, (dir, world) ->
          WireServerHandle.startOfficial(dir, classes, jar, world, "b1.7.3", false, true, 180, twin));
      if (candidate != null) {
        try {
          WireFurnaceStepTest.run(run.resolve("lifecycle"), fixture, (dir, world) ->
              WireServerHandle.startExternal(dir, candidate, world, "b1.7.3", false, true));
        } catch (InterruptedException interrupted) {
          throw interrupted;
        } catch (Exception failure) {
          lifecycleFailure = failure;
          System.err.println("Furnace lifecycle failed on the initial fixture: " + failure);
        }
      }
    }
    try {
      compareArms(run, fixture, classes, jar, candidate, stepped, twin, client);
    } catch (Exception handoffFailure) {
      if (lifecycleFailure != null) handoffFailure.addSuppressed(lifecycleFailure);
      throw handoffFailure;
    }
    if (lifecycleFailure != null) throw lifecycleFailure;
    if (candidate == null)
      System.out.println("FURNACE_CONTROL_MATCH report=" + run);
    else if (stepped)
      System.out.println("FURNACE_STEPPED_MATCH report=" + run);
    else
      System.out.println("FURNACE_HANDOFF_MATCH middle=" + candidate + " report=" + run);
  }

  private static void compareArms(Path run, Path fixture, Path classes, Path jar,
      String candidate, boolean stepped, TwinJava twin, Client client) throws Exception {
    Save loaded = leg(run, "shared-load", "load", fixture, null, classes, jar, stepped, twin, client);
    arm(run, "control", loaded, null, classes, jar, stepped, twin, client);
    if (candidate == null) return;
    arm(run, "candidate", loaded, candidate, classes, jar, stepped, twin, client);
    for (String leg : new String[] {"middle", "final"}) {
      if (Files.mismatch(run.resolve("control-" + leg + "/state"), run.resolve("candidate-" + leg + "/state")) != -1)
        throw new IllegalStateException("furnace " + leg + " state differs: " + run);
      if (stepped) WireFurnacePackets.compare(run.resolve("control-" + leg + "/wire.trace"),
          run.resolve("candidate-" + leg + "/wire.trace"));
    }
    if (stepped) {
      for (String checkpoint : new String[] {"load", "middle", "final"}) {
        Path control = run.resolve("control-" + checkpoint + "/furnace-nbt.txt");
        Path subject = run.resolve("candidate-" + checkpoint + "/furnace-nbt.txt");
        if (Files.mismatch(control, subject) != -1)
          throw new IllegalStateException("furnace NBT differs at " + checkpoint + ": " + run);
      }
    }
  }

  private static void arm(Path run, String name, Save loaded, String candidate,
      Path classes, Path jar, boolean stepped, TwinJava twin, Client client) throws Exception {
    Path input = loaded.world();
    if (stepped) {
      Path copy = Files.createDirectory(run.resolve(name + "-load"));
      input = copy.resolve("world");
      WireServerHandle.copyTree(loaded.world(), input);
      WireFurnaceSave.verify(input, "load", copy.resolve("furnace-nbt.txt"));
    }
    Save middle = leg(run, name + "-middle", "continue", input, candidate, classes, jar, stepped, twin, client);
    Save collected = leg(run, name + "-final", "collect", middle.world(), null, classes, jar, stepped, twin, client);
    if (loaded.fuelEndTick() != middle.fuelEndTick() || loaded.fuelEndTick() != collected.fuelEndTick())
      throw new IllegalStateException("furnace fuel disagrees with elapsed world ticks: " + name + " in " + run);
  }

  private static Save leg(Path run, String name, String phase, Path input, String candidate,
      Path classes, Path jar, boolean stepped, TwinJava twin, Client client) throws Exception {
    Path dir = Files.createDirectory(run.resolve(name));
    Path serverDir = dir.resolve("server");
    var reservation = GameSlots.reserve(2, "furnace handoff " + name);
    try (WireServerHandle server = candidate == null
        ? WireServerHandle.startOfficial(serverDir, classes, jar, input, "b1.7.3",
            false, true, stepped ? 180 : 60, twin)
        : WireServerHandle.startExternal(serverDir, candidate, input, "b1.7.3", false, stepped);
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
    if (stepped && WireFurnaceSave.levelTime(saved) !=
        Math.addExact(WireFurnaceSave.levelTime(input), stopTick(phase)))
      throw new IllegalStateException("saved Time does not match requested ticks in " + dir);
    return new Save(saved, WireFurnaceSave.verify(saved, phase, dir.resolve("furnace-nbt.txt")));
  }

  static int stopTick(String phase) {
    return switch (phase) {
      case "load" -> 112;
      case "continue" -> 170;
      case "collect" -> 75;
      default -> throw new IllegalArgumentException("unknown furnace phase " + phase);
    };
  }

  private WireFurnaceHandoff() {}
}
