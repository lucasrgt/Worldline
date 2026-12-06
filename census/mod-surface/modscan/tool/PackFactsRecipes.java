import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.TypeInsnNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;
import jdk.internal.org.objectweb.asm.tree.analysis.Frame;
import jdk.internal.org.objectweb.asm.tree.analysis.SourceValue;

/** Static extractor for shaped crafting recipes registered via ModLoader, CraftingManager, Forge, or StationAPI. */
final class PackFactsRecipes {
  private static final Set<String> STACK_TYPES = Set.of(
      "fy", "iz", "aan", "kp", "net/minecraft/class_31", "net/minecraft/src/ItemStack", "ItemStack");
  private static final Set<String> BLOCK_TYPES = Set.of(
      "uu", "na", "pb", "vz", "net/minecraft/class_17", "net/minecraft/src/Block", "Block");
  private static final Set<String> ITEM_TYPES = Set.of(
      "gm", "ej", "yr", "id", "net/minecraft/class_124", "net/minecraft/src/Item", "Item");
  private static final Set<String> MANAGERS = Set.of(
      "ey", "hk", "jb", "fr", "CraftingManager", "net/minecraft/src/CraftingManager");

  final List<Map<String, Object>> list = new ArrayList<>();
  private final PackFactsBytecode bytecode;

  PackFactsRecipes(PackFactsBytecode bytecode) {
    this.bytecode = bytecode;
  }

  void scan(ClassNode node, MethodNode method, Frame<SourceValue>[] frames, String site,
      Map<AbstractInsnNode, PackFactsBytecode.Claim> created) {
    Map<AbstractInsnNode, Integer> idxOf = new IdentityHashMap<>();
    for (int i = 0; i < method.instructions.size(); i++) idxOf.put(method.instructions.get(i), i);
    Map<AbstractInsnNode, Map<Integer, AbstractInsnNode>> arrays = new IdentityHashMap<>();
    Map<AbstractInsnNode, Map<String, Object>> stacks = new IdentityHashMap<>();
    Map<AbstractInsnNode, Character> chars = new IdentityHashMap<>();
    for (int i = 0; i < method.instructions.size(); i++) {
      AbstractInsnNode insn = method.instructions.get(i);
      Frame<SourceValue> frame = frames[i];
      if (frame == null) continue;
      if (insn.getOpcode() == Opcodes.ANEWARRAY) {
        arrays.put(insn, new TreeMap<>());
      } else if (insn.getOpcode() == Opcodes.AASTORE) {
        recordStore(frame, idxOf, frames, arrays);
      } else if (insn instanceof MethodInsnNode call) {
        Type[] args = Type.getArgumentTypes(call.desc);
        int base = frame.getStackSize() - args.length;
        if (base < 0) continue;
        if (call.getOpcode() == Opcodes.INVOKESPECIAL && "<init>".equals(call.name) && base > 0) {
          recordCtor(call, args, frame, base, idxOf, frames, stacks, chars, created);
        } else if (isBoxChar(call, args)) {
          Character ch = charConst(frame.getStack(base), idxOf, frames);
          if (ch != null) chars.put(insn, ch);
        } else if (isShapedCall(call, args)) {
          extractRecipe(call, frame, base, site, idxOf, frames, arrays, stacks, chars, created);
        }
      }
    }
  }

  private void recordStore(Frame<SourceValue> frame, Map<AbstractInsnNode, Integer> idxOf,
      Frame<SourceValue>[] frames, Map<AbstractInsnNode, Map<Integer, AbstractInsnNode>> arrays) {
    int top = frame.getStackSize();
    if (top < 3) return;
    AbstractInsnNode arr = unwrap(PackFactsBytecode.single(frame.getStack(top - 3)), idxOf, frames);
    AbstractInsnNode idx = unwrap(PackFactsBytecode.single(frame.getStack(top - 2)), idxOf, frames);
    AbstractInsnNode val = unwrap(PackFactsBytecode.single(frame.getStack(top - 1)), idxOf, frames);
    Integer slot = idx == null ? null : BytecodeCallExtractor.constInt(idx);
    if (arr != null && slot != null && val != null) {
      arrays.computeIfAbsent(arr, k -> new TreeMap<>()).put(slot, val);
    }
  }

