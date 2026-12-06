import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.tree.ClassNode;

/**
 * Pack Doctor metadata of one archive: the authors that {@code fabric.mod.json} and
 * {@code mcmod.info} declare, what the archive provides to others (Fabric ids, ModLoader entry
 * classes, the loaders it contains) and the dependencies its metadata declares.
 */
final class PackFactsMeta {
  /** The ModScan dependency names of loader APIs, keyed by the class that defines each. */
  static final Map<String, String> APIS = Map.of("PlayerAPI", "PlayerAPI", "SAPI", "ShockAhPI",
      "GuiApiHelper", "GuiAPI", "ModSettingScreen", "GuiAPI", "IDResolver", "IDResolver",
      "OverrideAPI", "OverrideAPI");

  private PackFactsMeta() {
  }

  static void metadata(ScanModels.ArchiveUnit unit, Map<String, ClassNode> nodes, Map<String, Object> row) {
    TreeSet<String> authors = new TreeSet<>(), provides = new TreeSet<>(), requires = new TreeSet<>();
    String fabric = unit.textEntries().get("fabric.mod.json");
    Map<?, ?> fabricRoot = fabric == null ? null : JsonLite.asObject(JsonLite.parse(fabric));
    if (fabricRoot != null) {
      String id = JsonLite.asString(fabricRoot.get("id"));
      if (id != null) provides.add(id);
      List<?> extra = JsonLite.asArray(fabricRoot.get("provides"));
      if (extra != null) for (Object item : extra) provides.add(String.valueOf(item));
      names(fabricRoot.get("authors"), authors);
      Map<?, ?> depends = JsonLite.asObject(fabricRoot.get("depends"));
      if (depends != null)
        for (Object key : depends.keySet()) requires.add("fabric:" + key);
    }
    String mcmod = unit.textEntries().get("mcmod.info");
    Object parsed = mcmod == null ? null : JsonLite.parse(mcmod);
    List<?> entries = JsonLite.asArray(parsed);
    if (entries == null && JsonLite.asObject(parsed) != null) entries = List.of(parsed);
    for (Object entry : entries == null ? List.of() : entries) {
      Map<?, ?> info = JsonLite.asObject(entry);
      if (info == null) continue;
      names(info.get("authors"), authors);
      names(info.get("authorList"), authors);
      String id = JsonLite.asString(info.get("modid"));
      if (id != null) provides.add("forge:" + id);
      List<?> dependencies = JsonLite.asArray(info.get("dependencies"));
      if (dependencies != null) for (Object item : dependencies) requires.add("forge:" + item);
    }
    for (ClassNode node : nodes.values()) {
      String simple = node.name.substring(node.name.lastIndexOf('/') + 1);
      if (simple.startsWith("mod_")) provides.add("mod:" + simple);
      if (node.name.equals("ModLoader")) provides.add("ModLoader");
      if (node.name.equals("ModLoaderMp")) provides.add("ModLoaderMp");
      if (node.name.startsWith("forge/") || node.name.startsWith("net/minecraft/src/forge/")) provides.add("Forge");
      if (node.name.startsWith("codechicken/core/")) provides.add("CodeChickenCore");
      String api = APIS.get(node.name);
      if (api != null) provides.add(api);
    }
    row.put("authors", new ArrayList<>(authors));
    row.put("provides", new ArrayList<>(provides));
    row.put("requires", new ArrayList<>(requires));
  }

  private static void names(Object value, TreeSet<String> out) {
    List<?> list = JsonLite.asArray(value);
    if (list == null) {
      String single = JsonLite.asString(value);
      if (single != null && !single.isBlank()) out.add(single.trim());
      return;
    }
    for (Object item : list) {
      Map<?, ?> person = JsonLite.asObject(item);
      String name = person != null ? JsonLite.asString(person.get("name")) : JsonLite.asString(item);
      if (name != null && !name.isBlank()) out.add(name.trim());
    }
  }
}
