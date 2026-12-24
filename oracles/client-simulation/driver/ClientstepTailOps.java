package net.minecraft.src;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Deterministic headless tail probes for vanilla stats JSON decoding/synching, offline paid-check
 * thread execution, isometric preview canvas, and start-up splash/crash paths.
 */
final class ClientstepTailOps {
  private static File nextIsomDir;

  private ClientstepTailOps() {
  }

  static String apply(net.minecraft.client.Minecraft mc, File runDir, String[] op) {
    if (op.length < 2) {
      throw new IllegalArgumentException("tail expects a sub-command");
    }
    switch (op[1]) {
      case "stats-json":
        return statsJson(new File(runDir, "stats-tail"));
      case "paid-check":
        return paidCheck(mc);
      case "isom-loadscreen":
        return isomAndLoadScreen(mc, new File(runDir, "isom-tail"));
      case "os-dirs":
        return ClientstepTailProbes.osDirs(runDir);
      case "stats-received":
        return ClientstepTailAgain.statsReceived(new File(runDir, "stats-received"));
      case "second-start":
        return ClientstepTailAgain.secondStart(runDir);
      case "textures-again":
        ClientstepScript.require(op.length > 2, "tail textures-again NAME...");
        return ClientstepTailAgain.textures(mc, java.util.Arrays.copyOfRange(op, 2, op.length));
      case "isom-run":
        ClientstepScript.require(op.length == 4, "tail isom-run SEED SIZE");
        return ClientstepTailProbes.run(new File(runDir, "isom-run"), Long.parseLong(op[2]), Integer.parseInt(op[3]));
      default:
        throw new IllegalArgumentException("unknown tail op: " + op[1]);
    }
  }

  static String finish(net.minecraft.client.Minecraft mc) {
    mc.func_28002_e();
    return "tail oom-free 1";
  }

  private static String statsJson(File dir) {
    try {
      ClientstepScript.require(dir.isDirectory() || dir.mkdirs(), "cannot create " + dir);
      StatFileWriter sfw = ClientstepReflect.allocate(StatFileWriter.class);
      ClientstepReflect.set(sfw, StatFileWriter.class,
          "@f:net/minecraft/src/StatFileWriter:field_25102_a", new HashMap<Object, Object>());
      ClientstepReflect.set(sfw, StatFileWriter.class,
          "@f:net/minecraft/src/StatFileWriter:field_25101_b", new HashMap<Object, Object>());
      Session session = new Session("Worldline", "");
      StatsSyncher syncher = ClientstepReflect.allocate(StatsSyncher.class);
      File unsent = new File(dir, "stats_worldline_unsent.dat");
      File sent = new File(dir, "stats_worldline.dat");
      File uTmp = new File(dir, "stats_worldline_unsent.tmp");
      File sTmp = new File(dir, "stats_worldline.tmp");
      File uOld = new File(dir, "stats_worldline_unsent.old");
      File sOld = new File(dir, "stats_worldline.old");
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27434_e", unsent);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27433_f", sent);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27432_g", uTmp);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27431_h", sTmp);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27430_i", uOld);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27429_j", sOld);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27435_d", sfw);
      ClientstepReflect.set(syncher, StatsSyncher.class, "@f:net/minecraft/src/StatsSyncher:field_27428_k", session);
      ClientstepReflect.set(sfw, StatFileWriter.class, "@f:net/minecraft/src/StatFileWriter:statsSyncher", syncher);

      // Valid JSON syntax exercising all escapes/number productions while missing "stats-change"
      // so StatFileWriter triggers J_CompactJsonFormatter cleanly.
      String badSchema = "{\"wrong\":[1.5E+2,-0.5,true,false,null,{\"k\":\"a\\\"\\/\\\\\\b\\f\\n\\r\\t\\u0041\"}]}";
      Files.write(sent.toPath(), badSchema.getBytes(StandardCharsets.UTF_8));
      Map<?, ?> badResult = StatsSyncher.func_27409_a(syncher, sent, sTmp, sOld);

      Map<StatBase, Integer> validMap = Collections.singletonMap(StatList.startGameStat, Integer.valueOf(2));
      byte[] validBytes = StatFileWriter.func_27185_a("Worldline", "local", validMap)
          .getBytes(StandardCharsets.UTF_8);
      Files.write(unsent.toPath(), validBytes);
      Files.write(sent.toPath(), validBytes);
      Map<?, ?> unsentMap = StatsSyncher.func_27409_a(syncher, unsent, uTmp, uOld);
      sfw.func_27179_a(unsentMap);
      new ThreadStatSyncherReceive(syncher).run();
      syncher.func_27425_c();
      return "tail stats-json bad=" + (badResult == null ? 1 : 0) + " stat=" + sfw.writeStat(StatList.startGameStat);
    } catch (IOException error) {
      throw new IllegalStateException("stats-json tail failed", error);
    }
  }

  private static String paidCheck(net.minecraft.client.Minecraft mc) {
    ProxySelector prev = ProxySelector.getDefault();
    try (ServerSocket server = new ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))) {
      Thread responder = new Thread(() -> {
        try (Socket client = server.accept()) {
          OutputStream out = client.getOutputStream();
          out.write("HTTP/1.0 400 Bad Request\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
          out.flush();
        } catch (IOException ignored) {
          // socket closed
        }
      }, "worldline-paid-stub");
      responder.setDaemon(true);
      responder.start();
      final InetSocketAddress addr = new InetSocketAddress("127.0.0.1", server.getLocalPort());
      ProxySelector.setDefault(new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
          return Collections.singletonList(new Proxy(Proxy.Type.HTTP, addr));
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
        }
      });
      java.io.PrintStream oldErr = System.err;
      System.setErr(new java.io.PrintStream(new java.io.OutputStream() {
        @Override
        public void write(int b) {
        }
      }));
      try {
        new ThreadCheckHasPaid(mc).run();
      } finally {
        System.setErr(oldErr);
      }
      responder.join(2000L);
      return "tail paid-check 1";
    } catch (Exception error) {
      throw new IllegalStateException("paid-check tail failed", error);
    } finally {
      ProxySelector.setDefault(prev);
    }
  }

  private static String isomAndLoadScreen(net.minecraft.client.Minecraft mc, File dir) {
    ClientstepScript.require(dir.isDirectory() || dir.mkdirs(), "cannot create " + dir);
    nextIsomDir = dir;
    ProbeIsom isom = new ProbeIsom();
    isom.setSize(64, 64);
    isom.loadWorld("world");
    BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
    Graphics2D graphics = image.createGraphics();
    try {
      isom.drawScreen(graphics);
    } finally {
      graphics.dispose();
      isom.exit();
    }
    mc.setServer("127.0.0.1", 25565);
    mc.setServer(null, 0);
    try {
      ClientstepReflect.call(mc, net.minecraft.client.Minecraft.class,
          "@m:net/minecraft/client/Minecraft:loadScreen:()V");
    } catch (IllegalStateException error) {
      throw new IllegalStateException("loadScreen failed", error);
    }
    UnexpectedThrowable ut = new UnexpectedThrowable("Worldline check", new RuntimeException("forced"));
    return "tail isom-loadscreen desc=" + (ut.description != null && ut.exception != null ? 1 : 0);
  }

  private static final class ProbeIsom extends CanvasIsomPreview {
    private static final long serialVersionUID = 1L;

    @Override
    public File getMinecraftDir() {
      return nextIsomDir;
    }
  }
}
