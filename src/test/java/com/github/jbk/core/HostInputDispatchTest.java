package com.github.jbk.core;

import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import com.github.jbk.dom.MouseEvent;
import com.github.jbk.event.Events;
import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5 Step 5: Host 入力 → ヒットテスト → DOM dispatch の統合テスト。 */
class HostInputDispatchTest {

    private static final Canvas CANVAS = new Canvas() {
        @Override public int getWidth() { return 800; }
        @Override public int getHeight() { return 600; }
        @Override public void invalidate() { }
    };

    private static final class ProbeEngine implements JavaScriptEngine {
        private final AtomicReference<PageContext> contextRef;

        ProbeEngine(AtomicReference<PageContext> contextRef) {
            this.contextRef = contextRef;
        }

        @Override public void initialize(PageContext context) { contextRef.set(context); }
        @Override public Object evaluate(String script) { return null; }
        @Override public void execute(String source) { }
        @Override public void close() { }
    }

    private static final class Harness implements AutoCloseable {
        final Runtime runtime;
        final JbkPage page;
        final AtomicReference<PageContext> contextRef = new AtomicReference<>();

        Harness() {
            runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                    .javaScriptEngineFactory(() -> new ProbeEngine(contextRef))
                    .build());
            runtime.start();
            page = runtime.createPage();
        }

