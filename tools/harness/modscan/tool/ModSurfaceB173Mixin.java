import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AnnotationNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Extracts Sponge Mixin and MixinExtras targets from Babric/StationAPI mod classes, mapping
 * intermediary class, field, and method targets into canonical Beta 1.7.3 RetroMCP surfaces.
 */
final class ModSurfaceB173Mixin {
  private static final String MIXIN_DESC = "Lorg/spongepowered/asm/mixin/Mixin;";
  private static final String SHADOW_DESC = "Lorg/spongepowered/asm/mixin/Shadow;";
  private static final String OVERWRITE_DESC = "Lorg/spongepowered/asm/mixin/Overwrite;";
  private static final String ACCESSOR_DESC = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
  private static final String INVOKER_DESC = "Lorg/spongepowered/asm/mixin/gen/Invoker;";
  private static final Set<String> INJECTORS = Collections.unmodifiableSet(
      new HashSet<String>(Arrays.asList(
          "Lorg/spongepowered/asm/mixin/injection/Inject;",
          "Lorg/spongepowered/asm/mixin/injection/Redirect;",
          "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
          "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
          "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
          "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
          "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
          "Lcom/llamalad7/mixinextras/injector/ModifyReturnValue;",
          "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
          "Lcom/llamalad7/mixinextras/injector/v2/WrapWithCondition;")));

  private ModSurfaceB173Mixin() {
  }

  static List<String> extractTargets(ClassNode cn) {
    List<String> targets = new ArrayList<String>();
    for (AnnotationNode an : allAnnotations(cn.visibleAnnotations, cn.invisibleAnnotations)) {
      if (!MIXIN_DESC.equals(an.desc) || an.values == null) {
        continue;
      }
      for (int i = 0; i + 1 < an.values.size(); i += 2) {
        String key = String.valueOf(an.values.get(i));
        Object val = an.values.get(i + 1);
        if ("value".equals(key) && val instanceof List) {
          for (Object item : (List<?>) val) {
            if (item instanceof Type) {
              targets.add(((Type) item).getInternalName());
            }
          }
        } else if ("targets".equals(key) && val instanceof List) {
          for (Object item : (List<?>) val) {
            if (item instanceof String) {
              targets.add(((String) item).replace('.', '/'));
            }
          }
        }
      }
    }
    return targets;
  }

  static void inspectMixinMembers(
      ClassNode cn,
      List<String> mixinTargets,
      ModSurfaceB173Intermediary inter,
      ModSurfaceB173Scanner.Sink sink) {
    for (String target : mixinTargets) {
      String named = inter.interToNamed.get(target);
      if (named != null) {
        sink.record(named, "class");
      }
    }
    if (cn.fields != null) {
      for (FieldNode fn : cn.fields) {
        if (hasAnnotation(fn.visibleAnnotations, fn.invisibleAnnotations, SHADOW_DESC)) {
          for (String target : mixinTargets) {
            String surf = inter.findDeclaringSurface(target, "f:" + fn.name + ":" + fn.desc);
            if (surf != null) {
              sink.recordMember(surf, "field");
            }
          }
        }
      }
    }
    if (cn.methods == null) {
      return;
    }
    for (MethodNode mn : cn.methods) {
      List<AnnotationNode> anns = allAnnotations(mn.visibleAnnotations, mn.invisibleAnnotations);
      for (AnnotationNode an : anns) {
        if (SHADOW_DESC.equals(an.desc)) {
          recordMethodOnTargets(mixinTargets, mn.name, mn.desc, "method", inter, sink);
        } else if (OVERWRITE_DESC.equals(an.desc)) {
          recordMethodOnTargets(mixinTargets, mn.name, mn.desc, "override", inter, sink);
        } else if (ACCESSOR_DESC.equals(an.desc)) {
          String fieldName = accessorTargetName(an, mn.name);
          for (String target : mixinTargets) {
            String surf = inter.findByName(target, "f:", fieldName);
            if (surf != null) {
              sink.recordMember(surf, "reflect");
            }
          }
        } else if (INVOKER_DESC.equals(an.desc)) {
          String methodName = accessorTargetName(an, mn.name);
          for (String target : mixinTargets) {
            String surf = inter.findDeclaringSurface(target, "m:" + methodName + ":" + mn.desc);
            if (surf == null) {
              surf = inter.findByName(target, "m:", methodName);
            }
            if (surf != null) {
              sink.recordMember(surf, "reflect");
            }
          }
        } else if (INJECTORS.contains(an.desc)) {
          inspectInjector(an, mixinTargets, inter, sink);
        }
      }
    }
  }

  private static void inspectInjector(
      AnnotationNode an,
      List<String> mixinTargets,
      ModSurfaceB173Intermediary inter,
      ModSurfaceB173Scanner.Sink sink) {
    if (an.values == null) {
      return;
    }
    for (int i = 0; i + 1 < an.values.size(); i += 2) {
      String key = String.valueOf(an.values.get(i));
      Object val = an.values.get(i + 1);
      if ("method".equals(key)) {
        for (String spec : asStrings(val)) {
          resolveMethodSpec(mixinTargets, spec, inter, sink);
        }
      } else if ("at".equals(key)) {
        inspectAt(val, inter, sink);
      }
    }
  }

