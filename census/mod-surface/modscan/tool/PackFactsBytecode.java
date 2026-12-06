import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.AnnotationNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;
import jdk.internal.org.objectweb.asm.tree.analysis.Analyzer;
import jdk.internal.org.objectweb.asm.tree.analysis.Frame;
import jdk.internal.org.objectweb.asm.tree.analysis.SourceInterpreter;
import jdk.internal.org.objectweb.asm.tree.analysis.SourceValue;

/**
 * Pack Doctor registration facts with their call sites: block and item constructor ids (followed
 * through mod constructors that pass the id on), ModLoader and ModLoaderMp entity, TileEntity,
 * packet and smelting registrations, MLProp fields and static int constants. A value is a literal,
 * a static field reference or the id of the object stored in a static field.
 */
final class PackFactsBytecode {
  /**
   * Official names per side: Block, Item and Packet roots, then the EntityList and TileEntity classes
   * whose static {@code a(Class, String[, int])} mappings register vanilla and jar-mod entries.
   */
  static final Map<String, Map<String, String>> ROOTS = Map.of(
      "client", Map.of("uu", "block", "gm", "item", "ki", "packet", "jc", "entity-list", "ow", "tile-list"),
      "server", Map.of("na", "block", "ej", "item", "gt", "packet", "ga", "entity-list", "jh", "tile-list"),
      "1.2.5", Map.of("pb", "block", "yr", "item", "abs", "packet"));

  record Claim(String kind, String key, Map<String, Object> value, String site) { }

  final List<Claim> claims = new ArrayList<>();
  final List<Map<String, Object>> mlprops = new ArrayList<>();
  final Map<String, Integer> constants = new TreeMap<>();
  /** Static fields that hold a constructed block or item, by owner.name. */
  final Map<String, Claim> holders = new TreeMap<>();
  final PackFactsRecipes recipes = new PackFactsRecipes(this);
  private final Map<String, ClassNode> classes;
  private final Map<String, String> supers;
  private final Map<String, String> roots;
  private final Map<String, Forward> idParam = new HashMap<>();

  PackFactsBytecode(Map<String, ClassNode> classes, Map<String, String> supers, String side) {
    this.classes = classes;
    this.supers = supers;
    this.roots = ROOTS.get(side);
  }

  void scan() {
    for (ClassNode node : classes.values()) {
      fields(node);
    }
    for (ClassNode node : classes.values()) {
      for (MethodNode method : node.methods) {
        if (method.instructions != null && method.instructions.size() > 0) {
          method(node, method);
        }
      }
    }
  }

  /** The registry kind a class inherits from, or null. */
  String kind(String type) {
    String current = type;
    for (int depth = 0; current != null && depth < 16; depth++) {
      String kind = roots.get(current);
      if (kind != null) return kind.endsWith("-list") ? null : kind;
      current = supers.get(current);
    }
    return null;
  }

