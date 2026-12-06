import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Deterministic TSV formatters for the public count-only Beta 1.7.3 mod-surface ledger and the
 * local-only per-mod, class-summary, side-classification, top-uncovered, and exclusion reports.
 */
final class ModSurfaceB173Reports {
  private ModSurfaceB173Reports() {
  }

  static String formatPublicTsv(
      Map<String, Set<String>> surfaceToMods, ModSurfaceB173Evidence evidence) {
    StringBuilder sb = new StringBuilder();
    sb.append("surface\tkind\tcalling_mods\tevidence_status\n");
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      sb.append(parts[0]).append('\t').append(parts[1]).append('\t')
          .append(entry.getValue().size()).append('\t')
          .append(evidence.classify(parts[0], parts[1])).append('\n');
    }
    return sb.toString();
  }

  static String formatPerModTsv(
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToDisplay,
      ModSurfaceB173Evidence evidence) {
    StringBuilder sb = new StringBuilder();
    sb.append("surface\tkind\tcalling_mods\tevidence_status\tevidence_detail\tmods\n");
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      sb.append(parts[0]).append('\t').append(parts[1]).append('\t')
          .append(entry.getValue().size()).append('\t')
          .append(evidence.classify(parts[0], parts[1])).append('\t')
          .append(evidence.explain(parts[0], parts[1])).append('\t')
          .append(joinLimit(surfaceToDisplay.get(entry.getKey()), Integer.MAX_VALUE)).append('\n');
    }
    return sb.toString();
  }

  static String formatClassSummary(
      Map<String, Set<String>> surfaceToMods, ModSurfaceB173Evidence evidence) {
    Map<String, int[]> counts = new TreeMap<String, int[]>();
    Map<String, Integer> modsByClass = new TreeMap<String, Integer>();
    for (Map.Entry<String, Set<String>> entry : surfaceToMods.entrySet()) {
      String[] parts = entry.getKey().split("\t", -1);
      String surface = parts[0];
      String kind = parts[1];
      int hash = surface.indexOf('#');
      String cls = hash >= 0 ? surface.substring(0, hash) : surface;
      if ("class".equals(kind)) {
        modsByClass.put(cls, Integer.valueOf(entry.getValue().size()));
        continue;
      }
      int[] c = counts.get(cls);
      if (c == null) {
        c = new int[6];
        counts.put(cls, c);
      }
      c[0]++;
      String st = evidence.classify(surface, kind);
      if (st.startsWith("covered-")) {
        c[1]++;
      } else if ("uncovered-server".equals(st)) {
        c[2]++;
      } else if ("uncovered-client".equals(st)) {
        c[3]++;
      } else if ("uncovered-render-hook".equals(st)) {
        c[4]++;
      } else {
        c[5]++;
      }
    }
    StringBuilder sb = new StringBuilder();
    sb.append("class\tcalling_mods\tclass_status\tmembers_total\tcovered\tuncovered_server"
        + "\tuncovered_client\tuncovered_render\tuncovered_other\n");
    for (Map.Entry<String, Integer> entry : modsByClass.entrySet()) {
      String cls = entry.getKey();
      int[] c = counts.containsKey(cls) ? counts.get(cls) : new int[6];
      sb.append(cls).append('\t').append(entry.getValue()).append('\t')
          .append(evidence.classify(cls, "class")).append('\t')
          .append(c[0]).append('\t').append(c[1]).append('\t').append(c[2]).append('\t')
          .append(c[3]).append('\t').append(c[4]).append('\t').append(c[5]).append('\n');
    }
    return sb.toString();
  }

  static String formatModSideClassification(
      List<ModSurfaceB173Telemetry> telemetry, ModSurfaceB173Evidence evidence) {
    StringBuilder sb = new StringBuilder();
    sb.append("mod_id\tdisplay_name\tcategory\tside_class\tside_detail\tsha256\tclasses"
        + "\tvanilla_overwrites\tshared_classes\tclient_only_classes\tserver_only_classes"
        + "\thas_basemod\thas_basemodmp\thas_lwjgl\ttotal_surfaces\tuncovered_surfaces"
        + "\tsources\tclient_only_sample\n");
    for (ModSurfaceB173Telemetry t : telemetry) {
      int uncov = 0;
      for (String key : t.surfaces) {
        String[] parts = key.split("\t", -1);
        if (!evidence.classify(parts[0], parts[1]).startsWith("covered-")) {
          uncov++;
        }
      }
      sb.append(t.entry.modId).append('\t').append(t.entry.displayName).append('\t')
          .append(t.entry.category).append('\t').append(t.sideClass()).append('\t')
          .append(t.sideDetail()).append('\t').append(t.entry.sha256).append('\t')
          .append(t.entry.classes.size()).append('\t').append(t.vanillaOverwrites).append('\t')
          .append(t.sharedClasses.size()).append('\t').append(t.clientOnlyClasses.size())
          .append('\t').append(t.serverOnlyClasses.size()).append('\t')
          .append(t.hasBaseMod).append('\t').append(t.hasBaseModMp).append('\t')
          .append(t.hasLwjgl).append('\t').append(t.surfaces.size()).append('\t')
          .append(uncov).append('\t').append(joinLimit(t.entry.sourcePaths, Integer.MAX_VALUE))
          .append('\t').append(joinLimit(t.clientOnlyClasses, 10)).append('\n');
    }
    return sb.toString();
  }

  static String formatTopUncovered(
      Map<String, Set<String>> surfaceToMods,
      Map<String, Set<String>> surfaceToDisplay,
      ModSurfaceB173Evidence evidence) {
    List<Map.Entry<String, Set<String>>> rows = new ArrayList<Map.Entry<String, Set<String>>>();
    for (Map.Entry<String, Set<String>> e : surfaceToMods.entrySet()) {
      String[] parts = e.getKey().split("\t", -1);
      if (!evidence.classify(parts[0], parts[1]).startsWith("covered-")) {
        rows.add(e);
      }
    }
    Collections.sort(rows, new Comparator<Map.Entry<String, Set<String>>>() {
      @Override
      public int compare(Map.Entry<String, Set<String>> a, Map.Entry<String, Set<String>> b) {
        int cmp = Integer.compare(b.getValue().size(), a.getValue().size());
        return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
      }
    });
    StringBuilder sb = new StringBuilder();
    sb.append("rank\tsurface\tkind\tcalling_mods\tevidence_status\tevidence_detail\tmods\n");
    int rank = 0;
    for (Map.Entry<String, Set<String>> e : rows) {
      rank++;
      String[] parts = e.getKey().split("\t", -1);
      sb.append(rank).append('\t').append(parts[0]).append('\t').append(parts[1]).append('\t')
          .append(e.getValue().size()).append('\t')
          .append(evidence.classify(parts[0], parts[1])).append('\t')
          .append(evidence.explain(parts[0], parts[1])).append('\t')
          .append(joinLimit(surfaceToDisplay.get(e.getKey()), Integer.MAX_VALUE)).append('\n');
    }
    return sb.toString();
  }

  static String formatExcluded(List<ModSurfaceB173Corpus.ExcludedEntry> excluded) {
    StringBuilder sb = new StringBuilder();
    sb.append("display_name\treason\tsha256\tclasses\tsources\n");
    for (ModSurfaceB173Corpus.ExcludedEntry e : excluded) {
      sb.append(e.displayName).append('\t').append(e.reason).append('\t').append(e.sha256)
          .append('\t').append(e.classCount).append('\t')
          .append(joinLimit(e.sourcePaths, Integer.MAX_VALUE)).append('\n');
    }
    return sb.toString();
  }

  private static String joinLimit(Set<String> items, int limit) {
    if (items == null || items.isEmpty()) {
      return "-";
    }
    StringBuilder sb = new StringBuilder();
    int count = 0;
    for (String item : items) {
      if (count >= limit) {
        sb.append(";+").append(items.size() - count);
        break;
      }
      if (sb.length() > 0) {
        sb.append(';');
      }
      sb.append(item);
      count++;
    }
    return sb.toString();
  }
}
