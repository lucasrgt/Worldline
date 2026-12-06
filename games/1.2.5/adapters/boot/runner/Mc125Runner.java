import java.nio.file.Path;

/** Dispatches Minecraft 1.2.5 headless boot checks and the RetroMCP FP NaN-flip audit. */
public final class Mc125Runner {
  private Mc125Runner() {
  }

  public static void main(String[] args) {
    if (args.length < 1 || args.length > 2) {
      usage();
      return;
    }
    Path root = Path.of("").toAbsolutePath().normalize();
    boolean verbose = args.length == 2 && "--report".equals(args[1]);
    if (args.length == 2 && !verbose) {
      usage();
      return;
    }
    try {
      switch (args[0]) {
        case "server" -> Mc125ServerBootCheck.run(root);
        case "client" -> Mc125ClientBootCheck.run(root);
        case "audit" -> Mc125RecompileAudit.run(root, verbose);
        case "all" -> {
          Mc125ServerBootCheck.run(root);
          Mc125ClientBootCheck.run(root);
          Mc125RecompileAudit.run(root, verbose);
        }
        default -> usage();
      }
    } catch (Exception error) {
      System.err.println("mc125 check failed: " + error.getMessage());
      System.exit(1);
    }
  }

  private static void usage() {
    System.err.println("usage: java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java"
        + " server|client|audit|all [--report]");
    System.exit(2);
  }
}
