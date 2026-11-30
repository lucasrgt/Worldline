import java.util.Set;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/** Classification rules for nondeterminism call-site categories and severities. */
final class NondeterminismRules {
  private static final Set<String> REFLECT_CLASS_METHODS = Set.of(
      "forName", "getDeclaredField", "getDeclaredFields", "getDeclaredMethod",
      "getDeclaredMethods", "getDeclaredConstructor", "getDeclaredConstructors",
      "getField", "getFields", "getMethod", "getMethods", "newInstance");
  private static final Set<String> FILE_IO_OWNERS = Set.of(
      "java/io/File", "java/io/FileInputStream", "java/io/FileOutputStream",
      "java/io/FileReader", "java/io/FileWriter", "java/io/RandomAccessFile");
  private static final Set<String> SOCKET_OWNERS = Set.of(
      "java/net/Socket", "java/net/ServerSocket", "java/net/DatagramSocket",
      "java/net/MulticastSocket", "java/net/HttpURLConnection",
      "javax/net/ssl/HttpsURLConnection",
      "java/net/http/HttpClient", "java/nio/channels/SocketChannel",
      "java/nio/channels/ServerSocketChannel", "java/nio/channels/DatagramChannel",
      "java/nio/channels/Selector");
  private static final Set<String> EXECUTOR_OWNERS = Set.of(
      "java/util/concurrent/ExecutorService",
      "java/util/concurrent/ScheduledExecutorService",
      "java/util/concurrent/Executor",
      "java/util/concurrent/ThreadPoolExecutor",
      "java/util/concurrent/ScheduledThreadPoolExecutor",
      "java/util/concurrent/ForkJoinPool");

  private NondeterminismRules() {
  }

  record Match(String category, String severity, String target, String detail) {
  }

  static Match classify(
      MethodNode method,
      MethodInsnNode call,
      String context,
      boolean recentClock,
      HashOrderCheck hashCheck) {
    String owner = call.owner;
    String name = call.name;
    String desc = call.desc;
    String target = owner + "#" + name + desc;

    Match m = checkTime(owner, name, target, context);
    if (m != null) return m;
    m = checkConcurrency(owner, name, target);
    if (m != null) return m;
    m = checkRng(owner, name, desc, target, recentClock);
    if (m != null) return m;
    m = checkHash(method, call, owner, name, desc, target, hashCheck);
    if (m != null) return m;
    m = checkReflection(owner, name, target);
    if (m != null) return m;
    m = checkFileIo(owner, name, target, context);
    if (m != null) return m;
    return checkNetwork(owner, name, target);
  }

  private static Match checkTime(String owner, String name, String target, String ctx) {
    if ("java/lang/System".equals(owner)
        && ("currentTimeMillis".equals(name) || "nanoTime".equals(name))) {
      return new Match("TIME", "NEEDS-REVIEW", target, "clock:" + ctx);
    }
    if (("java/util/Date".equals(owner) && ("<init>".equals(name) || "getTime".equals(name)))
        || ("java/util/Calendar".equals(owner) && "getInstance".equals(name))
        || ("java/util/GregorianCalendar".equals(owner) && "<init>".equals(name))) {
      return new Match("TIME", "NEEDS-REVIEW", target, "calendar-clock:" + ctx);
    }
    if (owner.startsWith("java/time/")
        && ("now".equals(name) || name.startsWith("system") || "millis".equals(name))) {
      return new Match("TIME", "NEEDS-REVIEW", target, "java-time:" + ctx);
    }
    return null;
  }

  private static Match checkConcurrency(String owner, String name, String target) {
    if ("java/lang/Thread".equals(owner)) {
      if ("start".equals(name) || "<init>".equals(name)) {
        return new Match("CONCURRENCY", "BLOCKING", target, "thread-spawn");
      }
      if ("sleep".equals(name)) {
        return new Match("CONCURRENCY", "NEEDS-REVIEW", target, "thread-sleep");
      }
    }
    if ("java/util/Timer".equals(owner)
        && ("<init>".equals(name) || name.startsWith("schedule"))) {
      return new Match("CONCURRENCY", "BLOCKING", target, "timer-thread");
    }
    if ("java/util/concurrent/Executors".equals(owner) && name.startsWith("new")) {
      return new Match("CONCURRENCY", "BLOCKING", target, "executor-pool");
    }
    if (EXECUTOR_OWNERS.contains(owner)
        && ("execute".equals(name) || "submit".equals(name) || "<init>".equals(name)
            || name.startsWith("schedule") || name.startsWith("invoke")
            || "commonPool".equals(name))) {
      return new Match("CONCURRENCY", "BLOCKING", target, "executor-dispatch");
    }
    if ("java/util/concurrent/CompletableFuture".equals(owner) && name.endsWith("Async")) {
      return new Match("CONCURRENCY", "BLOCKING", target, "async-future");
    }
    if ("parallelStream".equals(name)
        || (owner.startsWith("java/util/stream/") && "parallel".equals(name))) {
      return new Match("CONCURRENCY", "BLOCKING", target, "parallel-stream");
    }
    return null;
  }