  private static void inspectAt(
      Object val, ModSurfaceB173Intermediary inter, ModSurfaceB173Scanner.Sink sink) {
    if (val instanceof AnnotationNode) {
      inspectAtNode((AnnotationNode) val, inter, sink);
    } else if (val instanceof List) {
      for (Object item : (List<?>) val) {
        if (item instanceof AnnotationNode) {
          inspectAtNode((AnnotationNode) item, inter, sink);
        }
      }
    }
  }

  private static void inspectAtNode(
      AnnotationNode at, ModSurfaceB173Intermediary inter, ModSurfaceB173Scanner.Sink sink) {
    if (at.values == null) {
      return;
    }
    for (int i = 0; i + 1 < at.values.size(); i += 2) {
      if ("target".equals(String.valueOf(at.values.get(i)))
          && at.values.get(i + 1) instanceof String) {
        resolveTargetDescriptor((String) at.values.get(i + 1), inter, sink);
      }
    }
  }

  private static void resolveTargetDescriptor(
      String target, ModSurfaceB173Intermediary inter, ModSurfaceB173Scanner.Sink sink) {
    if (!target.startsWith("L")) {
      return;
    }
    int semi = target.indexOf(';');
    if (semi < 2) {
      return;
    }
    String owner = target.substring(1, semi);
    String rest = target.substring(semi + 1);
    int lparen = rest.indexOf('(');
    int colon = rest.indexOf(':');
    if (lparen > 0) {
      String mName = rest.substring(0, lparen);
      String mDesc = rest.substring(lparen);
      String surf = inter.findDeclaringSurface(owner, "m:" + mName + ":" + mDesc);
      if (surf != null) {
        sink.recordMember(surf, "method");
      }
    } else if (colon > 0) {
      String fName = rest.substring(0, colon);
      String fDesc = rest.substring(colon + 1);
      String surf = inter.findDeclaringSurface(owner, "f:" + fName + ":" + fDesc);
      if (surf != null) {
        sink.recordMember(surf, "field");
      }
    }
  }

  private static void resolveMethodSpec(
      List<String> mixinTargets,
      String spec,
      ModSurfaceB173Intermediary inter,
      ModSurfaceB173Scanner.Sink sink) {
    String clean = spec.trim();
    int lparen = clean.indexOf('(');
    if (lparen > 0) {
      String name = clean.substring(0, lparen);
      String desc = clean.substring(lparen);
      recordMethodOnTargets(mixinTargets, name, desc, "override", inter, sink);
    } else {
      for (String target : mixinTargets) {
        String surf = inter.findByName(target, "m:", clean);
        if (surf != null) {
          sink.recordMember(surf, "override");
        }
      }
    }
  }

  private static void recordMethodOnTargets(
      List<String> targets,
      String name,
      String desc,
      String kind,
      ModSurfaceB173Intermediary inter,
      ModSurfaceB173Scanner.Sink sink) {
    for (String target : targets) {
      String surf = inter.findDeclaringSurface(target, "m:" + name + ":" + desc);
      if (surf != null) {
        sink.recordMember(surf, kind);
      }
    }
  }

  private static String accessorTargetName(AnnotationNode an, String methodName) {
    if (an.values != null) {
      for (int i = 0; i + 1 < an.values.size(); i += 2) {
        if ("value".equals(String.valueOf(an.values.get(i)))
            && an.values.get(i + 1) instanceof String) {
          String v = (String) an.values.get(i + 1);
          if (!v.isEmpty()) {
            return v;
          }
        }
      }
    }
    String[] prefixes = new String[] {"get", "set", "is", "invoke", "call"};
    for (String pfx : prefixes) {
      if (methodName.startsWith(pfx) && methodName.length() > pfx.length()) {
        String rest = methodName.substring(pfx.length());
        return Character.toLowerCase(rest.charAt(0)) + rest.substring(1);
      }
    }
    return methodName;
  }

  private static List<String> asStrings(Object val) {
    List<String> out = new ArrayList<String>();
    if (val instanceof String) {
      out.add((String) val);
    } else if (val instanceof List) {
      for (Object item : (List<?>) val) {
        if (item instanceof String) {
          out.add((String) item);
        }
      }
    }
    return out;
  }

  private static boolean hasAnnotation(
      List<AnnotationNode> vis, List<AnnotationNode> invis, String desc) {
    for (AnnotationNode an : allAnnotations(vis, invis)) {
      if (desc.equals(an.desc)) {
        return true;
      }
    }
    return false;
  }

  private static List<AnnotationNode> allAnnotations(
      List<AnnotationNode> vis, List<AnnotationNode> invis) {
    List<AnnotationNode> out = new ArrayList<AnnotationNode>();
    if (vis != null) {
      out.addAll(vis);
    }
    if (invis != null) {
      out.addAll(invis);
    }
    return out;
  }
}
