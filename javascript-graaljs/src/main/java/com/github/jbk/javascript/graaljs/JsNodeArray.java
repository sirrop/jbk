package com.github.jbk.javascript.graaljs;

import com.github.jbk.dom.Node;
import org.graalvm.polyglot.proxy.ProxyArray;

import java.util.List;

/** Node のスナップショットを JavaScript 配列として見せるための Proxy。 */
public final class JsNodeArray implements ProxyArray {

    private final GraalJavaScriptEngine engine;
    private final List<Node> nodes;

    JsNodeArray(GraalJavaScriptEngine engine, List<Node> nodes) {
        this.engine = engine;
        this.nodes = List.copyOf(nodes);
    }

    @Override
    public long getSize() {
        return nodes.size();
    }

    @Override
    public Object get(long index) {
        engine.checkRealmOpen();
        if (index < 0 || index >= nodes.size()) {
            throw new ArrayIndexOutOfBoundsException("index " + index + " size " + nodes.size());
        }
        return engine.wrap(nodes.get((int) index));
    }

    @Override
    public void set(long index, org.graalvm.polyglot.Value value) {
        // スナップショットは読み取り専用
        throw new UnsupportedOperationException("Node list snapshot is read-only");
    }
}
