import java.util.List;

/** Self-tests for CollectionSwapCheck. */
public final class CollectionSwapCheckTest {
    private static final String WRITES = String.join("\n",
            "final class Twin {",
            "  void create(Object world) {",
            "    // LockstepSeeds.write(world, World.class, \"I\", new LinkedHashSet<>());",
            "    String text = \"Seeds.write(world, new TreeMap<>())\";",
            "    java.util.Map<String, Integer> sorted = new java.util.TreeMap<>();",
            "    LockstepSeeds.write(world, World.class, \"I\",",
            "        new LinkedHashSet<>((TreeSet<?>) LockstepSeeds.read(world, World.class, \"H\")));",
            "    for (String name : new String[] {\"a\", \"b\"})",
            "      Reflect.set(world, name, new java.util.LinkedHashMap<>());",
            "    Reflect.set(world, \"rand\", new java.util.Random(1L));",
            "    SavesSeeds.writeObject(world, World.class, \"I\", new TreeSet<Object>());",
            "  }",
            "}");
    private static final String REWRITER = String.join("\n",
            "final class Rewriter {",
            "  byte[] rewrite(ClassNode node) {",
            "    ClassWriter writer = new ClassWriter(0);",
            "    node.desc = \"Ljava/util/TreeMap;\";",
            "    node.owner = \"java/util/HashSet\";",
            "    node.type = \"java/util/LinkedHashSet\";",
            "    return writer.toByteArray();",
            "  }",
            "}");
    private static final String SCANNER = String.join("\n",
            "final class Scanner {",
            "  static final String ORDERED = \"java/util/LinkedHashMap\";",
            "}");

    private CollectionSwapCheckTest() {
    }

    public static void main(String[] arguments) {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        List<CollectionSwapCheck.Site> writes = CollectionSwapCheck.scan("Twin.java", WRITES);
        require(writes.size() == 3, "expected three reflective swaps, got " + writes);
        require(writes.get(0).line() == 6 && writes.get(0).statement().contains("new LinkedHashSet<>("),
                "wrong first site " + writes.get(0));
        require(writes.get(1).line() == 9 && writes.get(1).statement().startsWith(") Reflect.set("),
                "wrong second site " + writes.get(1));
        List<CollectionSwapCheck.Site> rewriter = CollectionSwapCheck.scan("Rewriter.java", REWRITER);
        require(rewriter.size() == 2 && rewriter.get(0).line() == 4 && rewriter.get(1).line() == 6,
                "expected the TreeMap and LinkedHashSet names in emitting code, got " + rewriter);
        require(CollectionSwapCheck.scan("Scanner.java", SCANNER).isEmpty(),
                "a class that emits no bytecode may name ordered types");

        CollectionSwapCheck.check(List.of(), List.of());
        fails(() -> CollectionSwapCheck.check(writes, List.of()), "an unlisted swap passed");
        CollectionSwapCheck.Entry first = new CollectionSwapCheck.Entry("swap.1", "Twin.java",
                "new LinkedHashSet<>((TreeSet", "identity hashed keys give no stable order here");
        CollectionSwapCheck.Entry second = new CollectionSwapCheck.Entry("swap.2", "Twin.java",
                "new java.util.LinkedHashMap", "identity hashed keys give no stable order here");
        CollectionSwapCheck.Entry third = new CollectionSwapCheck.Entry("swap.3", "Twin.java",
                "writeObject(world", "identity hashed keys give no stable order here");
        CollectionSwapCheck.check(writes, List.of(first, second, third));
        fails(() -> CollectionSwapCheck.check(writes, List.of(first, third)), "a partial allowlist passed");
        fails(() -> CollectionSwapCheck.check(writes, List.of(first, second, third,
                new CollectionSwapCheck.Entry("swap.4", "Other.java", "x", "a stale entry with a reason here"))),
                "a stale entry passed");
        fails(() -> CollectionSwapCheck.check(writes, List.of(first, third,
                new CollectionSwapCheck.Entry("swap.2", "Twin.java", "new java.util.LinkedHashMap", "needed"))),
                "an entry without a written reason passed");
        System.out.println("  collection swap self-test: passed");
    }

    private static void fails(Runnable check, String message) {
        try {
            check.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new IllegalStateException(message);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
