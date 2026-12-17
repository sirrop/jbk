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

    /** 許可する URI スキーム（仕様書 13 のセキュリティ方針の初期実装）。 */
    private static final java.util.Set<String> ALLOWED_SCHEMES = java.util.Set.of("http", "https", "file");

    /** レスポンスサイズの上限（バイト）。無制限の読み込みを防ぐ。 */
    static final int MAX_CONTENT_BYTES = 5 * 1024 * 1024;

    /** reload 用に最後のロード要求を保持する。 */
    private volatile String lastHtml;
    private volatile URI lastUri;

    /** ロード世代。新しいロードが始まるたびに増え、古い取得結果を破棄するために使う。 */
    private final java.util.concurrent.atomic.AtomicLong loadGeneration =
            new java.util.concurrent.atomic.AtomicLong();
    private volatile java.util.concurrent.Future<?> pendingFetch;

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
        lastLayoutRoot = null; // 新しいロードでは旧レイアウトへ配送しない
        if (!markLoading()) return;
        loadGeneration.incrementAndGet();
        cancelPendingFetch();
        try {
            resetJavaScriptEngine();
            context.setSourceHtml(html);
            // Phase 2: HTML を解析して Document を生成する
            context.setDocument(new com.github.jbk.html.parser.HtmlParser().parse(html));
            context.setLocation(null);
            executeScripts();
            // READY は「描画まで完了」を意味するよう、描画の後に状態を遷移させる
            requestRender();
            state.set(PageState.READY);
        } catch (RuntimeException e) {
            state.set(PageState.FAILED);
            runtime.reportError(e);
        }
    }

    private void doLoadUri(URI uri) {
        if (!markLoading()) return;
        lastLayoutRoot = null; // ロード開始時点で旧レイアウトへの入力を止める（Issue #15）
        long generation = loadGeneration.incrementAndGet();
        cancelPendingFetch();
        // ネットワーク取得は Runtime スレッドを占有しないよう I/O スレッドで実行し、
        // 結果だけを Runtime スレッドへ戻す。
        pendingFetch = runtime.ioExecutor().submit(() -> {
            try {
                String html = fetch(uri);
                runtime.enqueueTask(() -> applyFetchedHtml(uri, html, generation));
            } catch (IOException | RuntimeException e) {
                try {
                    runtime.enqueueTask(() -> {
                        if (isCurrentLoad(generation)) {
                            state.set(PageState.FAILED);
                            runtime.reportError(e);
                        }
                    });
                } catch (IllegalStateException ignored) {
                    // Runtime 停止中は結果を破棄する
                }
            }
        });
    }

    /** I/O スレッドからの取得結果を Runtime スレッドで反映する。 */
    private void applyFetchedHtml(URI uri, String html, long generation) {
        lastLayoutRoot = null;
        if (!isCurrentLoad(generation)) return; // 古いロード・破棄済みは破棄する
        try {
            resetJavaScriptEngine();
            context.setSourceHtml(html);
            context.setDocument(new com.github.jbk.html.parser.HtmlParser().parse(html));
            context.setLocation(uri);
            executeScripts();
            requestRender();
            state.set(PageState.READY);
        } catch (RuntimeException e) {
            state.set(PageState.FAILED);
            runtime.reportError(e);
        }
    }

    private boolean isCurrentLoad(long generation) {
        return generation == loadGeneration.get() && state.get() != PageState.DISPOSED;
    }

    private void cancelPendingFetch() {
        java.util.concurrent.Future<?> future = pendingFetch;
        if (future != null) {
            future.cancel(true);
            pendingFetch = null;
        }
    }

    private boolean markLoading() {
        if (state.get() == PageState.DISPOSED) return false;
        state.set(PageState.LOADING);
        return true;
    }

    /**
     * Document 内の script 要素を文書順に実行する（Phase 4 MVP）。
     *
     * <p>対象はインラインスクリプトのみ。src 属性のある外部スクリプトの取得、
     * defer / async は未対応（明示的にスキップする）。
     * スクリプトの例外はページのロードを失敗させず、エラーハンドラへ報告して
     * 次のスクリプトへ進む。</p>
     */
    private void executeScripts() {
        var engineOpt = context.getJavaScriptEngine();
        if (engineOpt.isEmpty() || !engineOpt.get().isAvailable()) return;
        if (context.getDocument() == null) return;
        JavaScriptEngine engine = engineOpt.get();
        var scripts = context.getDocument().querySelectorAll("script");
        for (com.github.jbk.dom.Element script : scripts) {
            if (script.hasAttribute("src")) continue; // 外部スクリプトは未対応
            String type = script.getAttribute("type");
            if (type != null && !type.isBlank()
                    && !type.equals("text/javascript") && !type.equals("application/javascript")) {
                continue;
            }
            String source = script.getTextContent();
            if (source == null || source.isBlank()) continue;
            try {
                engine.execute(source);
            } catch (RuntimeException e) {
                runtime.reportError(e);
            }
        }
    }

    /**
     * JavaScript Realm をロード単位で作り直す。
     *
     * <p>Web のセマンティクスではナビゲーションごとに新しい Realm（グローバル環境）が
     * 作られる。エンジンを使い回すと前のページのグローバル変数や、古い Document への
     * 参照が残るため、ロードのたびに既存エンジンを閉じて新しいエンジンを生成する。
     * Page の dispose 時は最後のエンジンが閉じられる。</p>
     */
    private void resetJavaScriptEngine() {
        context.getJavaScriptEngine().ifPresent(engine -> {
            try {
                engine.close();
            } catch (RuntimeException e) {
                runtime.reportError(e);
            }
        });
        context.setJavaScriptEngine(null);
        context.setJsHostBridge(null);
        JavaScriptEngine engine = runtime.configuration().getJavaScriptEngineFactory().create();
        engine.initialize(context);
        context.setJavaScriptEngine(engine);
        // ブリッジはロード世代ごとに作り直し、古い Realm のタイマーを無効化する
        context.setJsHostBridge(new PageJsBridge(loadGeneration.get(), engine));
    }

    /** JsHostBridge の Page 実装（Phase 5）。RuntimeScheduler に裏付けられる。 */
    private final class PageJsBridge implements com.github.jbk.javascript.JsHostBridge {
        private final long generation;
        private final JavaScriptEngine engine;
        private final java.util.Map<Long, TimerState> timers =
                new java.util.concurrent.ConcurrentHashMap<>();
        private final java.util.concurrent.atomic.AtomicLong nextTimerId =
                new java.util.concurrent.atomic.AtomicLong();

        /**
         * タイマーの登録状態。Scheduler へ投入する「前」に台帳へ登録し、
         * ゼロ遅延タスクが即時実行されても登録状態が見えるようにする（Issue #10）。
         */
        private static final class TimerState {
            private volatile com.github.jbk.scheduler.Scheduler.Cancellable cancellable;
            private volatile boolean cancelled;
        }

        PageJsBridge(long generation, JavaScriptEngine engine) {
            this.generation = generation;
            this.engine = engine;
        }

        @Override
        public boolean isCurrentGeneration() {
            return generation == loadGeneration.get()
                    && state.get() != PageState.DISPOSED
                    && context.getJavaScriptEngine().filter(e -> e == engine).isPresent();
        }

        @Override
        public long scheduleTimer(Runnable callback, long delayMs, boolean repeat) {
            long id = nextTimerId.incrementAndGet();
            TimerState timerState = new TimerState();
            timers.put(id, timerState); // 登録状態を先に確立してから Scheduler へ投入する
            scheduleInternal(id, timerState, callback, Math.max(0, delayMs), repeat);
            return id;
        }

        private void scheduleInternal(long id, TimerState timerState, Runnable callback,
                                      long delayMs, boolean repeat) {
            var cancellable = runtime.scheduler().schedule(() -> {
                if (!isCurrentGeneration() || timerState.cancelled) {
                    timers.remove(id, timerState);
                    return;
                }
                if (!repeat) {
                    timers.remove(id, timerState);
                }
                try {
                    callback.run();
                } finally {
                    // JS を実行したタスクの後に描画する（microtask は Graal が
                    // コールバック境界で消化済み）
                    requestRender();
                    if (repeat && !timerState.cancelled && isCurrentGeneration()) {
                        scheduleInternal(id, timerState, callback, delayMs, true);
                    } else if (repeat) {
                        timers.remove(id, timerState);
                    }
                }
            }, java.time.Duration.ofMillis(delayMs));
            timerState.cancellable = cancellable;
            if (timerState.cancelled) {
                cancellable.cancel(); // 投入直前にキャンセルされていた場合
            }
        }

        // ---- requestAnimationFrame（Step 7） ----
        // フレームタスクは 16ms 間隔で Scheduler に投入し、同一フレームの
        // コールバックをまとめて実行してから描画する

        private final java.util.Map<Long, Runnable> frameCallbacks =
                java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>());
        private final java.util.concurrent.atomic.AtomicBoolean frameScheduled =
                new java.util.concurrent.atomic.AtomicBoolean();
        private final java.util.concurrent.atomic.AtomicLong nextFrameId =
                new java.util.concurrent.atomic.AtomicLong();

        @Override
        public long requestAnimationFrame(Runnable callback) {
            long id = nextFrameId.incrementAndGet();
            frameCallbacks.put(id, callback);
            ensureFrameScheduled();
            return id;
        }

        @Override
        public void cancelAnimationFrame(long frameId) {
            frameCallbacks.remove(frameId);
        }

        private void ensureFrameScheduled() {
            if (!frameScheduled.compareAndSet(false, true)) return;
            try {
                runtime.scheduler().schedule(() -> {
                    frameScheduled.set(false);
                    if (!isCurrentGeneration()) {
                        frameCallbacks.clear();
                        return;
                    }
                    java.util.List<Runnable> pending;
                    synchronized (frameCallbacks) {
                        pending = new java.util.ArrayList<>(frameCallbacks.values());
                        frameCallbacks.clear();
                    }
                    for (Runnable callback : pending) {
                        callback.run();
                    }
                    // コールバックの後に描画する（rAF の意味論）
                    Page.this.requestRender();
                }, java.time.Duration.ofMillis(16));
            } catch (RuntimeException e) {
                frameScheduled.set(false);
            }
        }

        @Override
        public void cancelTimer(long timerId) {
            TimerState timerState = timers.remove(timerId);
            if (timerState != null) {
                timerState.cancelled = true;
                var cancellable = timerState.cancellable;
                if (cancellable != null) {
                    cancellable.cancel();
                }
            }
        }

        @Override
        public void requestRender() {
            if (!isCurrentGeneration()) return;
            Page.this.requestRenderCoalesced();
        }

        // ---- Fetch（Step 8） ----
        // ページロードと同じ I/O プール・制約（スキーム、タイムアウト、サイズ上限）を使う

        @Override
        public void fetch(com.github.jbk.javascript.JsHostBridge.FetchRequest request,
                          java.util.function.Consumer<com.github.jbk.javascript.JsHostBridge.FetchResult> completion) {
            String method = request.method() == null ? "GET" : request.method().toUpperCase(java.util.Locale.ROOT);
            if (!method.equals("GET") && !method.equals("HEAD")) {
                completion.accept(com.github.jbk.javascript.JsHostBridge.FetchResult.failure(
                        "Only GET and HEAD are supported (request bodies are not implemented)"));
                return;
            }
            try {
                runtime.ioExecutor().submit(() -> {
                    var result = doFetch(request.url(), method);
                    try {
                        runtime.enqueueTask(() -> {
                            if (isCurrentGeneration()) {
                                completion.accept(result);
                            }
                        });
                    } catch (IllegalStateException ignored) {
                        // Runtime 停止中は破棄する
                    }
                });
            } catch (RuntimeException e) {
                completion.accept(com.github.jbk.javascript.JsHostBridge.FetchResult.failure(
                        "Fetch could not be started: " + e.getMessage()));
            }
        }

        private com.github.jbk.javascript.JsHostBridge.FetchResult doFetch(String url, String method) {
            try {
                java.net.URI uri = java.net.URI.create(url);
                String scheme = uri.getScheme();
                if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase(java.util.Locale.ROOT))) {
                    return com.github.jbk.javascript.JsHostBridge.FetchResult.failure(
                            "Unsupported URL scheme: " + scheme);
                }
                java.net.URLConnection connection = uri.toURL().openConnection();
                connection.setConnectTimeout(10_000);
                connection.setReadTimeout(10_000);
                int status = 200;
                String statusText = "";
                if (connection instanceof java.net.HttpURLConnection http) {
                    http.setRequestMethod(method);
                    http.setRequestProperty("User-Agent", "JavaBrowserKit/0.1");
                    status = http.getResponseCode();
                    statusText = http.getResponseMessage() == null ? "" : http.getResponseMessage();
                }
                java.util.Map<String, String> headers = new java.util.LinkedHashMap<>();
                connection.getHeaderFields().forEach((name, values) -> {
                    if (name != null && values != null && !values.isEmpty()) {
                        headers.put(name, values.get(0));
                    }
                });
                String body = "";
                if (!method.equals("HEAD")) {
                    java.io.InputStream in = null;
                    try {
                        in = connection.getInputStream();
                    } catch (java.io.IOException e) {
                        if (connection instanceof java.net.HttpURLConnection http) {
                            in = http.getErrorStream(); // エラーステータスでも本文は読める
                        }
                        if (in == null) throw e;
                    }
                    java.io.InputStream stream = in;
                    try (stream) {
                        byte[] bytes = stream.readNBytes(MAX_CONTENT_BYTES + 1);
                        if (bytes.length > MAX_CONTENT_BYTES) {
                            return com.github.jbk.javascript.JsHostBridge.FetchResult.failure(
                                    "Content exceeds size limit: " + MAX_CONTENT_BYTES + " bytes");
                        }
                        body = new String(bytes, Page.this.parseCharset(connection.getContentType()));
                    }
                }
                return com.github.jbk.javascript.JsHostBridge.FetchResult.success(
                        status, statusText, headers, body);
            } catch (Exception e) {
                return com.github.jbk.javascript.JsHostBridge.FetchResult.failure(
                        "Fetch failed: " + e.getMessage());
            }
        }
    }

    /**
     * URI からコンテンツを取得する（I/O スレッドで実行される）。
     *
     * <p>セキュリティ方針（仕様書 13 の初期実装）:</p>
     * <ul>
     *   <li>スキームは http / https / file のみ許可する</li>
     *   <li>レスポンスサイズに上限（{@link #MAX_CONTENT_BYTES}）を設ける</li>
     *   <li>文字コードは Content-Type の charset を優先し、既定は UTF-8</li>
     * </ul>
     * 許可リスト等の本格的なネットワーク制御は後のフェーズで強化する。
     */
    private String fetch(URI uri) throws IOException {
        String scheme = uri.getScheme();
        if (scheme == null || !ALLOWED_SCHEMES.contains(scheme.toLowerCase(java.util.Locale.ROOT))) {
            throw new IOException("Unsupported URI scheme: " + scheme);
        }
        URLConnection connection = uri.toURL().openConnection();
        connection.setConnectTimeout(10_000);
        connection.setReadTimeout(10_000);
        if (connection instanceof HttpURLConnection http) {
            http.setRequestProperty("User-Agent", "JavaBrowserKit/0.1");
        }
        java.nio.charset.Charset charset = parseCharset(connection.getContentType());
        try (InputStream in = connection.getInputStream()) {
            byte[] bytes = in.readNBytes(MAX_CONTENT_BYTES + 1);
            if (bytes.length > MAX_CONTENT_BYTES) {
                throw new IOException("Content exceeds size limit: " + MAX_CONTENT_BYTES + " bytes");
            }
            return new String(bytes, charset);
        }
    }

    private java.nio.charset.Charset parseCharset(String contentType) {
        if (contentType != null) {
            for (String part : contentType.split(";")) {
                String trimmed = part.trim();
                if (trimmed.toLowerCase(java.util.Locale.ROOT).startsWith("charset=")) {
                    String name = trimmed.substring("charset=".length()).replace("\"", "").trim();
                    try {
                        return java.nio.charset.Charset.forName(name);
                    } catch (RuntimeException ignored) {
                        // 不正な charset 指定は UTF-8 にフォールバックする
                    }
                }
            }
        }
        return StandardCharsets.UTF_8;
    }

    /** 直近のレイアウト結果（Step 5 のヒットテスト用）。ロード開始と dispose でクリアする。 */
    private com.github.jbk.css.layout.LayoutBox lastLayoutRoot;

    private void requestRender() {
        // Phase 3: Style → Layout → Paint のパイプラインを実行し、
        // DisplayList を Host の Renderer へ渡す。
        DisplayList displayList = DisplayList.empty();
        try {
            if (context.getDocument() instanceof com.github.jbk.dom.DocumentImpl document) {
                var styles = new com.github.jbk.css.cascade.StyleEngine().compute(document);
                double width = context.getWidth() > 0 ? context.getWidth() : 800;
                double height = context.getHeight() > 0 ? context.getHeight() : 600;
                var layout = com.github.jbk.css.layout.BlockLayout.layout(
                        document, styles, width, height,
                        runtime.configuration().getTextMeasurer());
                lastLayoutRoot = layout;
                displayList = com.github.jbk.rendering.Painter.paint(layout);
            }
        } catch (RuntimeException e) {
            // 描画パイプラインの失敗はページのロード自体を失敗させない
            runtime.reportError(e);
        }
        runtime.configuration().getRenderer()
                .render(runtime.configuration().getCanvas(), displayList);
        runtime.configuration().getCanvas().invalidate();
    }

    /**
     * Host 入力イベントを DOM イベントへ変換して dispatch する（Phase 5 Step 5）。
     * Runtime スレッドから呼ばれる。変換表は docs/PHASE5-DESIGN.md と
     * Step 5 設計案に従う。フォーカス管理・既定動作は未実装。
     */
    void handleHostEvent(com.github.jbk.event.Event event) {
        if (state.get() == PageState.DISPOSED) return;
        if (event instanceof com.github.jbk.event.Events.ResizeEvent resize) {
            // サイズ変更はロード中でも適用してよい（旧 DOM へは配送しない）
            context.setSize(resize.width(), resize.height());
            requestRender();
            return;
        }
        // 入力の dispatch は READY のときだけ（ロード中の旧 Document へ届けない、Issue #15）
        if (state.get() != PageState.READY) return;
        if (event instanceof com.github.jbk.event.Events.MouseEvent mouse) {
            String domType = switch (mouse.type()) {
                case "mouse-down" -> "mousedown";
                case "mouse-up" -> "mouseup";
                case "mouse-click" -> "click";
                case "mouse-move" -> "mousemove";
                default -> null;
            };
            if (domType == null) return;
            com.github.jbk.dom.EventTarget target = hitTarget(mouse.x(), mouse.y());
            if (target == null) return;
            // Step 6: mousedown / click でフォーカスを更新する
            if ((domType.equals("mousedown") || domType.equals("click"))
                    && context.getDocument() instanceof com.github.jbk.dom.DocumentImpl docImpl) {
                if (target instanceof com.github.jbk.dom.Element element
                        && com.github.jbk.dom.DocumentImpl.isFocusable(element)) {
                    docImpl.setFocus((com.github.jbk.dom.ElementImpl) element);
                } else {
                    docImpl.setFocus(null); // フォーカス不可なら body に戻す
                }
            }
            target.dispatchEvent(new com.github.jbk.dom.MouseEvent(
                    domType, true, true, mouse.x(), mouse.y(), mouse.button()));
            requestRenderCoalesced();
        } else if (event instanceof com.github.jbk.event.Events.KeyboardEvent keyboard) {
            String domType = switch (keyboard.type()) {
                case "key-down" -> "keydown";
                case "key-up" -> "keyup";
                case "key-press" -> "keypress";
                default -> null;
            };
            if (domType == null) return;
            var document = context.getDocument();
            if (document == null) return;
            // Step 6: 配送先は activeElement（フォーカス中要素、なければ body）
            var domEvent = new com.github.jbk.dom.KeyboardEvent(
                    domType, true, true, keyboard.key(),
                    keyboard.ctrl(), keyboard.alt(), keyboard.shift(), keyboard.meta());
            boolean notPrevented = document.getActiveElement().dispatchEvent(domEvent);
            // Tab の既定動作: preventDefault されなければフォーカスを移動する
            if (notPrevented && domType.equals("keydown") && "Tab".equals(keyboard.key())
                    && document instanceof com.github.jbk.dom.DocumentImpl docImpl) {
                docImpl.moveFocus(!keyboard.shift());
            }
            requestRenderCoalesced();
        }
    }

    private final java.util.concurrent.atomic.AtomicBoolean coalescedRenderScheduled =
            new java.util.concurrent.atomic.AtomicBoolean();

    /**
     * 描画要求の集約（Issue #18）。16ms のフレーム間隔で Scheduler に投入し、
     * 高頻度イベント（mousemove 等）のバーストを 1 回の描画にまとめる。
     * ロード経路の requestRender()（即時実行）は READY 意味論のため変更しない。
     * DOM 変更の Dirty Flag による描画省略は未実装（Invalidation 接続待ち）。
     */
    void requestRenderCoalesced() {
        if (!coalescedRenderScheduled.compareAndSet(false, true)) return;
        try {
            runtime.scheduler().schedule(() -> {
                coalescedRenderScheduled.set(false);
                if (state.get() != PageState.DISPOSED) {
                    requestRender();
                }
            }, java.time.Duration.ofMillis(16));
        } catch (RuntimeException e) {
            coalescedRenderScheduled.set(false);
        }
    }

    /** 座標からイベント対象を決める。外れた場合は body、それもなければ Document。 */
    private com.github.jbk.dom.EventTarget hitTarget(int x, int y) {
        var document = context.getDocument();
        if (document == null) return null;
        var hit = hitTest(lastLayoutRoot, x, y);
        if (hit != null && hit.getElement() != null) {
            return hit.getElement();
        }
        var body = document.querySelector("body");
        return body != null ? body : document;
    }

    /**
     * 最も深いボックスを対象とするヒットテスト。子は描画順の逆に走査し、
     * visibility: hidden のサブツリーは除外する。
     */
    private com.github.jbk.css.layout.LayoutBox hitTest(
            com.github.jbk.css.layout.LayoutBox box, double x, double y) {
        if (box == null) return null;
        if (box.getStyle() != null && "hidden".equals(box.getStyle().get("visibility"))) {
            return null;
        }
        var children = box.getChildren();
        for (int i = children.size() - 1; i >= 0; i--) {
            var hit = hitTest(children.get(i), x, y);
            if (hit != null) return hit;
        }
        boolean inside = x >= box.getX() && x < box.getX() + box.getWidth()
                && y >= box.getY() && y < box.getY() + box.getHeight();
        return inside ? box : null;
    }

    private void doDispose() {
        if (!state.compareAndSet(state.get(), PageState.DISPOSED)) return;
        lastLayoutRoot = null;
        loadGeneration.incrementAndGet();
        cancelPendingFetch();
        context.getJavaScriptEngine().ifPresent(engine -> {
            try {
                engine.close();
            } catch (RuntimeException e) {
                runtime.reportError(e);
            }
        });
        context.setJavaScriptEngine(null);
        context.setJsHostBridge(null);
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
                // ビューポートが変わったら Style / Layout / Paint を再実行する
                context.setSize(width, height);
                requestRender();
            });
            runtime.eventQueue().offer(new com.github.jbk.event.Events.ResizeEvent(width, height));
        }
    }
}
