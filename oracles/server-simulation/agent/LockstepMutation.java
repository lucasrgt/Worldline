import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.Arrays;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** Load-time interventions restricted to specific named Beta 1.7.3 classes in one candidate JVM. */
public final class LockstepMutation implements ClassFileTransformer {
  private static final String MC = "net/minecraft/src/";
  private static final String WORLD = MC + "World";
  private static final String CLIENT = "net/minecraft/client/Minecraft";
  private final String mutant;

  private LockstepMutation(String mutant) {
    this.mutant = mutant;
  }

  static void install(String mutant, Instrumentation instrumentation) {
    if (!LockstepCatalog.supports(mutant)
        && !Arrays.asList("wool-metadata", "extra-rng", "scheduled-order", "late-sound").contains(mutant))
      throw new IllegalArgumentException("unknown mutant: " + mutant);
    instrumentation.addTransformer(new LockstepMutation(mutant));
    System.out.println("SENSITIVITY_ARMED " + mutant);
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
    if (name == null || !name.startsWith("net/minecraft/"))
      return null;
    boolean wanted = LockstepCatalog.supports(mutant) ? LockstepCatalog.targets(mutant, name)
        : mutant.equals("wool-metadata") ? (MC + "ChunkLoader").equals(name)
        : mutant.equals("late-sound") ? (WORLD.equals(name) || CLIENT.equals(name)) : WORLD.equals(name);
    if (!wanted)
      return null;
    try {
      URL location = loader == null ? null : loader.getResource(name + ".class");
      if (location == null || !location.getProtocol().equals("file"))
        throw new IllegalStateException("expected a mapped class file: " + location);
      Path mapped = Paths.get(System.getProperty("sensitivity.mapped")).toRealPath();
      Path resource = Paths.get(location.toURI()).toRealPath();
      if (!resource.equals(mapped.resolve(name + ".class")))
        throw new IllegalStateException("class outside mapped input: " + resource);
      ClassNode node = new ClassNode();
      new ClassReader(bytes).accept(node, 0);
      int hits = 0;
      for (MethodNode method : node.methods)
        hits += LockstepCatalog.supports(mutant) ? LockstepCatalog.change(mutant, method) : change(method, name);
      int expected = mutant.equals("light-order") ? 3 : 1;
      if (hits < 1 || (!mutant.equals("extra-rng") && hits != expected))
        throw new IllegalStateException("unexpected site count " + hits + " in " + name);
      ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
      node.accept(writer);
      System.out.println("SENSITIVITY_INSTALLED " + name + " sites=" + hits);
      return writer.toByteArray();
    } catch (Throwable failure) {
      failure.printStackTrace();
      Runtime.getRuntime().halt(70); // the JVM otherwise ignores transformer exceptions
      return null;
    }
  }

  private int change(MethodNode method, String owner) {
    if (mutant.equals("late-sound") && owner.equals(CLIENT) && method.name.equals("runTick")
        && method.desc.equals("()V")) {
      method.instructions.insert(hook("tick", "()V"));
      return 1;
    }
    int hits = 0;
    boolean data = false;
    for (AbstractInsnNode op : method.instructions.toArray()) {
      if (op instanceof LdcInsnNode)
        data = "Data".equals(((LdcInsnNode) op).cst);
      if (!(op instanceof MethodInsnNode))
        continue;
      MethodInsnNode call = (MethodInsnNode) op;
      if (mutant.equals("wool-metadata") && data && method.name.equals("storeChunkInCompound")
          && call.owner.equals(MC + "NBTTagCompound") && call.name.equals("setByteArray")
          && call.desc.equals("(Ljava/lang/String;[B)V")) {
        InsnList args = new InsnList();
        args.add(new VarInsnNode(Opcodes.ALOAD, 0));
        args.add(new FieldInsnNode(Opcodes.GETFIELD, MC + "Chunk", "blocks", "[B"));
        args.add(hook("wool", "([B[B)[B"));
        method.instructions.insertBefore(op, args);
        hits++;
      } else if (mutant.equals("extra-rng") && method.name.equals("doRandomUpdateTicks")
          && call.owner.equals("java/util/Random") && call.name.equals("nextInt") && call.desc.equals("(I)I")) {
        method.instructions.set(op, hook("draw", "(Ljava/util/Random;I)I"));
        hits++;
      } else if (mutant.equals("scheduled-order") && method.name.equals("TickUpdates")
          && call.name.equals("first") && call.desc.equals("()Ljava/lang/Object;")
          && call.getPrevious() instanceof FieldInsnNode
          && ((FieldInsnNode) call.getPrevious()).owner.equals(WORLD)
          && ((FieldInsnNode) call.getPrevious()).name.equals("scheduledTickTreeSet")) {
        // Let the game's own queue select its first entry before the candidate chooses the second.
        method.instructions.insertBefore(op, new InsnNode(Opcodes.DUP));
        InsnList args = new InsnList();
        args.add(new VarInsnNode(Opcodes.ALOAD, 0));
        args.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, WORLD, "getWorldTime", "()J", false));
        args.add(hook("nextTick", "(Ljava/util/SortedSet;Ljava/lang/Object;J)Ljava/lang/Object;"));
        method.instructions.insert(op, args);
        hits++;
      } else if (mutant.equals("late-sound") && method.name.equals("playSoundAtEntity")
          && call.owner.equals(MC + "IWorldAccess") && call.name.equals("playSound")
          && call.desc.equals("(Ljava/lang/String;DDDFF)V")) {
        method.instructions.set(op, hook("sound", "(Ljava/lang/Object;Ljava/lang/String;DDDFF)V"));
        hits++;
      }
    }
    return hits;
  }

  private static MethodInsnNode hook(String name, String descriptor) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, "MutationHooks", name, descriptor, false);
  }
}