        Document load(String html) throws InterruptedException {
            page.load(html);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < deadline) {
                if (page.getState() == PageState.READY) {
                    return contextRef.get().getDocument();
                }
                Thread.sleep(10);
            }
            throw new AssertionError("page did not become READY");
        }

        void click(int x, int y) {
            runtime.eventQueue().offer(Events.MouseEvent.click(x, y, 0));
        }

        @Override public void close() { runtime.stop(); }
    }

    private static boolean waitFor(List<String> calls, String expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (calls.contains(expected)) return true;
            Thread.sleep(10);
        }
        return calls.contains(expected);
    }

    @Test
    void clickHitsSizedElementAndBubbles() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load(
                    "<div id=\"box\" style=\"width:100px;height:100px\"></div>");
            Element box = doc.getElementById("box");
            List<String> calls = new CopyOnWriteArrayList<>();
            box.addEventListener("click", e -> calls.add(
                    "box target=" + ((Element) e.getTarget()).getId()
                            + " x=" + ((MouseEvent) e).getClientX()));
            doc.addEventListener("click", e -> calls.add("doc"));
            h.click(50, 50);
            assertTrue(waitFor(calls, "doc"), "calls: " + calls);
            assertEquals(List.of("box target=box x=50", "doc"), calls);
        }
    }

    @Test
    void overlappingElementPaintedLaterWins() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load(
                    "<div id=\"back\" style=\"position:absolute;left:0;top:0;width:100px;height:100px\"></div>"
                            + "<div id=\"front\" style=\"position:absolute;left:50px;top:50px;width:100px;height:100px\"></div>");
            List<String> calls = new CopyOnWriteArrayList<>();
            doc.getElementById("back").addEventListener("click", e -> calls.add("back"));
            doc.getElementById("front").addEventListener("click", e -> calls.add("front"));
            h.click(75, 75);
            assertTrue(waitFor(calls, "front"), "calls: " + calls);
            Thread.sleep(150);
            assertEquals(List.of("front"), calls);
        }
    }

    @Test
    void clickOutsideContentGoesToBody() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load("<p>short</p>");
            List<String> calls = new CopyOnWriteArrayList<>();
            doc.querySelector("body").addEventListener("click", e -> calls.add("body"));
            h.click(700, 550);
            assertTrue(waitFor(calls, "body"), "calls: " + calls);
        }
    }

    /** PageAsyncLoadTest と同じ遅い HTTP ハンドラ（ファクトリは JVM に 1 度だけ）。 */
    @org.junit.jupiter.api.BeforeAll
    static void installSlowHttpHandler() {
        try {
            java.net.URL.setURLStreamHandlerFactory(protocol -> {
                if (!protocol.equals("http")) return null;
                return new java.net.URLStreamHandler() {
                    @Override
                    protected java.net.URLConnection openConnection(java.net.URL url) {
                        return new java.net.URLConnection(url) {
                            @Override public void connect() { }

                            @Override
                            public java.io.InputStream getInputStream() throws java.io.IOException {
                                try {
                                    Thread.sleep(1500);
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new java.io.IOException("interrupted", e);
                                }
                                return new java.io.ByteArrayInputStream(
                                        "<p>slow</p>".getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            }

                            @Override public String getContentType() {
                                return "text/html; charset=UTF-8";
                            }
                        };
                    }
                };
            });
        } catch (Error alreadySet) {
            // 設定済みの場合はそのまま使う
        }
    }

    @Test
    void inputNotDeliveredWhileLoadingUri() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load(
                    "<div id=\"box\" style=\"width:100px;height:100px\"></div>");
            List<String> calls = new CopyOnWriteArrayList<>();
            doc.getElementById("box").addEventListener("click", e -> calls.add("box"));
            h.page.load(java.net.URI.create("http://slow.test/slow"));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (h.page.getState() != PageState.LOADING && System.nanoTime() < deadline) {
                Thread.sleep(5);
            }
            assertEquals(PageState.LOADING, h.page.getState());
            h.click(50, 50);
            Thread.sleep(400);
            assertTrue(calls.isEmpty(),
                    "ロード中は旧 Document へ配送されないこと（Issue #15）: " + calls);
            // 取得完了後は新しいページが READY になる
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (h.page.getState() != PageState.READY && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(PageState.READY, h.page.getState());
        }
    }

    @Test
    void activePageRecoversAfterDispose() throws Exception {
        List<PageContext> contexts = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .javaScriptEngineFactory(() -> new JavaScriptEngine() {
                    @Override public void initialize(PageContext context) {
                        contexts.add(context);
                    }
                    @Override public Object evaluate(String script) { return null; }
                    @Override public void execute(String source) { }
                    @Override public void close() { }
                })
                .build());
        runtime.start();
        try {
            JbkPage pageA = runtime.createPage();
            pageA.load("<div id=\"a\" style=\"width:100px;height:100px\"></div>");
            JbkPage pageB = runtime.createPage();
            pageB.load("<p>b</p>");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while ((pageA.getState() != PageState.READY || pageB.getState() != PageState.READY)
                    && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(PageState.READY, pageA.getState());
            assertEquals(PageState.READY, pageB.getState());
            List<String> calls = new CopyOnWriteArrayList<>();
            contexts.get(0).getDocument().getElementById("a")
                    .addEventListener("click", e -> calls.add("a"));
            pageB.dispose();
            // dispose は非同期のため、DISPOSED になるまで待ってからクリックする
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (pageB.getState() != PageState.DISPOSED && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(PageState.DISPOSED, pageB.getState());
            runtime.eventQueue().offer(Events.MouseEvent.click(50, 50, 0));
            assertTrue(waitFor(calls, "a"),
                    "アクティブ Page 破棄後は残存 Page へ配送が復旧すること（Issue #16）: " + calls);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void mousemoveRendersAreCoalesced() throws Exception {
        java.util.concurrent.atomic.AtomicInteger renderCount =
                new java.util.concurrent.atomic.AtomicInteger();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .renderer((canvas, displayList) -> renderCount.incrementAndGet())
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<p>x</p>");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (page.getState() != PageState.READY && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals(PageState.READY, page.getState());
            int baseline = renderCount.get();
            for (int i = 0; i < 30; i++) {
                runtime.eventQueue().offer(new Events.MouseEvent("mouse-move", 10, 10, 0));
            }
            Thread.sleep(600);
            int additional = renderCount.get() - baseline;
            assertTrue(additional >= 1 && additional <= 5,
                    "mousemove のバーストは集約されること（追加描画=" + additional + "、Issue #18）");
        } finally {
            runtime.stop();
        }
    }

    @Test
    void keyboardGoesToBody() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load("<p>x</p>");
            List<String> calls = new CopyOnWriteArrayList<>();
            doc.querySelector("body").addEventListener("keydown", e -> calls.add("keydown"));
            h.runtime.eventQueue().offer(
                    new Events.KeyboardEvent("key-down", "a", "a", false, false, false, false));
            assertTrue(waitFor(calls, "keydown"), "calls: " + calls);
        }
    }
}
