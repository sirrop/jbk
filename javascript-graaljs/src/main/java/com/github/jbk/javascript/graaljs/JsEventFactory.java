package com.github.jbk.javascript.graaljs;

import com.github.jbk.dom.Event;
import org.graalvm.polyglot.HostAccess;

/** JS の Event コンストラクタのホスト側ファクトリ（Phase 5）。 */
public final class JsEventFactory {

    private final GraalJavaScriptEngine engine;

    JsEventFactory(GraalJavaScriptEngine engine) {
        this.engine = engine;
    }

    @HostAccess.Export
    public JsEvent create(String type, boolean bubbles, boolean cancelable) {
        engine.checkRealmOpen();
        return new JsEvent(engine, new Event(type, bubbles, cancelable));
    }
}
