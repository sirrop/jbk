package com.github.jbk.javascript.graaljs;

import com.github.jbk.dom.Element;
import org.graalvm.polyglot.HostAccess;

import java.util.List;

/** DOM Element の JavaScript バインディング。 */
public final class JsElement extends JsNode {

    JsElement(GraalJavaScriptEngine engine, Element element) {
        super(engine, element);
    }

    private Element element() {
        return (Element) node();
    }

    @HostAccess.Export
    public String getTagName() {
        return element().getTagName();
    }

    @HostAccess.Export
    public String getId() {
        String id = element().getId();
        return id == null ? "" : id;
    }

    @HostAccess.Export
    public void setId(String id) {
        element().setId(id);
    }

    @HostAccess.Export
    public String getClassName() {
        String cls = element().getClassName();
        return cls == null ? "" : cls;
    }

    @HostAccess.Export
    public void setClassName(String className) {
        element().setClassName(className);
    }

    @HostAccess.Export
    public String getAttribute(String name) {
        return element().getAttribute(name);
    }

    @HostAccess.Export
    public void setAttribute(String name, String value) {
        element().setAttribute(name, value);
    }

    @HostAccess.Export
    public boolean hasAttribute(String name) {
        return element().hasAttribute(name);
    }

    @HostAccess.Export
    public void removeAttribute(String name) {
        element().removeAttribute(name);
    }

    @HostAccess.Export
    public JsElement querySelector(String selector) {
        Element found = element().querySelector(selector);
        return found == null ? null : (JsElement) engine.wrap(found);
    }

    @HostAccess.Export
    public JsNodeArray querySelectorAll(String selector) {
        engine.checkRealmOpen();
        List<Element> found = element().querySelectorAll(selector);
        return new JsNodeArray(engine, List.copyOf(found));
    }

    @HostAccess.Export
    public void focus() {
        engine.checkRealmOpen();
        element().focus();
    }

    @HostAccess.Export
    public void blur() {
        engine.checkRealmOpen();
        element().blur();
    }
}
