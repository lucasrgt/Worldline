import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import jdk.internal.org.objectweb.asm.AnnotationVisitor;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.Label;
import jdk.internal.org.objectweb.asm.MethodVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * One class through the render health agent: frame roots, phase methods and call sites from the rules, and in
 * deep mode the hook sites (Mixin handlers, methods that push or pop a GL stack, calls out of the game into mod
 * code) and every catch block's exception.
 */
final class RenderHealthRewriter extends ClassVisitor {
    private static final String MERGED = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";
    private static final Map<String, Integer> SITES = new HashMap<>();
    private final RenderHealthAgent agent;
    private final String owner;
    private final ClassLoader loader;
    private final List<String[]> rules;
    private final Set<String> stacky;
    private final boolean baseDeep, deep;
    private boolean frames;
    boolean changed;

    RenderHealthRewriter(RenderHealthAgent agent, ClassVisitor next, String owner, ClassLoader loader,
            List<String[]> rules, Set<String> stacky, boolean baseDeep, boolean deep) {
        super(RenderHealthAgent.API, next);
        this.agent = agent;
        this.owner = owner;
        this.loader = loader;
        this.rules = rules;
        this.stacky = stacky;
        this.baseDeep = baseDeep;
        this.deep = deep;
    }

    static synchronized int site(String label) {
        Integer id = SITES.get(label);
        if (id == null) {
            id = RenderHealthHooks.site(label);
            SITES.put(label, id);
        }
        return id;
    }

    @Override
    public void visit(int version, int access, String name, String sig, String superName, String[] interfaces) {
        frames = (version & 0xFFFF) >= Opcodes.V1_6;
        super.visit(version, access, name, sig, superName, interfaces);
    }

    @Override
    public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
        MethodVisitor next = super.visitMethod(access, name, desc, sig, ex);
        if ((access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0)
            return next;
        String[] body = null;
        List<String[]> calls = new java.util.ArrayList<>();
        for (String[] rule : rules) {
            if (!rule[2].equals(name) || !rule[3].equals(desc))
                continue;
            if (rule[0].equals("call"))
                calls.add(rule);
            else
                body = rule;
        }
        if (body != null)
            RenderHealthHooks.matched(body[0].equals("root") ? 0 : agent.phase(body[4]));
        if (body != null && body[0].equals("root")) {
            RenderHealthHooks.useLoader(loader);
            if (name.equals("<init>"))
                throw new IllegalArgumentException("a frame root cannot be a constructor");
        }
        return new Probe(next, name, desc, body, calls);
    }

    private final class Probe extends MethodVisitor {
        private final String name, desc;
        private final String[] body;
        private final List<String[]> calls;
        private final Set<Label> handlers = new HashSet<>();
        private String mixin;
        private int site = -1;
        private boolean pendingCatch;
        private Label start;

        Probe(MethodVisitor next, String name, String desc, String[] body, List<String[]> calls) {
            super(RenderHealthAgent.API, next);
            this.name = name;
            this.desc = desc;
            this.body = body;
            this.calls = calls;
        }

        @Override
        public AnnotationVisitor visitAnnotation(String type, boolean visible) {
            AnnotationVisitor next = super.visitAnnotation(type, visible);
            if (!deep || !type.equals(MERGED))
                return next;
            return new AnnotationVisitor(RenderHealthAgent.API, next) {
                @Override
                public void visit(String key, Object value) {
                    if (key.equals("mixin"))
                        mixin = String.valueOf(value);
                    super.visit(key, value);
                }
            };
        }

        @Override
        public void visitCode() {
            super.visitCode();
            if (deep && !name.startsWith("<")) {
                if (mixin != null)
                    site = site("mixin " + mixin + " " + owner + "." + name);
                else if (stacky.contains(name + desc))
                    site = site("method " + owner + "." + name + desc);
            }
            if (body != null && body[0].equals("root")) {
                hook("rootEnter", "()V");
                start = new Label();
                super.visitLabel(start);
            } else if (body != null) {
                clock("enter", agent.phase(body[4]));
            }
            if (site >= 0)
                clock("siteEnter", site);
            changed |= body != null || site >= 0;
        }

        @Override
        public void visitTryCatchBlock(Label from, Label to, Label handler, String type) {
            if (deep)
                handlers.add(handler);
            super.visitTryCatchBlock(from, to, handler, type);
        }

        @Override
        public void visitLabel(Label label) {
            super.visitLabel(label);
            if (handlers.contains(label))
                pendingCatch = true;
        }

