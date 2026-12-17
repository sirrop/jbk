package com.github.jbk.javascript.graaljs;

import com.github.jbk.core.PageContext;
import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import org.graalvm.polyglot.HostAccess;

import java.util.List;

/**
 * DOM Document の JavaScript バインディング。
 *
 * <p>Document はロードごとに差し替わるため、固定の Document ではなく
 * PageContext を保持し、呼び出しのたびに現在の Document を解決する。
 * これにより Realm（エンジン）を Page の生存期間に紐づけながら、
 * 再ロード後の Document にも追随できる。</p>
 */
public final class JsDocument {

    private final GraalJavaScriptEngine engine;
    private final PageContext context;

    JsDocument(GraalJavaScriptEngine engine, PageContext context) {
        this.engine = engine;
        this.context = context;
    }

    private Document document() {
        engine.checkRealmOpen();
        Document document = context.getDocument();
        if (document == null) {
            throw new IllegalStateException("Document is not loaded yet");
        }
        return document;
    }

    @HostAccess.Export
    public JsElement createElement(String tagName) {
        return (JsElement) engine.wrap(document().createElement(tagName));
    }

    @HostAccess.Export
    public JsNode createTextNode(String text) {
        return engine.wrap(document().createTextNode(text));
    }

    @HostAccess.Export
    public JsElement getDocumentElement() {
        Element root = document().getDocumentElement();
        return root == null ? null : (JsElement) engine.wrap(root);
    }

    @HostAccess.Export
    public JsElement getBody() {
        // Document インターフェースには getBody がないためセレクタで解決する
        Element body = document().querySelector("body");
        return body == null ? null : (JsElement) engine.wrap(body);
    }

    @HostAccess.Export
    public JsElement getElementById(String id) {
        Element found = document().getElementById(id);
        return found == null ? null : (JsElement) engine.wrap(found);
    }

    @HostAccess.Export
    public JsElement querySelector(String selector) {
        Element found = document().querySelector(selector);
        return found == null ? null : (JsElement) engine.wrap(found);
    }

    @HostAccess.Export
    public JsNodeArray querySelectorAll(String selector) {
        List<Element> found = document().querySelectorAll(selector);
        return new JsNodeArray(engine, List.copyOf(found));
    }

    @HostAccess.Export
    public JsNode getActiveElement() {
        Element active = document().getActiveElement();
        return active == null ? null : engine.wrap(active);
    }

    @HostAccess.Export
    public void addEventListener(String type, org.graalvm.polyglot.Value listener, boolean capture) {
        engine.addJsListener(document(), type, listener, capture);
    }

    @HostAccess.Export
    public void removeEventListener(String type, org.graalvm.polyglot.Value listener, boolean capture) {
        engine.removeJsListener(document(), type, listener, capture);
    }

    @HostAccess.Export
    public boolean dispatchEvent(JsEvent event) {
        engine.checkRealmOpen();
        return document().dispatchEvent(event.event());
    }
}