  private void recordCtor(MethodInsnNode call, Type[] args, Frame<SourceValue> frame, int base,
      Map<AbstractInsnNode, Integer> idxOf, Frame<SourceValue>[] frames,
      Map<AbstractInsnNode, Map<String, Object>> stacks, Map<AbstractInsnNode, Character> chars,
      Map<AbstractInsnNode, PackFactsBytecode.Claim> created) {
    AbstractInsnNode alloc = unwrap(PackFactsBytecode.single(frame.getStack(base - 1)), idxOf, frames);
    if (alloc == null) return;
    if ("java/lang/Character".equals(call.owner) && args.length == 1 && args[0].getSort() == Type.CHAR) {
      Character ch = charConst(frame.getStack(base), idxOf, frames);
      if (ch != null) chars.put(alloc, ch);
      return;
    }
    if (!STACK_TYPES.contains(call.owner) || args.length == 0) return;
    Integer damage = 0;
    if (args.length >= 3 && args[2].getSort() == Type.INT) {
      AbstractInsnNode dInsn = unwrap(PackFactsBytecode.single(frame.getStack(base + 2)), idxOf, frames);
      damage = dInsn == null ? null : BytecodeCallExtractor.constInt(dInsn);
    }
    Map<String, Object> ref = itemRef(frame.getStack(base), args[0], damage, idxOf, frames, created);
    if (ref != null) stacks.put(alloc, ref);
  }

  private Map<String, Object> itemRef(SourceValue src, Type type, Integer damage,
      Map<AbstractInsnNode, Integer> idxOf, Frame<SourceValue>[] frames,
      Map<AbstractInsnNode, PackFactsBytecode.Claim> created) {
    Map<String, Object> ref = new LinkedHashMap<>();
    if (damage != null) ref.put("damage", damage);
    if (type.getSort() == Type.INT) {
      Map<String, Object> val = bytecode.value(src, created);
      if (val == null) return null;
      ref.put("id", val);
      return ref;
    }
    AbstractInsnNode insn = unwrap(PackFactsBytecode.single(src), idxOf, frames);
    if (insn instanceof FieldInsnNode gf && gf.getOpcode() == Opcodes.GETSTATIC) {
      ref.put("field", gf.owner + "." + gf.name);
      if (damage == null) ref.put("damage", isBlock(gf.desc) ? -1 : 0);
      return ref;
    }
    PackFactsBytecode.Claim claim = insn == null ? null : created.get(insn);
    if (claim != null) {
      ref.put("kind", claim.kind());
      ref.put("key", claim.key());
      ref.put("value", claim.value());
      if (damage == null) ref.put("damage", "block".equals(claim.kind()) ? -1 : 0);
      return ref;
    }
    return null;
  }

  private void extractRecipe(MethodInsnNode call, Frame<SourceValue> frame, int base, String site,
      Map<AbstractInsnNode, Integer> idxOf, Frame<SourceValue>[] frames,
      Map<AbstractInsnNode, Map<Integer, AbstractInsnNode>> arrays,
      Map<AbstractInsnNode, Map<String, Object>> stacks, Map<AbstractInsnNode, Character> chars,
      Map<AbstractInsnNode, PackFactsBytecode.Claim> created) {
    AbstractInsnNode outInsn = unwrap(PackFactsBytecode.single(frame.getStack(base)), idxOf, frames);
    AbstractInsnNode arrInsn = unwrap(PackFactsBytecode.single(frame.getStack(base + 1)), idxOf, frames);
    Map<Integer, AbstractInsnNode> elems = arrInsn == null ? null : arrays.get(arrInsn);
    if (elems == null || elems.isEmpty()) return;
    List<String> rows = new ArrayList<>();
    int cursor = 0;
    Map<Integer, AbstractInsnNode> firstNested = arrays.get(elems.get(0));
    if (firstNested != null) {
      for (int i = 0; i < firstNested.size(); i++) {
        String row = strConst(firstNested.get(i));
        if (row == null) return;
        rows.add(row);
      }
      cursor = 1;
    } else {
      while (elems.containsKey(cursor)) {
        String row = strConst(elems.get(cursor));
        if (row == null) break;
        rows.add(row);
        cursor++;
      }
    }
    if (rows.isEmpty()) return;
    Map<String, Object> key = new TreeMap<>();
    while (elems.containsKey(cursor) && elems.containsKey(cursor + 1)) {
      Character ch = charFromNode(elems.get(cursor), idxOf, frames, chars);
      Map<String, Object> ing = ingredient(elems.get(cursor + 1), idxOf, frames, stacks, created);
      if (ch == null || ing == null) return;
      key.put(String.valueOf(ch), ing);
      cursor += 2;
    }
    if (key.isEmpty()) return;
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("site", site);
    row.put("owner", call.owner + "." + call.name);
    row.put("rows", rows);
    row.put("key", key);
    Map<String, Object> out = outInsn == null ? null : stacks.get(outInsn);
    if (out != null) row.put("output", out);
    list.add(row);
  }