        @Override
        public void visitFrame(int type, int nLocal, Object[] local, int nStack, Object[] stack) {
            super.visitFrame(type, nLocal, local, nStack, stack);
            flush();
        }

        /** A catch block starts with its exception on the stack: hand a copy to the hooks. */
        private void flush() {
            if (!pendingCatch)
                return;
            pendingCatch = false;
            super.visitInsn(Opcodes.DUP);
            hook("caught", "(Ljava/lang/Throwable;)V");
            changed = true;
        }

        @Override
        public void visitInsn(int opcode) {
            flush();
            boolean returns = opcode >= Opcodes.IRETURN && opcode <= Opcodes.RETURN;
            if (returns || opcode == Opcodes.ATHROW) {
                if (site >= 0)
                    clock("siteExit", site);
                if (body != null && body[0].equals("root") && returns)
                    hook("rootExit", "()V");
                else if (body != null && !body[0].equals("root"))
                    clock("exit", agent.phase(body[4]));
            }
            super.visitInsn(opcode);
        }

        @Override
        public void visitMethodInsn(int opcode, String callee, String cname, String cdesc, boolean itf) {
            flush();
            String[] rule = null;
            for (String[] call : calls)
                if (call[4].equals(callee) && call[5].equals(cname) && call[6].equals(cdesc))
                    rule = call;
            int hookSite = rule == null && baseDeep && agent.hookCall(callee, cname)
                    ? site("call " + owner + "." + name + " -> " + callee + "." + cname) : -1;
            if (rule != null) {
                RenderHealthHooks.matched(agent.phase(rule[7]));
                clock("enter", agent.phase(rule[7]));
            }
            if (hookSite >= 0)
                clock("siteEnter", hookSite);
            super.visitMethodInsn(opcode, callee, cname, cdesc, itf);
            if (hookSite >= 0)
                clock("siteExit", hookSite);
            if (rule != null)
                clock("exit", agent.phase(rule[7]));
            changed |= rule != null || hookSite >= 0;
        }

        @Override
        public void visitIntInsn(int opcode, int operand) {
            flush();
            super.visitIntInsn(opcode, operand);
        }

        @Override
        public void visitVarInsn(int opcode, int var) {
            flush();
            super.visitVarInsn(opcode, var);
        }

        @Override
        public void visitTypeInsn(int opcode, String type) {
            flush();
            super.visitTypeInsn(opcode, type);
        }

        @Override
        public void visitFieldInsn(int opcode, String fowner, String fname, String fdesc) {
            flush();
            super.visitFieldInsn(opcode, fowner, fname, fdesc);
        }

        @Override
        public void visitJumpInsn(int opcode, Label label) {
            flush();
            super.visitJumpInsn(opcode, label);
        }

        @Override
        public void visitLdcInsn(Object value) {
            flush();
            super.visitLdcInsn(value);
        }

        @Override
        public void visitIincInsn(int var, int increment) {
            flush();
            super.visitIincInsn(var, increment);
        }

        @Override
        public void visitTableSwitchInsn(int min, int max, Label dflt, Label... labels) {
            flush();
            super.visitTableSwitchInsn(min, max, dflt, labels);
        }

        @Override
        public void visitLookupSwitchInsn(Label dflt, int[] keys, Label[] labels) {
            flush();
            super.visitLookupSwitchInsn(dflt, keys, labels);
        }

        @Override
        public void visitMultiANewArrayInsn(String type, int dims) {
            flush();
            super.visitMultiANewArrayInsn(type, dims);
        }

        /** A frame root ends with a handler that records an escaping exception, closes the frame and rethrows. */
        @Override
        public void visitMaxs(int maxStack, int maxLocals) {
            if (start != null) {
                Label end = new Label(), handler = new Label();
                super.visitLabel(end);
                super.visitTryCatchBlock(start, end, handler, "java/lang/Throwable");
                super.visitLabel(handler);
                if (frames) // no locals: the handler reads none, and TOP accepts every type
                    super.visitFrame(Opcodes.F_FULL, 0, new Object[0], 1, new Object[] {"java/lang/Throwable"});
                super.visitInsn(Opcodes.DUP);
                hook("escaped", "(Ljava/lang/Throwable;)V");
                super.visitInsn(Opcodes.ATHROW);
            }
            super.visitMaxs(maxStack, maxLocals);
        }

        private void hook(String method, String signature) {
            super.visitMethodInsn(Opcodes.INVOKESTATIC, RenderHealthAgent.HOOKS, method, signature, false);
        }

        private void clock(String method, int index) {
            super.visitLdcInsn(index);
            hook(method, "(I)V");
        }
    }
}
