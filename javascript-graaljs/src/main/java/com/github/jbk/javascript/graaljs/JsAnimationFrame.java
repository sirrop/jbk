package com.github.jbk.javascript.graaljs;

import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

/**
 * requestAnimationFrame のホスト実装（Phase 5 Step 7）。
 * スケジューリングは JsHostBridge へ委譲し、コールバックは
 * Runtime スレッドで描画直前に実行される。
 */
public final class JsAnimationFrame {

    private final GraalJavaScriptEngine engine;

    JsAnimationFrame(GraalJavaScriptEngine engine) {
        this.engine = engine;
    }

    @HostAccess.Export
    public long requestAnimationFrame(Value callback) {
        return engine.startAnimationFrame(callback);
    }

    @HostAccess.Export
    public void cancelAnimationFrame(long frameId) {
        engine.stopAnimationFrame(frameId);
    }
}
