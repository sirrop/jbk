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

    // ---- Focus Model（Phase 5 Step 6） ----

    private ElementImpl activeElement;

    @Override
    public Element getActiveElement() {
        if (activeElement != null) {
            return activeElement;
        }
        Element body = getBody();
        return body != null ? body : getDocumentElement();
    }

    /** フォーカス中の要素そのもの（未設定なら null）。Page の配送判定用。 */
    ElementImpl activeElementRaw() {
        return activeElement;
    }

    /**
     * フォーカスを移す。null は「body に戻す（クリア）」を意味する。
     * 遷移時は blur → focusout（旧）→ focus → focusin（新）の順に発火する。
     * relatedTarget は未実装。
     */
    public void setFocus(ElementImpl newFocus) {
        ElementImpl old = activeElement;
        if (old == newFocus) return;
        activeElement = newFocus;
        if (old != null) {
            old.dispatchEvent(new Event("blur", false, false));
            old.dispatchEvent(new Event("focusout", true, false));
        }
        if (newFocus != null) {
            newFocus.dispatchEvent(new Event("focus", false, false));
            newFocus.dispatchEvent(new Event("focusin", true, false));
        }
    }

    /** 要素がフォーカス可能かどうか（tabindex の有無とタグの性質で判定）。 */
    public static boolean isFocusable(Element element) {
        if (element.hasAttribute("tabindex")) {
            return true;
        }
        return switch (element.getTagName().toLowerCase(java.util.Locale.ROOT)) {
            case "a", "area" -> element.hasAttribute("href");
            case "button", "select", "textarea" -> !element.hasAttribute("disabled");
            case "input" -> !element.hasAttribute("disabled")
                    && !"hidden".equals(element.getAttribute("type"));
            default -> false;
        };
    }

    private static int tabIndexValue(Element element) {
        String raw = element.getAttribute("tabindex");
        if (raw == null) return 0;
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** タブ順序の要素一覧（正の tabindex 昇順 → 残りを文書順）。 */
    public List<Element> tabOrder() {
        List<Element> all = new ArrayList<>();
        collectElements(getDocumentElement(), all);
        List<Element> positive = new ArrayList<>();
        List<Element> rest = new ArrayList<>();
        for (Element element : all) {
            if (!isFocusable(element)) continue;
            int value = tabIndexValue(element);
            if (element.hasAttribute("tabindex") && value < 0) continue; // タブ順序には入らない
            (value > 0 ? positive : rest).add(element);
        }
        positive.sort(java.util.Comparator.comparingInt(DocumentImpl::tabIndexValue));
        List<Element> order = new ArrayList<>(positive);
        order.addAll(rest);
        return order;
    }

    private static void collectElements(Node node, List<Element> out) {
        if (node == null) return;
        if (node instanceof Element element) {
            out.add(element);
        }
        NodeList children = node.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            collectElements(children.item(i), out);
        }
    }

    /** タブ順序に従ってフォーカスを移動する。移動先がなければ false。 */
    public boolean moveFocus(boolean forward) {
        List<Element> order = tabOrder();
        if (order.isEmpty()) return false;
        int index = activeElement == null ? -1 : order.indexOf(activeElement);
        Element next;
        if (index < 0) {
            next = forward ? order.get(0) : order.get(order.size() - 1);
        } else {
            next = order.get(Math.floorMod(index + (forward ? 1 : -1), order.size()));
        }
        setFocus((ElementImpl) next);
        return true;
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
