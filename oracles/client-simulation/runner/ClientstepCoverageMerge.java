import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.Attr;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Combines per-method JaCoCo counters from headless and real-window reports for classes whose
 * class-loader instrumentation differs between modes (for example {@code ClientstepAwtRewriter} vs
 * {@code -Dclientstep.window=1}), keeping JaCoCo totals exact when class IDs diverge.
 */
final class ClientstepCoverageMerge {
  private static final List<String> ATTRS = List.of(
      "name", "desc", "line", "sourcefilename", "type", "missed", "covered",
      "id", "start", "dump", "nr", "mi", "ci", "mb", "cb");
  private static final String[] METHOD_TYPES = {
      "INSTRUCTION", "BRANCH", "LINE", "COMPLEXITY", "METHOD"};

  private ClientstepCoverageMerge() {
  }

  /** Returns internal class names present in both dump trees with differing bytes. */
  static Set<String> differingClasses(Path headlessDir, Path windowDir) throws IOException {
    Set<String> out = new TreeSet<String>();
    if (!Files.isDirectory(headlessDir) || !Files.isDirectory(windowDir)) {
      return out;
    }
    for (Path file : SafeTreeDelete.paths(headlessDir)) {
      if (!Files.isRegularFile(file) || !file.toString().endsWith(".class")) {
        continue;
      }
      Path rel = headlessDir.relativize(file);
      Path other = windowDir.resolve(rel);
      if (Files.isRegularFile(other) && Files.mismatch(file, other) != -1L) {
        String name = rel.toString().replace('\\', '/');
        out.add(name.substring(0, name.length() - 6));
      }
    }
    return out;
  }

  /** Updates {@code mergedXml} per-method for {@code differing} using {@code headlessXml} and {@code windowXml}. */
  static void mergeXml(Path dir, String xmlName, Set<String> differing) throws Exception {
    Path mergedPath = dir.resolve(xmlName);
    Path headlessPath = dir.resolve("report.xml");
    Path windowPath = dir.resolve("window-report.xml");
    if (differing.isEmpty() || !Files.isRegularFile(mergedPath)
        || !Files.isRegularFile(headlessPath) || !Files.isRegularFile(windowPath)) {
      return;
    }
    Document merged = parse(mergedPath);
    Map<String, Element> headless = indexClasses(parse(headlessPath));
    Map<String, Element> window = indexClasses(parse(windowPath));
    Map<String, Long> reportDelta = new HashMap<String, Long>();
    NodeList pkgs = merged.getDocumentElement().getChildNodes();
    for (int i = 0; i < pkgs.getLength(); i++) {
      Node pkgNode = pkgs.item(i);
      if (!(pkgNode instanceof Element) || !"package".equals(((Element) pkgNode).getTagName())) {
        continue;
      }
      Element pkg = (Element) pkgNode;
      Map<String, Long> pkgDelta = new HashMap<String, Long>();
      NodeList children = pkg.getChildNodes();
      for (int j = 0; j < children.getLength(); j++) {
        Node child = children.item(j);
        if (!(child instanceof Element) || !"class".equals(((Element) child).getTagName())) {
          continue;
        }
        Element cls = (Element) child;
        String name = cls.getAttribute("name");
        if (differing.contains(name)) {
          mergeClass(cls, headless.get(name), window.get(name), pkgDelta);
        }
      }
      applyDeltas(pkg, pkgDelta);
      addAll(reportDelta, pkgDelta);
    }
    applyDeltas(merged.getDocumentElement(), reportDelta);
    Files.writeString(mergedPath, serialize(merged), StandardCharsets.UTF_8);
  }