  private void fields(ClassNode node) {
    Map<String, AnnotationNode> props = new HashMap<>();
    for (FieldNode field : node.fields) {
      AnnotationNode prop = annotation(field.visibleAnnotations, "LMLProp;");
      if (prop == null) prop = annotation(field.invisibleAnnotations, "LMLProp;");
      if (prop != null) props.put(field.name, prop);
      if ((field.access & Opcodes.ACC_STATIC) != 0 && field.value instanceof Integer value)
        constants.put(node.name + "." + field.name, value);
    }
    for (MethodNode method : node.methods) {
      if (!method.name.equals("<clinit>")) continue;
      Integer last = null;
      for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext()) {
        Integer value = BytecodeCallExtractor.constInt(insn);
        if (value != null) {
          last = value;
        } else if (insn.getOpcode() == Opcodes.PUTSTATIC && insn instanceof FieldInsnNode put
            && put.owner.equals(node.name) && put.desc.equals("I") && last != null) {
          constants.put(node.name + "." + put.name, last);
          last = null;
        } else if (insn.getOpcode() >= 0) {
          last = null;
        }
      }
    }
    for (Map.Entry<String, AnnotationNode> entry : props.entrySet()) {
      Map<String, Object> row = new LinkedHashMap<>();
      row.put("class", node.name);
      row.put("field", entry.getKey());
      AnnotationNode prop = entry.getValue();
      row.put("name", entry.getKey());
      for (int i = 0; prop.values != null && i + 1 < prop.values.size(); i += 2)
        row.put(prop.values.get(i).toString(), prop.values.get(i + 1));
      Integer value = constants.get(node.name + "." + entry.getKey());
      if (value != null) row.put("default", value);
      mlprops.add(row);
    }
  }

  private void method(ClassNode node, MethodNode method) {
    Frame<SourceValue>[] frames;
    try {
      frames = new Analyzer<>(new SourceInterpreter()).analyze(node.name, method);
    } catch (Exception malformed) {
      return;
    }
    String site = node.name + "#" + method.name + method.desc;
    Map<AbstractInsnNode, Claim> created = new HashMap<>();
    for (int index = 0; index < method.instructions.size(); index++) {
      AbstractInsnNode insn = method.instructions.get(index);
      Frame<SourceValue> frame = frames[index];
      if (frame == null) continue;
      if (insn instanceof MethodInsnNode call) {
        Type[] args = Type.getArgumentTypes(call.desc);
        int base = frame.getStackSize() - args.length;
        if (call.getOpcode() == Opcodes.INVOKESPECIAL && call.name.equals("<init>")) {
          constructor(node, method, call, args, frame, base, site, created);
        } else {
          registration(call, args, frame, base, site, created);
          propagateHolder(call, frame, base, created);
        }
      } else if (insn.getOpcode() == Opcodes.PUTSTATIC && insn instanceof FieldInsnNode put) {
        AbstractInsnNode source = single(frame.getStack(frame.getStackSize() - 1));
        Claim claim = source == null ? null : created.get(source);
        if (claim != null) holders.put(put.owner + "." + put.name, claim);
      }
    }
    recipes.scan(node, method, frames, site, created);
  }

  private void propagateHolder(MethodInsnNode call, Frame<SourceValue> frame, int base,
      Map<AbstractInsnNode, Claim> created) {
    Type ret = Type.getReturnType(call.desc);
    if (call.getOpcode() != Opcodes.INVOKEVIRTUAL || base <= 0 || ret.getSort() != Type.OBJECT
        || kind(ret.getInternalName()) == null) return;
    AbstractInsnNode recv = single(frame.getStack(base - 1));
    if (recv != null && recv.getOpcode() == Opcodes.DUP) recv = recv.getPrevious();
    Claim claim = recv == null ? null : created.get(recv);
    if (claim != null) created.put(call, claim);
  }

  private void constructor(ClassNode node, MethodNode method, MethodInsnNode call, Type[] args,
      Frame<SourceValue> frame, int base, String site, Map<AbstractInsnNode, Claim> created) {
    String kind = kind(call.owner);
    if (kind == null || kind.equals("packet")) return;
    Forward forward = idParam(call.owner, call.desc);
    if (forward == null || forward.param >= args.length || args[forward.param].getSort() != Type.INT) return;
    AbstractInsnNode receiver = single(frame.getStack(base - 1));
    boolean superCall = receiver instanceof VarInsnNode load && load.var == 0 && method.name.equals("<init>");
    Map<String, Object> value = value(frame.getStack(base + forward.param), created);
    if (value == null) return;
    if (superCall && value.containsKey("param")) return;
    if (forward.offset != 0) value.put("offset", forward.offset);
    Claim claim = new Claim(kind, superCall ? node.name : call.owner, value, site);
    claims.add(claim);
    if (receiver != null && receiver.getOpcode() == Opcodes.DUP) receiver = receiver.getPrevious();
    if (receiver instanceof TypeInsnNode allocation) created.put(allocation, claim);
  }

  /** A constructor argument that reaches the vanilla root constructor's id, plus what is added to it. */
  record Forward(int param, int offset) { }

  private static final Forward ROOT = new Forward(0, 0);

  /** Which argument a constructor passes on as the id, or null when it does not pass one. */
  private Forward idParam(String owner, String desc) {
    String key = owner + desc;
    if (idParam.containsKey(key)) return idParam.get(key);
    idParam.put(key, null);
    ClassNode node = roots.containsKey(owner) ? null : classes.get(owner);
    Forward result = ROOT;
    if (node != null) {
      result = null;
      for (MethodNode method : node.methods) {
        if (method.name.equals("<init>") && method.desc.equals(desc)) result = forwardedParam(node, method);
      }
    }
    idParam.put(key, result);
    return result;
  }

  private Forward forwardedParam(ClassNode node, MethodNode method) {
    Frame<SourceValue>[] frames;
    try {
      frames = new Analyzer<>(new SourceInterpreter()).analyze(node.name, method);
    } catch (Exception malformed) {
      return null;
    }
    for (int index = 0; index < method.instructions.size(); index++) {
      if (!(method.instructions.get(index) instanceof MethodInsnNode call) || frames[index] == null
          || !call.name.equals("<init>") || !call.owner.equals(node.superName)) continue;
      Forward next = idParam(call.owner, call.desc);
      Type[] args = Type.getArgumentTypes(call.desc);
      if (next == null || next.param >= args.length) return null;
      Frame<SourceValue> frame = frames[index];
      AbstractInsnNode source = single(frame.getStack(frame.getStackSize() - args.length + next.param));
      int offset = next.offset;
      int op = source == null ? -1 : source.getOpcode();
      if (op == Opcodes.IADD || op == Opcodes.ISUB) {
        Frame<SourceValue> math = frames[method.instructions.indexOf(source)];
        AbstractInsnNode left = single(math.getStack(math.getStackSize() - 2));
        AbstractInsnNode constant = single(math.getStack(math.getStackSize() - 1));
        Integer right = constant == null ? null : BytecodeCallExtractor.constInt(constant);
        if (right == null || left == null) return null;
        offset += op == Opcodes.IADD ? right : -right;
        source = left;
      }
      if (!(source instanceof VarInsnNode load) || load.getOpcode() != Opcodes.ILOAD) return null;
      int slot = 1;
      Type[] params = Type.getArgumentTypes(method.desc);
      for (int param = 0; param < params.length; param++) {
        if (slot == load.var) return new Forward(param, offset);
        slot += params[param].getSize();
      }
      return null;
    }
    return null;
  }

  private static final Map<String, Object[]> CALLS = Map.ofEntries(
      Map.entry("ModLoader.RegisterEntityID", new Object[] {"entity", 1, 2}),
      Map.entry("ModLoader.registerEntityID", new Object[] {"entity", 1, 2}),
      Map.entry("ModLoader.RegisterTileEntity", new Object[] {"tile", 1, -1}),
      Map.entry("ModLoader.registerTileEntity", new Object[] {"tile", 1, -1}),
      Map.entry("ModLoader.AddSmelting", new Object[] {"smelting", -1, 0}),
      Map.entry("ModLoader.addSmelting", new Object[] {"smelting", -1, 0}),
      Map.entry("ModLoaderMp.RegisterEntityTrackerEntry", new Object[] {"entity-mp", -1, 1}),
      Map.entry("ModLoaderMp.RegisterNetClientHandlerEntity", new Object[] {"entity-mp", -1, 1}),
      Map.entry("ModLoader.RegisterBlock", new Object[] {"block-registered", -1, -1}));

  private void registration(MethodInsnNode call, Type[] args, Frame<SourceValue> frame, int base,
      String site, Map<AbstractInsnNode, Claim> created) {
    Object[] spec = CALLS.get(call.owner + "." + call.name);
    String owner = call.getOpcode() == Opcodes.INVOKESTATIC ? roots.getOrDefault(call.owner, "") : "";
    if (spec == null && owner.equals("packet") && call.desc.startsWith("(IZZLjava/lang/Class;)"))
      spec = new Object[] {"packet", 3, 0};
    if (spec == null && owner.equals("entity-list") && call.desc.equals("(Ljava/lang/Class;Ljava/lang/String;I)V"))
      spec = new Object[] {"entity", 1, 2};
    if (spec == null && owner.equals("tile-list") && call.desc.equals("(Ljava/lang/Class;Ljava/lang/String;)V"))
      spec = new Object[] {"tile", 1, -1};
    if (spec == null || base < 0) return;
    String kind = (String) spec[0];
    int keyArg = (Integer) spec[1], idArg = (Integer) spec[2];
    String key = keyArg >= 0 && keyArg < args.length ? text(frame.getStack(base + keyArg)) : null;
    if (key == null) key = args.length > 0 ? text(frame.getStack(base)) : null;
    Map<String, Object> value = idArg >= 0 && idArg < args.length ? value(frame.getStack(base + idArg), created)
        : new LinkedHashMap<>();
    if (value == null || kind.equals("block-registered")) return;
    String type = args.length > 0 && args[0].getSort() == Type.OBJECT ? text(frame.getStack(base)) : null;
    if (type != null && !type.equals(key)) value.put("type", type); // the registered class, which renames keep
    claims.add(new Claim(kind, key == null ? "?" : key, value, site));
  }

  Map<String, Object> value(SourceValue source, Map<AbstractInsnNode, Claim> created) {
    AbstractInsnNode insn = single(source);
    if (insn == null) return null;
    Map<String, Object> value = new LinkedHashMap<>();
    Integer literal = BytecodeCallExtractor.constInt(insn);
    if (literal != null) {
      value.put("literal", literal);
    } else if (insn instanceof FieldInsnNode field && insn.getOpcode() == Opcodes.GETSTATIC
        && field.desc.equals("I")) {
      value.put("field", field.owner + "." + field.name);
    } else if (insn instanceof FieldInsnNode field && insn.getOpcode() == Opcodes.GETFIELD && field.desc.equals("I")
        && kind(field.owner) != null) {
      value.put("idOf", holder(field));
    } else if (insn instanceof VarInsnNode load && load.getOpcode() == Opcodes.ILOAD) {
      value.put("param", load.var);
    } else {
      return null;
    }
    return value;
  }

  private String holder(FieldInsnNode idField) {
    AbstractInsnNode previous = idField.getPrevious();
    if (previous instanceof FieldInsnNode holder && previous.getOpcode() == Opcodes.GETSTATIC)
      return holder.owner + "." + holder.name;
    return "?";
  }

  private static String text(SourceValue source) {
    AbstractInsnNode insn = single(source);
    if (insn instanceof jdk.internal.org.objectweb.asm.tree.LdcInsnNode ldc) {
      if (ldc.cst instanceof String text) return text;
      if (ldc.cst instanceof Type type) return type.getInternalName();
    }
    return null;
  }

  static AbstractInsnNode single(SourceValue source) {
    return source != null && source.insns.size() == 1 ? source.insns.iterator().next() : null;
  }

  private static AnnotationNode annotation(List<AnnotationNode> list, String desc) {
    if (list == null) return null;
    for (AnnotationNode node : list) if (desc.equals(node.desc)) return node;
    return null;
  }
}
