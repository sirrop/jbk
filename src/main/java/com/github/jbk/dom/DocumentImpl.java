package com.github.jbk.dom;

import com.github.jbk.css.selector.Selector;

import java.util.ArrayList;
import java.util.List;

/** Document の実装（Phase 2）。HTML Parser が生成する。 */
public final class DocumentImpl extends NodeImpl implements Document {

    public DocumentImpl() {
        super(null);
        setOwnerDocument(this);
    }

    @Override
    public short getNodeType() {
        return DOCUMENT_NODE;
    }

    @Override
    public String getNodeName() {
        return "#document";
    }

    @Override
    public String getNodeValue() {
        return null;
    }

    @Override
    public Element getDocumentElement() {
        for (Node child : childList()) {
            if (child instanceof Element element) return element;
        }
        return null;
    }

    /** DOCTYPE。なければ null。 */
    public DocumentType getDoctype() {
        for (Node child : childList()) {
            if (child instanceof DocumentType doctype) return doctype;
        }
        return null;
    }

    public Element getHead() {
        Element root = getDocumentElement();
        return root == null ? null : firstChildElement(root, "head");
    }

    public Element getBody() {
        Element root = getDocumentElement();
        return root == null ? null : firstChildElement(root, "body");
    }

    private static Element firstChildElement(Element parent, String localName) {
        for (Element child : parent.getChildren()) {
            if (child instanceof ElementImpl impl && impl.getLocalName().equals(localName)) {
                return child;
            }
        }
        return null;
    }

    @Override
    public Element createElement(String tagName) {
        if (tagName == null || tagName.isBlank()) {
            throw new IllegalArgumentException("tagName must not be blank");
        }
        return new ElementImpl(this, tagName);
    }

    @Override
    public Text createTextNode(String data) {
        return new TextImpl(this, data);
    }

    @Override
    public Comment createComment(String data) {
        return new CommentImpl(this, data);
    }

    @Override
    public DocumentFragment createDocumentFragment() {
        return new DocumentFragmentImpl(this);
    }

    /** パーサー専用: DocumentType を生成する。 */
    public DocumentType createDocumentType(String name, String publicId, String systemId) {
        return new DocumentTypeImpl(this, name, publicId, systemId);
    }

    @Override
    public Element getElementById(String id) {
        if (id == null || id.isEmpty()) return null;
        return findById(this, id);
    }

    private static Element findById(Node node, String id) {
        if (node instanceof ElementImpl element && id.equals(element.getAttribute("id"))) {
            return element;
        }
        if (node instanceof NodeImpl impl) {
            for (Node child : impl.childList()) {
                Element found = findById(child, id);
                if (found != null) return found;
            }
        }
        return null;
    }

    @Override
    public NodeList getElementsByTagName(String tagName) {
        List<Node> matches = new ArrayList<>();
        collectByTagName(this, tagName.toLowerCase(java.util.Locale.ROOT), matches);
        return new NodeList() {
            @Override
            public Node item(int index) {
                return index >= 0 && index < matches.size() ? matches.get(index) : null;
            }

            @Override
            public int getLength() {
                return matches.size();
            }
        };
    }

    private static void collectByTagName(Node node, String localName, List<Node> out) {
        if (node instanceof ElementImpl element
                && ("*".equals(localName) || element.getLocalName().equals(localName))) {
            out.add(element);
        }
        if (node instanceof NodeImpl impl) {
            for (Node child : impl.childList()) {
                collectByTagName(child, localName, out);
            }
        }
    }

    @Override
    public Element querySelector(String selectors) {
        List<Element> all = querySelectorAll(selectors);
        return all.isEmpty() ? null : all.get(0);
    }

    @Override
    public List<Element> querySelectorAll(String selectors) {
        Selector selector = Selector.parse(selectors);
        List<Element> result = new ArrayList<>();
        ElementImpl.collectMatches(this, selector, result, false);
        return result;
    }
}
