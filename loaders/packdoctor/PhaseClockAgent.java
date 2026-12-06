import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;

import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * The optimization lab's phase clock agent (off by default; Pack Doctor adds it to profile runs only). Its
 * argument is a `phaseclock 1` file:
 *
 * <pre>
 * runtime JAR            the PhaseClock runtime, appended to the bootstrap search path
 * out FILE               where the records are written at exit
 * phase NAME             phase indices in order; phase 0 is "other"
 * root CLASS NAME DESC open|close         a tick or frame root; a record closes when a close root exits
 * method CLASS NAME DESC PHASE            the method's own body runs in PHASE
 * call CLASS NAME DESC OWNER ONAME ODESC PHASE   one call site inside CLASS.NAME runs in PHASE
 * mark CLASS NAME DESC                    every entry counts one mark; each record carries the count at its close
 * </pre>
 *
 * It only adds static calls into PhaseClock around the named methods and call sites; it never changes what the
 * game computes, which the lab proves by comparing trace hashes with and without it.
 */
public final class PhaseClockAgent implements ClassFileTransformer {
    private static final String CLOCK = "worldline/lab/PhaseClock";
    private final Map<String, List<String[]>> rules = new HashMap<>();
    private final Map<String, Integer> phases = new LinkedHashMap<>();

    private PhaseClockAgent(Path config, Instrumentation inst) throws Exception {
        Path out = null;
        phases.put("other", 0);
        for (String line : Files.readAllLines(config)) {
            String[] p = line.trim().split(" +");
            if (p[0].isEmpty() || p[0].startsWith("#") || p[0].equals("phaseclock"))
                continue;
            switch (p[0]) {
                case "runtime" -> inst.appendToBootstrapClassLoaderSearch(new JarFile(p[1]));
                case "out" -> out = Path.of(p[1]);
                case "phase" -> phases.putIfAbsent(p[1], phases.size());
                case "root", "method", "call" -> rules.computeIfAbsent(p[1], k -> new ArrayList<>()).add(p);
                case "mark" -> {
                    rules.computeIfAbsent(p[1], k -> new ArrayList<>()).add(p);
                    worldline.lab.PhaseClock.useMarks();
                }
                default -> throw new IllegalArgumentException("phaseclock: unknown line " + line);
            }
        }
        if (out == null)
            throw new IllegalArgumentException("phaseclock: no out line");
        worldline.lab.PhaseClock.configure(phases.keySet().toArray(new String[0]), out);
    }

    static void install(String argument, Instrumentation inst) throws Exception {
        inst.addTransformer(new PhaseClockAgent(Path.of(argument), inst));
    }

    private int phase(String name) {
        Integer index = phases.get(name);
        if (index == null)
            throw new IllegalArgumentException("phaseclock: undeclared phase " + name);
        return index;
    }

    @Override
    public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain,
            byte[] bytes) {
        List<String[]> mine = name == null ? null : rules.get(name);
        if (mine == null)
            return null;
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
            reader.accept(new Rewriter(writer, mine), 0);
            return writer.toByteArray();
        } catch (RuntimeException error) {
            System.err.println("phaseclock: left " + name + " unchanged: " + error);
            return null;
        }
    }

    private final class Rewriter extends ClassVisitor {
        private final List<String[]> mine;

        Rewriter(ClassVisitor next, List<String[]> mine) {
            super(Opcodes.ASM9, next);
            this.mine = mine;
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String desc, String signature, String[] ex) {
            MethodVisitor next = super.visitMethod(access, name, desc, signature, ex);
            if ((access & Opcodes.ACC_ABSTRACT) != 0)
                return next;
            String[] body = null;
            List<String[]> calls = new ArrayList<>();
            for (String[] rule : mine) {
                if (!rule[2].equals(name) || !rule[3].equals(desc))
                    continue;
                if (rule[0].equals("call"))
                    calls.add(rule);
                else
                    body = rule;
            }
            if (body == null && calls.isEmpty())
                return next;
            return new Timed(next, body, calls);
        }
    }

    private final class Timed extends MethodVisitor {
        private final String[] body;
        private final List<String[]> calls;

        Timed(MethodVisitor next, String[] body, List<String[]> calls) {
            super(Opcodes.ASM9, next);
            this.body = body;
            this.calls = calls;
            if (body != null && body[0].equals("mark"))
                worldline.lab.PhaseClock.markMatched();
            else if (body != null)
                worldline.lab.PhaseClock.matched(body[0].equals("root") ? 0 : phase(body[4]));
        }

        @Override
        public void visitCode() {
            super.visitCode();
            if (body != null)
                enter(body);
        }

        @Override
        public void visitInsn(int opcode) {
            boolean leaves = opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN || opcode == Opcodes.ATHROW;
            if (body != null && !body[0].equals("mark") && leaves)
                exit(body);
            super.visitInsn(opcode);
        }

        @Override
        public void visitMethodInsn(int opcode, String owner, String name, String desc, boolean itf) {
            String[] site = null;
            for (String[] rule : calls)
                if (rule[4].equals(owner) && rule[5].equals(name) && rule[6].equals(desc))
                    site = rule;
            if (site == null) {
                super.visitMethodInsn(opcode, owner, name, desc, itf);
                return;
            }
            int index = phase(site[7]);
            worldline.lab.PhaseClock.matched(index);
            clock("enter", index);
            super.visitMethodInsn(opcode, owner, name, desc, itf);
            clock("exit", index);
        }

        private void enter(String[] rule) {
            if (rule[0].equals("mark"))
                super.visitMethodInsn(Opcodes.INVOKESTATIC, CLOCK, "mark", "()V", false);
            else if (rule[0].equals("root"))
                super.visitMethodInsn(Opcodes.INVOKESTATIC, CLOCK, "rootEnter", "()V", false);
            else
                clock("enter", phase(rule[4]));
        }

        private void exit(String[] rule) {
            if (rule[0].equals("root")) {
                super.visitInsn(rule[4].equals("close") ? Opcodes.ICONST_1 : Opcodes.ICONST_0);
                super.visitMethodInsn(Opcodes.INVOKESTATIC, CLOCK, "rootExit", "(Z)V", false);
            } else {
                clock("exit", phase(rule[4]));
            }
        }

        private void clock(String method, int index) {
            super.visitLdcInsn(index);
            super.visitMethodInsn(Opcodes.INVOKESTATIC, CLOCK, method, "(I)V", false);
        }
    }
}

/** The agent's entry: export the JDK's ASM to this agent, then install the transformer that uses it. */
final class PhaseClockStart {
    private PhaseClockStart() {
    }

    public static void premain(String argument, Instrumentation inst) throws Exception {
        Module self = PhaseClockStart.class.getModule();
        inst.redefineModule(Object.class.getModule(), Set.of(), Map.of("jdk.internal.org.objectweb.asm", Set.of(self)),
                Map.of(), Set.of(), Map.of());
        PhaseClockAgent.install(argument, inst);
    }
}
