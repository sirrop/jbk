package com.github.jbk.javascript.graaljs;

import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

/**
 * setTimeout / setInterval のホスト実装（Phase 5）。
 * 実スケジューリングは JsHostBridge（RuntimeScheduler）へ委譲し、
 * コールバックは必ず Runtime スレッドで実行される。
 */
public final class JsTimers {

    private final GraalJavaScriptEngine engine;

    JsTimers(GraalJavaScriptEngine engine) {
        this.engine = engine;
    }

    @HostAccess.Export
    public long setTimeout(Value callback, double delayMs) {
        return engine.startTimer(callback, delayMs, false);
    }

    @HostAccess.Export
    public long setInterval(Value callback, double delayMs) {
        return engine.startTimer(callback, delayMs, true);
    }

    @HostAccess.Export
    public void clearTimeout(long timerId) {
        engine.stopTimer(timerId);
    }

    @HostAccess.Export
    public void clearInterval(long timerId) {
        engine.stopTimer(timerId);
    }
}