  private static Match checkRng(
      String owner, String name, String desc, String target, boolean recentClock) {
    if ("java/lang/Math".equals(owner) && "random".equals(name)) {
      return new Match("RNG", "NEUTRALIZABLE", target, "math-random;lockstep-seeded");
    }
    if ("java/util/Random".equals(owner) && "<init>".equals(name)) {
      if ("()V".equals(desc)) {
        return new Match("RNG", "NEUTRALIZABLE", target, "unseeded-random;lockstep-rewritable");
      }
      if ("(J)V".equals(desc) && recentClock) {
        return new Match("RNG", "NEUTRALIZABLE", target, "clock-seeded-random;rewritable");
      }
    }
    if ("java/util/concurrent/ThreadLocalRandom".equals(owner) && "current".equals(name)) {
      return new Match("RNG", "NEUTRALIZABLE", target, "thread-local-random;rewritable");
    }
    if ("java/util/SplittableRandom".equals(owner) && "<init>".equals(name) && "()V".equals(desc)) {
      return new Match("RNG", "NEUTRALIZABLE", target, "splittable-random;rewritable");
    }
    if ("java/security/SecureRandom".equals(owner)
        && ("<init>".equals(name) || name.startsWith("getInstance")
            || "generateSeed".equals(name))) {
      return new Match("RNG", "BLOCKING", target, "os-entropy-rng");
    }
    return null;
  }

  private static Match checkHash(
      MethodNode method,
      MethodInsnNode call,
      String owner,
      String name,
      String desc,
      String target,
      HashOrderCheck hashCheck) {
    if ("java/lang/System".equals(owner) && "identityHashCode".equals(name)) {
      return new Match("HASH_ORDER", "NEEDS-REVIEW", target, "identity-hash-code");
    }
    if ("java/lang/Object".equals(owner) && "hashCode".equals(name) && "()I".equals(desc)) {
      return new Match("HASH_ORDER", "NEEDS-REVIEW", target, "object-hash-code");
    }
    HashOrderCheck.HashFinding hf = hashCheck.check(method, call);
    if (hf != null) {
      return new Match("HASH_ORDER", hf.severity(), hf.target(), hf.detail());
    }
    return null;
  }

  private static Match checkReflection(String owner, String name, String target) {
    if ("sun/misc/Unsafe".equals(owner) || "jdk/internal/misc/Unsafe".equals(owner)) {
      return new Match("REFLECTION", "BLOCKING", target, "unsafe-access");
    }
    if (owner.startsWith("java/lang/reflect/")
        && !owner.endsWith("Exception") && !owner.endsWith("Modifier")) {
      return new Match("REFLECTION", "NEEDS-REVIEW", target, "java-reflect");
    }
    if ("java/lang/Class".equals(owner) && REFLECT_CLASS_METHODS.contains(name)) {
      return new Match("REFLECTION", "NEEDS-REVIEW", target, "class-reflection");
    }
    if (owner.startsWith("java/lang/invoke/MethodHandles")
        && (name.contains("lookup") || name.startsWith("unreflect") || name.startsWith("find"))) {
      return new Match("REFLECTION", "NEEDS-REVIEW", target, "method-handle-lookup");
    }
    if (("ModLoader".equals(owner)
            && ("getPrivateValue".equals(name) || "setPrivateValue".equals(name)))
        || owner.endsWith("/ReflectionHelper") || owner.endsWith("/ReflectionManager")) {
      return new Match("REFLECTION", "NEEDS-REVIEW", target, "mod-reflection-helper");
    }
    return null;
  }

  private static Match checkFileIo(String owner, String name, String target, String ctx) {
    boolean io = (FILE_IO_OWNERS.contains(owner) && "<init>".equals(name))
        || owner.equals("java/nio/file/Files")
        || (owner.equals("java/nio/file/Paths") && "get".equals(name))
        || (owner.equals("java/nio/file/Path") && "of".equals(name))
        || (owner.equals("java/nio/channels/FileChannel") && "open".equals(name));
    if (!io) {
      return null;
    }
    String severity = "tick".equals(ctx) ? "BLOCKING" : "NEEDS-REVIEW";
    return new Match("FILE_IO", severity, target, "io-" + ctx);
  }

  private static Match checkNetwork(String owner, String name, String target) {
    if (SOCKET_OWNERS.contains(owner)
        || ("java/net/InetAddress".equals(owner)
            && (name.startsWith("getBy") || name.startsWith("getAllBy")
                || "getLocalHost".equals(name)))) {
      return new Match("NETWORK", "BLOCKING", target, "network-socket");
    }
    if ("java/net/URLConnection".equals(owner)
        || ("java/net/URL".equals(owner)
            && ("openConnection".equals(name) || "openStream".equals(name)
                || "getContent".equals(name)))) {
      return new Match("NETWORK", "NEEDS-REVIEW", target, "url-stream-or-http");
    }
    return null;
  }
}
