import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * The render health probe's agent (Pack Doctor adds it to render health runs only). Its argument is a
 * `renderhealth 1` file:
 *
 * <pre>
 * runtime JAR                        the RenderHealthHooks runtime, appended to the bootstrap search path
 * out FILE                           where the records are written (every 100 frames and at exit)
 * limit N                            stop probing after N frames (0: never)
 * phase NAME                         phase indices in order; phase 0 is "other"
 * root CLASS NAME DESC               a frame root
 * method CLASS NAME DESC PHASE       the method's body runs in PHASE
 * call CLASS NAME DESC OWNER ONAME ODESC PHASE   one call site inside CLASS.NAME runs in PHASE
 * deep on                            also bracket hook sites and record caught exceptions
 * base JAR                           the base game's classes; deep mode treats every other class as a mod's
 * skip CLASS|PACKAGE/                a class (with its nested classes) or package deep mode leaves alone
 * skip-source PATH                   nor any class loaded from under PATH (the harness's own classes)
 * </pre>
 *
 * It only adds static calls into RenderHealthHooks, plus one handler per frame root that records an escaping
 * exception and rethrows it; the hooks only read GL state, which the Doctor proves by comparing frame hashes
 * with the probe on and off. Written in Java 8 against the JDK's internal ASM, so it runs on the game JDK too.
 */
public final class RenderHealthAgent implements ClassFileTransformer {
    static final String HOOKS = "RenderHealthHooks";
    private static final String[] BUILTIN_SKIP = {"java/", "javax/", "jdk/", "sun/", "com/sun/", "org/lwjgl/",
        "org/objectweb/", "org/spongepowered/", "net/fabricmc/", "com/google/", "org/apache/", "paulscode/",
        "com/jcraft/", "org/w3c/", "org/xml/", "RenderHealth", "PhaseClock"};
    private static final Set<String> STACK_CALLS = new HashSet<>(java.util.Arrays.asList("glPushMatrix",
        "glPopMatrix", "glPushAttrib", "glPopAttrib", "glPushClientAttrib", "glPopClientAttrib"));
    /** The newest ASM API the running JDK's copy knows (ASM5 on JDK 8, ASM9 on JDK 21). */
    static final int API = api();
    final Map<String, List<String[]>> rules = new HashMap<>();
    final Map<String, Integer> phases = new LinkedHashMap<>();
    final Set<String> base = new HashSet<>();
    final List<String> skip = new ArrayList<>();
    final List<String> skipSources = new ArrayList<>();
    boolean deep;

    private RenderHealthAgent(Path config, Instrumentation inst) throws Exception {
        Path out = null;
        int limit = 0;
        phases.put("other", 0);
        for (String line : Files.readAllLines(config)) {
            String[] p = line.trim().split(" +");
            if (p[0].isEmpty() || p[0].startsWith("#") || p[0].equals("renderhealth"))
                continue;
            if (p[0].equals("runtime"))
                inst.appendToBootstrapClassLoaderSearch(new JarFile(p[1]));
            else if (p[0].equals("out"))
                out = Paths.get(p[1]);
            else if (p[0].equals("limit"))
                limit = Integer.parseInt(p[1]);
            else if (p[0].equals("phase") && !phases.containsKey(p[1]))
                phases.put(p[1], phases.size());
            else if (p[0].equals("root") || p[0].equals("method") || p[0].equals("call"))
                rules.computeIfAbsent(p[1], k -> new ArrayList<>()).add(p);
            else if (p[0].equals("deep"))
                deep = p[1].equals("on");
            else if (p[0].equals("base"))
                readBase(p[1]);
            else if (p[0].equals("skip"))
                skip.add(p[1]);
            else if (p[0].equals("skip-source"))
                skipSources.add(p[1]);
            else if (!p[0].equals("phase"))
                throw new IllegalArgumentException("renderhealth: unknown line " + line);
        }
        if (out == null)
            throw new IllegalArgumentException("renderhealth: no out line");
        RenderHealthHooks.configure(phases.keySet().toArray(new String[0]), out, limit);
    }

    private static int api() {
        for (String name : new String[] {"ASM9", "ASM8", "ASM7", "ASM6"}) {
            try {
                return Opcodes.class.getField(name).getInt(null);
            } catch (ReflectiveOperationException absent) {
                // an older JDK: try the next
            }
        }
        return Opcodes.ASM5;
    }

    public static void premain(String argument, Instrumentation inst) throws Exception {
        inst.addTransformer(new RenderHealthAgent(Paths.get(argument), inst));
    }

    private void readBase(String jar) throws Exception {
        try (JarFile file = new JarFile(jar)) {
            for (Enumeration<? extends ZipEntry> e = file.entries(); e.hasMoreElements();) {
                String name = e.nextElement().getName();
                if (name.endsWith(".class"))
                    base.add(name.substring(0, name.length() - 6));
            }
        }
    }

    int phase(String name) {
        Integer index = phases.get(name);
        if (index == null)
            throw new IllegalArgumentException("renderhealth: undeclared phase " + name);
        return index;
    }

    private boolean skipped(String name) {
        for (String prefix : BUILTIN_SKIP)
            if (name.startsWith(prefix))
                return true;
        String outer = name.contains("$") ? name.substring(0, name.indexOf('$')) : name;
        for (String entry : skip)
            if (entry.endsWith("/") ? name.startsWith(entry) : outer.equals(entry))
                return true;
        return false;
    }

    private boolean skippedSource(ProtectionDomain domain) {
        if (domain == null || domain.getCodeSource() == null || domain.getCodeSource().getLocation() == null)
            return false;
        String path = domain.getCodeSource().getLocation().getPath();
        for (String prefix : skipSources)
            if (path.startsWith(prefix))
                return true;
        return false;
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain,
            byte[] bytes) {
        if (name == null || loader == null)
            return null;
        List<String[]> mine = rules.get(name);
        boolean deepHere = deep && !skipped(name) && !skippedSource(domain);
        if (mine == null && !deepHere)
            return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            boolean mod = deepHere && !base.contains(name);
            // base classes too: jar mods and loaders patch them under their own names
            Set<String> stacky = deepHere ? stackMethods(reader) : new HashSet<String>();
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            RenderHealthRewriter rewriter = new RenderHealthRewriter(this, writer, name, loader,
                    mine == null ? new ArrayList<String[]>() : mine, stacky, deepHere && !mod, deepHere);
            reader.accept(rewriter, 0);
            return rewriter.changed ? writer.toByteArray() : null;
        } catch (RuntimeException error) {
            System.err.println("renderhealth: left " + name + " unchanged: " + error);
            return null;
        }
    }

    /** NAME+DESC of the methods that push or pop a GL matrix or attrib stack. */
    private static Set<String> stackMethods(ClassReader reader) {
        Set<String> found = new HashSet<>();
        reader.accept(new ClassVisitor(API) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                return new MethodVisitor(API) {
                    @Override
                    public void visitMethodInsn(int op, String owner, String callee, String cdesc, boolean itf) {
                        if (owner.startsWith("org/lwjgl/opengl/GL") && STACK_CALLS.contains(callee))
                            found.add(name + desc);
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return found;
    }

    /** A deep-mode hook site in a base class: a call out of the game into a class that is not the game's. */
    boolean hookCall(String owner, String callee) {
        return !callee.equals("<init>") && !base.contains(owner) && !skipped(owner) && !owner.startsWith("[");
    }
}
