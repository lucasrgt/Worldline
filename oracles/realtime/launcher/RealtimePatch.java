import java.util.ArrayList;
import java.util.List;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * Replaces constants in named methods of game classes: the deliberately wrong timings of the
 * real-time ablations. A site is {@code owner.method[descriptor]:from=to[@occurrence]}, sites are
 * separated by spaces, a value ends in L (long), D (double) or nothing (int), and the occurrence
 * (1-based) limits the change to one load of the constant; without it every load changes. A patched
 * class whose site matches nothing fails closed.
 */
final class RealtimePatch {
  record Site(String owner, String method, String descriptor, Number from, Number to, int occurrence) {
  }

  private RealtimePatch() {
  }

  static List<Site> parse(String spec) {
    List<Site> sites = new ArrayList<>();
    if (spec.isBlank() || spec.equals("-"))
      return sites;
    for (String token : spec.trim().split("\\s+")) {
      int colon = token.lastIndexOf(':'), equals = token.indexOf('=', colon), at = token.indexOf('@', equals);
      String target = token.substring(0, colon);
      int dot = target.lastIndexOf('.'), paren = target.indexOf('(', dot);
      String method = paren < 0 ? target.substring(dot + 1) : target.substring(dot + 1, paren);
      String descriptor = paren < 0 ? null : target.substring(paren);
      String to = at < 0 ? token.substring(equals + 1) : token.substring(equals + 1, at);
      sites.add(new Site(target.substring(0, dot), method, descriptor, value(token.substring(colon + 1, equals)),
          value(to), at < 0 ? 0 : Integer.parseInt(token.substring(at + 1))));
    }
    return sites;
  }

  private static Number value(String text) {
    if (text.endsWith("L"))
      return Long.parseLong(text.substring(0, text.length() - 1));
    if (text.endsWith("D"))
      return Double.parseDouble(text.substring(0, text.length() - 1));
    return Integer.parseInt(text);
  }

  /** {@code code} of class {@code owner} with every site of that owner applied. */
  static byte[] apply(String owner, byte[] code, List<Site> sites) {
    List<Site> mine = new ArrayList<>();
    for (Site site : sites)
      if (site.owner().equals(owner))
        mine.add(site);
    if (mine.isEmpty())
      return code;
    int[] hits = new int[mine.size()];
    ClassReader reader = new ClassReader(code);
    ClassWriter writer = new ClassWriter(reader, 0);
    reader.accept(new ClassVisitor(Opcodes.ASM9, writer) {
      @Override
      public MethodVisitor visitMethod(int access, String name, String descriptor, String signature,
          String[] exceptions) {
        MethodVisitor next = super.visitMethod(access, name, descriptor, signature, exceptions);
        List<Integer> active = new ArrayList<>();
        for (int i = 0; i < mine.size(); i++)
          if (mine.get(i).method().equals(name)
              && (mine.get(i).descriptor() == null || mine.get(i).descriptor().equals(descriptor)))
            active.add(i);
        return active.isEmpty() ? next : new Constants(next, mine, active, hits);
      }
    }, 0);
    for (int i = 0; i < hits.length; i++)
      if (hits[i] == 0)
        throw new IllegalStateException("patch site matched nothing: " + mine.get(i));
    System.out.println("REALTIME_PATCHED " + owner + " " + mine.size() + " site(s)");
    return writer.toByteArray();
  }

  /** Rewrites the loads of matching constants in one method. */
  private static final class Constants extends MethodVisitor {
    private final List<Site> sites;
    private final List<Integer> active;
    private final int[] hits;
    private final int[] seen;

    Constants(MethodVisitor next, List<Site> sites, List<Integer> active, int[] hits) {
      super(Opcodes.ASM9, next);
      this.sites = sites;
      this.active = active;
      this.hits = hits;
      this.seen = new int[sites.size()];
    }

    @Override
    public void visitInsn(int opcode) {
      Number value = null;
      if (opcode >= Opcodes.ICONST_M1 && opcode <= Opcodes.ICONST_5)
        value = opcode - Opcodes.ICONST_0;
      else if (opcode == Opcodes.LCONST_0 || opcode == Opcodes.LCONST_1)
        value = (long) (opcode - Opcodes.LCONST_0);
      else if (opcode == Opcodes.DCONST_0 || opcode == Opcodes.DCONST_1)
        value = (double) (opcode - Opcodes.DCONST_0);
      if (value == null || !replace(value))
        super.visitInsn(opcode);
    }

    @Override
    public void visitIntInsn(int opcode, int operand) {
      if ((opcode != Opcodes.BIPUSH && opcode != Opcodes.SIPUSH) || !replace(operand))
        super.visitIntInsn(opcode, operand);
    }

    @Override
    public void visitLdcInsn(Object constant) {
      if (!(constant instanceof Integer || constant instanceof Long || constant instanceof Double)
          || !replace((Number) constant))
        super.visitLdcInsn(constant);
    }

    private boolean replace(Number value) {
      for (int index : active) {
        Site site = sites.get(index);
        if (!site.from().equals(value))
          continue;
        seen[index]++;
        if (site.occurrence() != 0 && site.occurrence() != seen[index])
          continue;
        hits[index]++;
        push(site.to());
        return true;
      }
      return false;
    }

    private void push(Number value) {
      if (value instanceof Integer number && number >= Short.MIN_VALUE && number <= Short.MAX_VALUE)
        super.visitIntInsn(number >= Byte.MIN_VALUE && number <= Byte.MAX_VALUE ? Opcodes.BIPUSH : Opcodes.SIPUSH,
            number);
      else
        super.visitLdcInsn(value);
    }
  }
}
