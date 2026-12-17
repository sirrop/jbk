package com.github.jbk.core;

import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.rendering.DisplayList;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Web ページの内部ライフサイクルを管理するオブジェクト（仕様書 3.3）。
 *
 * <p>このクラス自体は Host に公開しない。Host への公開は
 * {@link PageFacade}（{@link JbkPage} 実装）に限定する。</p>
 *
 * <p>状態変更は原則として Runtime スレッド上で行う。
 * Host スレッドからの呼び出しは Runtime の内部タスクキューへ委譲される。</p>
 */
final class Page {

    private final Runtime runtime;
    private final PageContext context;
    private final AtomicReference<PageState> state = new AtomicReference<>(PageState.CREATED);
    private final JbkPage facade = new PageFacade();

    /** reload 用に最後のロード要求を保持する。 */
    private String lastHtml;
    private URI lastUri;

    Page(Runtime runtime, PageContext context) {
        this.runtime = runtime;
        this.context = context;
    }

    PageContext context() {
        return context;
    }

    JbkPage facade() {
        return facade;
    }

    PageState state() {
        return state.get();
    }

    // ---- ロード処理（Runtime スレッド上で実行される） ----

    private void doLoadHtml(String html) {
        if (!markLoading()) return;
        try {
            ensureJavaScriptEngine();
            context.setSourceHtml(html);
            // Phase 2: HTML を解析して Document を生成する
            context.setDocument(new com.github.jbk.html.parser.HtmlParser().parse(html));
            context.setLocation(null);
            state.set(PageState.READY);
            requestRender();
        } catch (RuntimeException e) {
            state.set(PageState.FAILED);
            runtime.reportError(e);
        }
    }

    private void doLoadUri(URI uri) {
        if (!markLoading()) return;
        try {
            String html = fetch(uri);
            ensureJavaScriptEngine();
            context.setSourceHtml(html);
            context.setDocument(new com.github.jbk.html.parser.HtmlParser().parse(html));
            context.setLocation(uri);
            state.set(PageState.READY);
            requestRender();
        } catch (IOException | RuntimeException e) {
            state.set(PageState.FAILED);
            runtime.reportError(e);
        }
    }

    private boolean markLoading() {
        if (state.get() == PageState.DISPOSED) return false;
        state.set(PageState.LOADING);
        return true;
    }

    private void ensureJavaScriptEngine() {
        if (context.getJavaScriptEngine().isEmpty()) {
            JavaScriptEngine engine = runtime.configuration().getJavaScriptEngineFactory().create();
            engine.initialize(context);
            context.setJavaScriptEngine(engine);
        }
    }

    /**
     * URI からコンテンツを取得する。
     * Phase 1 の最小実装であり、ネットワーク制御（許可リスト等）は
     * セキュリティ設計（仕様書 13）とともに後のフェーズで強化する。
     */
    private String fetch(URI uri) throws IOException {
        URLConnection connection = uri.toURL().openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        if (connection instanceof HttpURLConnection http) {
            http.setRequestProperty("User-Agent", "JavaBrowserKit/0.1");
        }
        try (InputStream in = connection.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void requestRender() {
        // Phase 1 では DisplayList は空（Paint は Phase 3）。
        // ロード完了の通知として Renderer と Canvas.invalidate を呼ぶ。
        runtime.configuration().getRenderer()
                .render(runtime.configuration().getCanvas(), DisplayList.empty());
        runtime.configuration().getCanvas().invalidate();
    }

    private void doDispose() {
        if (!state.compareAndSet(state.get(), PageState.DISPOSED)) return;
        context.getJavaScriptEngine().ifPresent(engine -> {
            try {
                engine.close();
            } catch (RuntimeException e) {
                runtime.reportError(e);
            }
        });
        context.setJavaScriptEngine(null);
        runtime.unregisterPage(this);
    }

    private void checkNotDisposed() {
        if (state.get() == PageState.DISPOSED) {
            throw new IllegalStateException("Page is disposed");
        }
    }

    // ---- Facade ----

    private final class PageFacade implements JbkPage {

        @Override
        public void load(String html) {
            Objects.requireNonNull(html, "html");
            checkNotDisposed();
            lastHtml = html;
            lastUri = null;
            runtime.enqueueTask(() -> doLoadHtml(html));
        }

        @Override
        public void load(URI uri) {
            Objects.requireNonNull(uri, "uri");
            checkNotDisposed();
            lastUri = uri;
            lastHtml = null;
            runtime.enqueueTask(() -> doLoadUri(uri));
        }

        @Override
        public void reload() {
            checkNotDisposed();
            if (lastUri != null) {
                URI uri = lastUri;
                runtime.enqueueTask(() -> doLoadUri(uri));
            } else if (lastHtml != null) {
                String html = lastHtml;
                runtime.enqueueTask(() -> doLoadHtml(html));
            }
        }

        @Override
        public void dispose() {
            runtime.enqueueTask(Page.this::doDispose);
        }

        @Override
        public PageState getState() {
            return state.get();
        }

        @Override
        public java.util.Optional<URI> getLocation() {
            return context.getLocation();
        }

        @Override
        public void resize(int width, int height) {
            if (width < 0 || height < 0) {
                throw new IllegalArgumentException("width/height must be >= 0");
            }
            checkNotDisposed();
            runtime.enqueueTask(() -> {
                context.setSize(width, height);
                runtime.configuration().getCanvas().invalidate();
            });
            runtime.eventQueue().offer(new com.github.jbk.event.Events.ResizeEvent(width, height));
        }
    }
}