  private static void mergeClass(Element cls, Element headlessCls, Element windowCls,
      Map<String, Long> pkgDelta) {
    Map<String, Element> hMethods = indexMethods(headlessCls);
    Map<String, Element> wMethods = indexMethods(windowCls);
    Map<String, Long> clsDelta = new HashMap<String, Long>();
    boolean anyCovered = false;
    NodeList children = cls.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (!(child instanceof Element) || !"method".equals(((Element) child).getTagName())) {
        continue;
      }
      Element method = (Element) child;
      String sig = method.getAttribute("name") + method.getAttribute("desc");
      Element hm = hMethods.get(sig);
      Element wm = wMethods.get(sig);
      for (String type : METHOD_TYPES) {
        Element c = counter(method, type);
        if (c == null) {
          continue;
        }
        long curCov = Long.parseLong(c.getAttribute("covered"));
        long curMis = Long.parseLong(c.getAttribute("missed"));
        long total = curCov + curMis;
        long targetCov = Math.min(total, Math.max(covered(hm, type), covered(wm, type)));
        if (targetCov > curCov) {
          c.setAttribute("covered", Long.toString(targetCov));
          c.setAttribute("missed", Long.toString(total - targetCov));
          addDelta(clsDelta, type, targetCov - curCov);
        }
        if ("METHOD".equals(type) && Math.max(curCov, targetCov) > 0) {
          anyCovered = true;
        }
      }
    }
    Element classCounter = counter(cls, "CLASS");
    if (anyCovered && classCounter != null && "0".equals(classCounter.getAttribute("covered"))) {
      classCounter.setAttribute("covered", "1");
      classCounter.setAttribute("missed", "0");
      addDelta(clsDelta, "CLASS", 1L);
    }
    applyDeltas(cls, clsDelta);
    addAll(pkgDelta, clsDelta);
  }

  private static void applyDeltas(Element parent, Map<String, Long> deltas) {
    if (deltas.isEmpty()) {
      return;
    }
    for (Map.Entry<String, Long> entry : deltas.entrySet()) {
      Element c = counter(parent, entry.getKey());
      if (c == null || entry.getValue() == 0L) {
        continue;
      }
      long cov = Long.parseLong(c.getAttribute("covered"));
      long mis = Long.parseLong(c.getAttribute("missed"));
      long delta = Math.min(mis, entry.getValue());
      c.setAttribute("covered", Long.toString(cov + delta));
      c.setAttribute("missed", Long.toString(mis - delta));
    }
  }

  private static Document parse(Path path) throws Exception {
    DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
    dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
    dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    return dbf.newDocumentBuilder().parse(path.toFile());
  }

  private static Map<String, Element> indexClasses(Document doc) {
    Map<String, Element> out = new HashMap<String, Element>();
    NodeList list = doc.getElementsByTagName("class");
    for (int i = 0; i < list.getLength(); i++) {
      Element el = (Element) list.item(i);
      out.put(el.getAttribute("name"), el);
    }
    return out;
  }

  private static Map<String, Element> indexMethods(Element cls) {
    Map<String, Element> out = new HashMap<String, Element>();
    if (cls == null) {
      return out;
    }
    NodeList children = cls.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (child instanceof Element && "method".equals(((Element) child).getTagName())) {
        Element m = (Element) child;
        out.put(m.getAttribute("name") + m.getAttribute("desc"), m);
      }
    }
    return out;
  }

  private static Element counter(Element parent, String type) {
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      Node child = children.item(i);
      if (child instanceof Element && "counter".equals(((Element) child).getTagName())) {
        Element c = (Element) child;
        if (type.equals(c.getAttribute("type"))) {
          return c;
        }
      }
    }
    return null;
  }

  private static long covered(Element parent, String type) {
    if (parent == null) {
      return 0L;
    }
    Element c = counter(parent, type);
    return c == null ? 0L : Long.parseLong(c.getAttribute("covered"));
  }

  private static void addDelta(Map<String, Long> map, String key, long delta) {
    if (delta != 0L) {
      map.put(key, map.getOrDefault(key, 0L) + delta);
    }
  }

  private static void addAll(Map<String, Long> dst, Map<String, Long> src) {
    for (Map.Entry<String, Long> entry : src.entrySet()) {
      addDelta(dst, entry.getKey(), entry.getValue());
    }
  }

  private static String serialize(Document doc) {
    StringBuilder sb = new StringBuilder(
        "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
    if (doc.getDoctype() != null) {
      sb.append("<!DOCTYPE report PUBLIC \"").append(doc.getDoctype().getPublicId())
          .append("\" \"").append(doc.getDoctype().getSystemId()).append("\">");
    }
    writeElement(doc.getDocumentElement(), sb);
    return sb.toString();
  }

  private static void writeElement(Element el, StringBuilder sb) {
    sb.append('<').append(el.getTagName());
    NamedNodeMap attrs = el.getAttributes();
    for (String preferred : ATTRS) {
      Node a = attrs.getNamedItem(preferred);
      if (a != null) {
        writeAttr(a, sb);
      }
    }
    TreeSet<String> extra = new TreeSet<String>();
    for (int i = 0; i < attrs.getLength(); i++) {
      Attr a = (Attr) attrs.item(i);
      if (!ATTRS.contains(a.getName())) {
        extra.add(a.getName());
      }
    }
    for (String name : extra) {
      writeAttr(attrs.getNamedItem(name), sb);
    }
    NodeList children = el.getChildNodes();
    boolean hasChild = false;
    for (int i = 0; i < children.getLength(); i++) {
      if (children.item(i) instanceof Element) {
        if (!hasChild) {
          sb.append('>');
          hasChild = true;
        }
        writeElement((Element) children.item(i), sb);
      }
    }
    if (hasChild) {
      sb.append("</").append(el.getTagName()).append('>');
    } else {
      sb.append("/>");
    }
  }

  private static void writeAttr(Node attr, StringBuilder sb) {
    sb.append(' ').append(attr.getNodeName()).append("=\"")
        .append(attr.getNodeValue().replace("&", "&amp;")
            .replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"))
        .append('"');
  }
}