  private Map<String, Object> ingredient(AbstractInsnNode insn, Map<AbstractInsnNode, Integer> idxOf,
      Frame<SourceValue>[] frames, Map<AbstractInsnNode, Map<String, Object>> stacks,
      Map<AbstractInsnNode, PackFactsBytecode.Claim> created) {
    if (insn == null) return null;
    if (stacks.containsKey(insn)) return new LinkedHashMap<>(stacks.get(insn));
    if (insn instanceof FieldInsnNode gf && gf.getOpcode() == Opcodes.GETSTATIC) {
      Map<String, Object> ref = new LinkedHashMap<>();
      ref.put("field", gf.owner + "." + gf.name);
      ref.put("damage", isBlock(gf.desc) ? -1 : 0);
      return ref;
    }
    PackFactsBytecode.Claim claim = created.get(insn);
    if (claim != null) {
      Map<String, Object> ref = new LinkedHashMap<>();
      ref.put("kind", claim.kind());
      ref.put("key", claim.key());
      ref.put("value", claim.value());
      ref.put("damage", "block".equals(claim.kind()) ? -1 : 0);
      return ref;
    }
    return null;
  }

  private boolean isBlock(String fieldDesc) {
    if (fieldDesc == null || !fieldDesc.startsWith("L") || !fieldDesc.endsWith(";")) return false;
    String internal = fieldDesc.substring(1, fieldDesc.length() - 1);
    return BLOCK_TYPES.contains(internal) || "block".equals(bytecode.kind(internal));
  }

  private static boolean isBoxChar(MethodInsnNode call, Type[] args) {
    return call.getOpcode() == Opcodes.INVOKESTATIC && "java/lang/Character".equals(call.owner)
        && "valueOf".equals(call.name) && args.length == 1 && args[0].getSort() == Type.CHAR;
  }

  private static boolean isShapedCall(MethodInsnNode call, Type[] args) {
    if (args.length != 2 || !"[Ljava/lang/Object;".equals(args[1].getDescriptor())) return false;
    String o = call.owner, n = call.name;
    if (("ModLoader".equals(o) || o.endsWith("/ModLoader")) && ("AddRecipe".equals(n) || "addRecipe".equals(n)))
      return true;
    if ("net/modificationstation/stationapi/api/recipe/CraftingRegistry".equals(o) && "addShapedRecipe".equals(n))
      return true;
    if ((o.endsWith("/GameRegistry") || "GameRegistry".equals(o))
        && ("addRecipe".equals(n) || "addShapedRecipe".equals(n)))
      return true;
    return MANAGERS.contains(o) && ("a".equals(n) || "addRecipe".equals(n));
  }

  private static Character charConst(SourceValue src, Map<AbstractInsnNode, Integer> idxOf,
      Frame<SourceValue>[] frames) {
    AbstractInsnNode insn = unwrap(PackFactsBytecode.single(src), idxOf, frames);
    Integer code = insn == null ? null : BytecodeCallExtractor.constInt(insn);
    return code != null && code >= 0 && code <= 0xffff ? (char) code.intValue() : null;
  }

  private static Character charFromNode(AbstractInsnNode insn, Map<AbstractInsnNode, Integer> idxOf,
      Frame<SourceValue>[] frames, Map<AbstractInsnNode, Character> chars) {
    if (insn == null) return null;
    if (chars.containsKey(insn)) return chars.get(insn);
    if (insn instanceof MethodInsnNode call && isBoxChar(call, Type.getArgumentTypes(call.desc))) {
      Integer idx = idxOf.get(call);
      if (idx != null && frames[idx] != null && frames[idx].getStackSize() >= 1) {
        return charConst(frames[idx].getStack(frames[idx].getStackSize() - 1), idxOf, frames);
      }
    }
    return null;
  }

  private static String strConst(AbstractInsnNode insn) {
    return insn instanceof LdcInsnNode ldc && ldc.cst instanceof String s ? s : null;
  }

  private static AbstractInsnNode unwrap(AbstractInsnNode insn, Map<AbstractInsnNode, Integer> idxOf,
      Frame<SourceValue>[] frames) {
    for (int step = 0; insn != null && step < 16; step++) {
      Integer idx = idxOf.get(insn);
      if (idx == null || frames[idx] == null) return insn;
      Frame<SourceValue> f = frames[idx];
      int op = insn.getOpcode();
      if ((op == Opcodes.DUP || op == Opcodes.CHECKCAST || op == Opcodes.ASTORE) && f.getStackSize() >= 1) {
        insn = PackFactsBytecode.single(f.getStack(f.getStackSize() - 1));
      } else if (op == Opcodes.ALOAD && insn instanceof VarInsnNode load) {
        insn = PackFactsBytecode.single(f.getLocal(load.var));
      } else {
        return insn;
      }
    }
    return insn;
  }
}
