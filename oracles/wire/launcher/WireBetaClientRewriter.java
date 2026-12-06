import jdk.internal.org.objectweb.asm.ClassReader;

/** Apply the same close-clock boundary when the Beta client is prepared for a Java 8 process. */
final class WireBetaClientRewriter {
  static byte[] rewrite(byte[] bytes) {
    byte[] rewritten = WireRewriter.rewrite(bytes);
    return "pf".equals(new ClassReader(bytes).getClassName()) ? WireCloseTimerSite.rewrite(rewritten) : rewritten;
  }

  private WireBetaClientRewriter() {}
}
