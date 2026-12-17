package com.github.jbk.javascript.graaljs;

import com.github.jbk.dom.Node;
import org.graalvm.polyglot.HostAccess;

import java.util.ArrayList;
import java.util.List;

/**
 * DOM Node の JavaScript バインディング（Phase 4）。
 *
 * <p>Java の DOM 実装を直接公開せず、このラッパーの
 * {@link HostAccess.Export} メンバーだけを公開する（HostAccess.EXPLICIT）。
 * 破棄済み Realm からのアクセスは {@link GraalJavaScriptEngine#checkRealmOpen()}
 * により明示的に失敗する。</p>
 */
public class JsNode {

    final GraalJavaScriptEngine engine;
    final Node node;

    JsNode(GraalJavaScriptEngine engine, Node node) {
        this.engine = engine;
        this.node = node;
    }

    Node node() {
        engine.checkRealmOpen();
        return node;
    }

    /** JS 側ファサードの同一性管理に使う、ノードごとの安定した ID。 */
    @HostAccess.Export
    public long getBindingId() {
        return engine.bindingId(node());
    }

    @HostAccess.Export
    public int getNodeType() {
        return node().getNodeType();
    }

    @HostAccess.Export
    public String getNodeName() {
        return node().getNodeName();
    }

    @HostAccess.Export
    public JsNode getParentNode() {
        Node parent = node().getParentNode();
        return parent == null ? null : engine.wrap(parent);
    }

    @HostAccess.Export
    public JsNodeArray getChildNodes() {
        engine.checkRealmOpen();
        List<Node> children = new ArrayList<>();
        var list = node.getChildNodes();
        for (int i = 0; i < list.getLength(); i++) {
            children.add(list.item(i));
        }
        return new JsNodeArray(engine, children);
    }

    @HostAccess.Export
    public String getTextContent() {
        return node().getTextContent();
    }

    @HostAccess.Export
    public void setTextContent(String text) {
        node().setTextContent(text);
    }

    @HostAccess.Export
    public JsNode appendChild(JsNode child) {
        Node appended = node().appendChild(child.node());
        return engine.wrap(appended);
    }

    @HostAccess.Export
    public JsNode removeChild(JsNode child) {
        Node removed = node().removeChild(child.node());
        return engine.wrap(removed);
    }

    @HostAccess.Export
    public boolean hasChildNodes() {
        return node().hasChildNodes();
    }

    @HostAccess.Export
    public void addEventListener(String type, org.graalvm.polyglot.Value listener, boolean capture) {
        engine.addJsListener(node(), type, listener, capture);
    }

    @HostAccess.Export
    public void removeEventListener(String type, org.graalvm.polyglot.Value listener, boolean capture) {
        engine.removeJsListener(node(), type, listener, capture);
    }

    @HostAccess.Export
    public boolean dispatchEvent(JsEvent event) {
        engine.checkRealmOpen();
        return node().dispatchEvent(event.event());
    }
}
