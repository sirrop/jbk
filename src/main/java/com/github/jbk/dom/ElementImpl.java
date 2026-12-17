package com.github.jbk.dom;

import com.github.jbk.css.selector.Selector;
import com.github.jbk.html.parser.HtmlParser;
import com.github.jbk.html.parser.HtmlSerializer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Element の実装（Phase 2）。属性は挿入順を保持する。 */
public final class ElementImpl extends NodeImpl implements Element {

    @Override
    public void focus() {
        DocumentImpl document = getOwnerDocument();
        if (document != null && DocumentImpl.isFocusable(this)) {
            document.setFocus(this);
        }
    }

    @Override
    public void blur() {
        DocumentImpl document = getOwnerDocument();
        if (document != null && document.activeElementRaw() == this) {
            document.setFocus(null);
        }
    }

    private final String localName;
    private final Map<String, String> attributes = new LinkedHashMap<>();

    ElementImpl(DocumentImpl ownerDocument, String tagName) {
        super(ownerDocument);
        this.localName = tagName.toLowerCase(java.util.Locale.ROOT);
    }

    /** ローカル名（小文字）。Selector やパーサーが使う。 */
    public String getLocalName() {
        return localName;
    }

    @Override
    public short getNodeType() {
        return ELEMENT_NODE;
    }

    @Override
    public String getNodeName() {
        return getTagName();
    }

    @Override
    public String getNodeValue() {
        return null;
    }

    @Override
    public String getTagName() {
        // HTML 要素の tagName は大文字（DOM 標準）
        return localName.toUpperCase(java.util.Locale.ROOT);
    }

    // ---- 属性 ----

    @Override
    public String getAttribute(String name) {
        return attributes.get(name.toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void setAttribute(String name, String value) {
        attributes.put(name.toLowerCase(java.util.Locale.ROOT), value == null ? "" : value);
        onMutation();
    }

    @Override
    public void removeAttribute(String name) {
        attributes.remove(name.toLowerCase(java.util.Locale.ROOT));
        onMutation();
    }

    @Override
    public boolean hasAttribute(String name) {
        return attributes.containsKey(name.toLowerCase(java.util.Locale.ROOT));
    }

    /** 属性の読み取り専用ビュー（パーサー・シリアライザ用）。 */
    public Map<String, String> attributes() {
        return java.util.Collections.unmodifiableMap(attributes);
    }

    @Override
    public String getId() {
        String id = getAttribute("id");
        return id == null ? "" : id;
    }

    @Override
    public void setId(String id) {
        setAttribute("id", id);
    }

    @Override
    public String getClassName() {
        String cls = getAttribute("class");
        return cls == null ? "" : cls;
    }

    @Override
    public void setClassName(String className) {
        setAttribute("class", className);
    }

    /** class 属性を空白で分割した集合。Selector マッチ用。 */
    public boolean hasClass(String className) {
        String cls = getAttribute("class");
        if (cls == null || cls.isBlank()) return false;
        for (String part : cls.trim().split("\\s+")) {
            if (part.equals(className)) return true;
        }
        return false;
    }

    // ---- 走査 ----

    @Override
    public List<Element> getChildren() {
        List<Element> result = new ArrayList<>();
        for (Node child : childList()) {
            if (child instanceof Element element) result.add(element);
        }
        return result;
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
        collectMatches(this, selector, result, false);
        return result;
    }

    static void collectMatches(Node root, Selector selector, List<Element> out, boolean includeRoot) {
        if (root instanceof ElementImpl element) {
            if (includeRoot && selector.matches(element)) {
                out.add(element);
            }
            for (Node child : element.childList()) {
                collectMatches(child, selector, out, true);
            }
        } else if (root instanceof NodeImpl impl) {
            for (Node child : impl.childList()) {
                collectMatches(child, selector, out, true);
            }
        }
    }

    // ---- innerHTML ----

    @Override
    public String getInnerHTML() {
        return HtmlSerializer.serializeChildren(this);
    }

    @Override
    public void setInnerHTML(String html) {
        for (Node child : new ArrayList<>(childList())) {
            removeChild(child);
        }
        if (html != null && !html.isEmpty()) {
            new HtmlParser().parseFragment(html, this);
        }
        onMutation();
    }
}
