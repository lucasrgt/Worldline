package net.minecraft.src;

import java.lang.reflect.Proxy;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.w3c.dom.DOMImplementation;
import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.EntityResolver;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;

/** An XML reader whose list of elements holds one node that is a text, for {@link ClientstepPartWeb}. */
public final class ClientstepPartXml extends DocumentBuilderFactory {
  @Override public void setAttribute(String name, Object value) {}
  @Override public Object getAttribute(String name) { return null; }
  @Override public void setFeature(String name, boolean value) {}
  @Override public boolean getFeature(String name) { return false; }

  @Override
  public DocumentBuilder newDocumentBuilder() {
    return new DocumentBuilder() {
      @Override public Document parse(InputSource source) { return document(); }
      @Override public boolean isNamespaceAware() { return false; }
      @Override public boolean isValidating() { return false; }
      @Override public void setEntityResolver(EntityResolver resolver) {}
      @Override public void setErrorHandler(ErrorHandler handler) {}
      @Override public Document newDocument() { return document(); }
      @Override public DOMImplementation getDOMImplementation() { return null; }
    };
  }

  private static Document document() {
    Node text = answer(Node.class, "getNodeType", Node.TEXT_NODE);
    NodeList list = new NodeList() {
      @Override public Node item(int index) { return text; }
      @Override public int getLength() { return 1; }
    };
    return answer(Document.class, "getElementsByTagName", list);
  }

  private static <T> T answer(Class<T> type, String method, Object value) {
    return type.cast(Proxy.newProxyInstance(ClientstepPartXml.class.getClassLoader(), new Class<?>[] {type},
        (proxy, called, arguments) -> called.getName().equals(method) ? value : null));
  }
}
