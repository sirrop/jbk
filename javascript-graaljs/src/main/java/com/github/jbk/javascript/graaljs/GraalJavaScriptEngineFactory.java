package com.github.jbk.javascript.graaljs;

import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.javascript.JavaScriptEngineFactory;

import java.util.function.Consumer;

/**
 * GraalJS アダプタのファクトリ（Phase 4）。
 *
 * <p>使い方:</p>
 * <pre>{@code
 * RuntimeConfiguration.builder(canvas)
 *     .javaScriptEngineFactory(new GraalJavaScriptEngineFactory())
 *     .build();
 * }</pre>
 *
 * <p>console 出力は既定では破棄される。受け取りたい場合は
 * {@link #GraalJavaScriptEngineFactory(Consumer)} でリスナーを渡す。</p>
 */
public final class GraalJavaScriptEngineFactory implements JavaScriptEngineFactory {

    private final Consumer<String> consoleListener;

    public GraalJavaScriptEngineFactory() {
        this(message -> { });
    }

    public GraalJavaScriptEngineFactory(Consumer<String> consoleListener) {
        this.consoleListener = consoleListener != null ? consoleListener : message -> { };
    }

    @Override
    public JavaScriptEngine create() {
        return new GraalJavaScriptEngine(consoleListener);
    }
}
