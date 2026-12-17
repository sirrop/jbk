package com.github.jbk.core;

import com.github.jbk.event.EventHandler;
import com.github.jbk.javascript.JavaScriptEngineFactory;
import com.github.jbk.rendering.Canvas;
import com.github.jbk.rendering.Renderer;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Runtime の構成（DI の集約点、仕様書 3.1）。
 *
 * <p>Host は Canvas（必須）と、必要に応じて Renderer /
 * JavaScriptEngineFactory / EventHandler / エラーハンドラを注入する。
 * Runtime 内部のサービス（EventQueue、Scheduler 等）は
 * この構成には現れず、Runtime が自身で生成・管理する。</p>
 */
public final class RuntimeConfiguration {

    private final String name;
    private final Canvas canvas;
    private final Renderer renderer;
    private final JavaScriptEngineFactory javaScriptEngineFactory;
    private final EventHandler eventHandler;
    private final Consumer<Throwable> errorHandler;
    private final com.github.jbk.rendering.TextMeasurer textMeasurer;

    private RuntimeConfiguration(Builder builder) {
        this.name = builder.name;
        this.canvas = Objects.requireNonNull(builder.canvas, "canvas is required");
        this.renderer = builder.renderer != null ? builder.renderer : Renderer.NO_OP;
        this.javaScriptEngineFactory = builder.javaScriptEngineFactory != null
                ? builder.javaScriptEngineFactory
                : JavaScriptEngineFactory.UNAVAILABLE;
        this.eventHandler = builder.eventHandler != null ? builder.eventHandler : event -> {
        };
        this.errorHandler = builder.errorHandler != null ? builder.errorHandler : error -> {
        };
        this.textMeasurer = builder.textMeasurer != null
                ? builder.textMeasurer
                : com.github.jbk.rendering.TextMeasurer.APPROXIMATE;
    }

    public String getName() {
        return name;
    }

    public Canvas getCanvas() {
        return canvas;
    }

    public Renderer getRenderer() {
        return renderer;
    }

    public JavaScriptEngineFactory getJavaScriptEngineFactory() {
        return javaScriptEngineFactory;
    }

    public EventHandler getEventHandler() {
        return eventHandler;
    }

    public Consumer<Throwable> getErrorHandler() {
        return errorHandler;
    }

    /** テキスト計測。Host のフォント環境と一致させること（既定は近似実装）。 */
    public com.github.jbk.rendering.TextMeasurer getTextMeasurer() {
        return textMeasurer;
    }

    public static Builder builder(Canvas canvas) {
        return new Builder(canvas);
    }

    public static final class Builder {
        private String name = "jbk-runtime";
        private final Canvas canvas;
        private Renderer renderer;
        private JavaScriptEngineFactory javaScriptEngineFactory;
        private EventHandler eventHandler;
        private Consumer<Throwable> errorHandler;
        private com.github.jbk.rendering.TextMeasurer textMeasurer;

        private Builder(Canvas canvas) {
            this.canvas = canvas;
        }

        public Builder name(String name) {
            this.name = Objects.requireNonNull(name, "name");
            return this;
        }

        public Builder renderer(Renderer renderer) {
            this.renderer = renderer;
            return this;
        }

        public Builder javaScriptEngineFactory(JavaScriptEngineFactory factory) {
            this.javaScriptEngineFactory = factory;
            return this;
        }

        /** Runtime スレッド上でイベントを受け取るハンドラ。 */
        public Builder eventHandler(EventHandler eventHandler) {
            this.eventHandler = eventHandler;
            return this;
        }

        /** 回復可能なエラーの通知先。致命的エラーは Runtime を FAILED にする。 */
        public Builder errorHandler(Consumer<Throwable> errorHandler) {
            this.errorHandler = errorHandler;
            return this;
        }

        /** テキスト計測の実装（Host のフォント環境に合わせたもの）。 */
        public Builder textMeasurer(com.github.jbk.rendering.TextMeasurer textMeasurer) {
            this.textMeasurer = textMeasurer;
            return this;
        }

        public RuntimeConfiguration build() {
            return new RuntimeConfiguration(this);
        }
    }
}
