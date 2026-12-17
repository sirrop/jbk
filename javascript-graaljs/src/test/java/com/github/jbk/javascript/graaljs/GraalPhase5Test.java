package com.github.jbk.javascript.graaljs;

import com.github.jbk.core.JbkPage;
import com.github.jbk.core.PageState;
import com.github.jbk.core.Runtime;
import com.github.jbk.core.RuntimeConfiguration;
import com.github.jbk.rendering.Canvas;
import com.github.jbk.rendering.DisplayList;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5 統合テスト: タイマー、microtask の順序、DOM イベント、Realm の世代管理。 */
class GraalPhase5Test {

    private static final Canvas CANVAS = new Canvas() {
        @Override public int getWidth() { return 800; }
        @Override public int getHeight() { return 600; }
        @Override public void invalidate() { }
    };

    private static final class Harness implements AutoCloseable {
        final Runtime runtime;
        final JbkPage page;
        final List<String> console = new CopyOnWriteArrayList<>();
        final AtomicReference<DisplayList> rendered = new AtomicReference<>();

        Harness() {
            runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                    .renderer((canvas, displayList) -> rendered.set(displayList))
                    .javaScriptEngineFactory(new GraalJavaScriptEngineFactory(console::add))
                    .build());
            runtime.start();
            page = runtime.createPage();
        }

        void load(String html) throws InterruptedException {
            page.load(html);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < deadline) {
                if (page.getState() == PageState.READY) return;
                Thread.sleep(10);
            }
            throw new AssertionError("page did not become READY");
        }

        boolean waitFor(Predicate<List<String>> condition, long seconds) throws InterruptedException {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
            while (System.nanoTime() < deadline) {
                if (condition.test(console)) return true;
                Thread.sleep(10);
            }
            return condition.test(console);
        }

        List<String> renderedTexts() {
            DisplayList dl = rendered.get();
            if (dl == null) return List.of();
            return dl.commands().stream()
                    .filter(c -> c instanceof DisplayList.DrawCommand.DrawText)
                    .map(c -> ((DisplayList.DrawCommand.DrawText) c).text())
                    .toList();
        }

        @Override public void close() {
            runtime.stop();
        }
    }

    @Test
    void timeoutMutatesDomAndRerenders() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<p id=\"msg\">before</p>"
                    + "<script>setTimeout(function () {"
                    + "  document.getElementById('msg').textContent = 'after timer';"
                    + "}, 50);</script>");
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean seen = false;
            while (System.nanoTime() < deadline) {
                if (h.renderedTexts().stream().anyMatch(t -> t.contains("after timer"))) {
                    seen = true;
                    break;
                }
                Thread.sleep(10);
            }
            assertTrue(seen, "タイマーの DOM 変更が再描画されること: " + h.renderedTexts());
        }
    }

    @Test
    void microtaskRunsBeforeNextTimer() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<script>"
                    + "setTimeout(function () {"
                    + "  console.log('timer1');"
                    + "  Promise.resolve().then(function () { console.log('micro'); });"
                    + "  setTimeout(function () { console.log('timer2'); }, 0);"
                    + "}, 0);"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("timer2")), 10),
                    "console: " + h.console);
            List<String> order = h.console.stream()
                    .map(m -> m.replace("log: ", "").trim())
                    .filter(m -> m.equals("timer1") || m.equals("micro") || m.equals("timer2"))
                    .toList();
            assertTrue(order.equals(List.of("timer1", "micro", "timer2")),
                    "microtask が次のマクロタスクより前に消化されること: " + order);
        }
    }

    @Test
    void clearTimeoutAndInterval() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<script>"
                    + "var id = setTimeout(function () { console.log('should-not-fire'); }, 30);"
                    + "clearTimeout(id);"
                    + "var count = 0;"
                    + "var iv = setInterval(function () {"
                    + "  count++;"
                    + "  console.log('tick' + count);"
                    + "  if (count >= 2) { clearInterval(iv); console.log('interval-done'); }"
                    + "}, 30);"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("interval-done")), 10),
                    "console: " + h.console);
            Thread.sleep(200);
            assertTrue(h.console.stream().noneMatch(m -> m.contains("should-not-fire")),
                    "clearTimeout したタイマーは発火しない: " + h.console);
            assertTrue(h.console.stream().filter(m -> m.contains("tick")).count() == 2,
                    "interval は 2 回で止まる: " + h.console);
        }
    }

    @Test
    void domEventsWithBubblingAndRemoval() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<body><p id=\"msg\">init</p>"
                    + "<script>"
                    + "var p = document.getElementById('msg');"
                    + "var handler = function (e) {"
                    + "  console.log('clicked target=' + e.target.id);"
                    + "  p.textContent = 'clicked';"
                    + "};"
                    + "p.addEventListener('click', handler);"
                    + "document.addEventListener('click', function (e) {"
                    + "  console.log('doc saw ' + e.type + ' from ' + e.target.id);"
                    + "});"
                    + "p.dispatchEvent(new Event('click', { bubbles: true }));"
                    + "console.log('text=' + p.textContent);"
                    + "p.removeEventListener('click', handler);"
                    + "p.textContent = 'reset';"
                    + "p.dispatchEvent(new Event('click', { bubbles: true }));"
                    + "console.log('text2=' + p.textContent);"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("text2=")), 10),
                    "console: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("clicked target=msg")),
                    "console: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("doc saw click from msg")),
                    "バブリングで document まで届くこと: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("text=clicked")));
            assertTrue(h.console.stream().anyMatch(m -> m.contains("text2=reset")),
                    "removeEventListener 後は呼ばれないこと: " + h.console);
        }
    }

    @Test
    void hostClickFiresJsListenerWithCoordinates() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<div id=\"box\" style=\"width:100px;height:100px\"></div>"
                    + "<script>"
                    + "document.getElementById('box').addEventListener('click', function (e) {"
                    + "  console.log('host-click ' + e.type + ' ' + e.clientX + ',' + e.clientY"
                    + "    + ' target=' + e.target.id);"
                    + "});"
                    + "</script>");
            h.runtime.eventQueue().offer(
                    com.github.jbk.event.Events.MouseEvent.click(40, 30, 0));
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("host-click")), 10),
                    "console: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("host-click click 40,30 target=box")),
                    "console: " + h.console);
        }
    }

    @Test
    void focusModelFromJavaScript() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<button id=\"btn\">B</button><input id=\"field\">"
                    + "<script>"
                    + "var field = document.getElementById('field');"
                    + "field.addEventListener('keydown', function (e) {"
                    + "  console.log('field key=' + e.key + ' shift=' + e.shiftKey);"
                    + "});"
                    + "field.focus();"
                    + "console.log('active=' + document.activeElement.id);"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("active=field")), 10),
                    "console: " + h.console);
            h.runtime.eventQueue().offer(new com.github.jbk.event.Events.KeyboardEvent(
                    "key-down", "q", "q", false, false, true, false));
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("field key=q shift=true")), 10),
                    "console: " + h.console);
        }
    }

    @Test
    void animationFrameFiresBeforeRenderAndCanCancel() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<p id=\"msg\">before</p>"
                    + "<script>"
                    + "var cancelled = requestAnimationFrame(function () {"
                    + "  console.log('should-not-run');"
                    + "});"
                    + "cancelAnimationFrame(cancelled);"
                    + "var frames = 0;"
                    + "function loop(ts) {"
                    + "  frames++;"
                    + "  console.log('frame' + frames + ' ts=' + typeof ts);"
                    + "  document.getElementById('msg').textContent = 'frame ' + frames;"
                    + "  if (frames < 3) requestAnimationFrame(loop);"
                    + "}"
                    + "requestAnimationFrame(loop);"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("frame3")), 10),
                    "console: " + h.console);
            assertTrue(h.console.stream().noneMatch(m -> m.contains("should-not-run")),
                    "cancelAnimationFrame が効くこと: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("frame1 ts=number")),
                    "タイムスタンプが数値で渡ること: " + h.console);
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean seen = false;
            while (System.nanoTime() < deadline) {
                if (h.renderedTexts().stream().anyMatch(t -> t.contains("frame 3"))) {
                    seen = true;
                    break;
                }
                Thread.sleep(10);
            }
            assertTrue(seen, "rAF の DOM 変更が描画されること: " + h.renderedTexts());
        }
    }

    /** http を固定 JSON に差し替える（loopback が使えない環境向け、ファクトリは JVM に 1 度だけ）。 */
    @org.junit.jupiter.api.BeforeAll
    static void installHttpStub() {
        try {
            java.net.URL.setURLStreamHandlerFactory(protocol -> {
                if (!protocol.equals("http")) return null;
                return new java.net.URLStreamHandler() {
                    @Override
                    protected java.net.URLConnection openConnection(java.net.URL url) {
                        return new java.net.URLConnection(url) {
                            @Override public void connect() { }

                            @Override
                            public java.io.InputStream getInputStream() {
                                return new java.io.ByteArrayInputStream(
                                        "{\"name\":\"jbk\",\"value\":42}"
                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                            }

                            @Override public String getContentType() {
                                return "application/json; charset=UTF-8";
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
    void fetchResolvesJsonAndRejectsBadScheme() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<script>"
                    + "fetch('http://api.test/data.json')"
                    + "  .then(function (r) {"
                    + "    console.log('status=' + r.status + ' ok=' + r.ok);"
                    + "    return r.json();"
                    + "  })"
                    + "  .then(function (j) { console.log('json name=' + j.name + ' value=' + j.value); })"
                    + "  .catch(function (e) { console.log('unexpected ' + e); });"
                    + "fetch('ftp://example.test/x')"
                    + "  .then(function () { console.log('ftp-should-not-resolve'); })"
                    + "  .catch(function (e) { console.log('ftp rejected: ' + e.name); });"
                    + "</script>");
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("json name=jbk value=42")), 15),
                    "console: " + h.console);
            assertTrue(h.console.stream().anyMatch(m -> m.contains("status=200 ok=true")),
                    "console: " + h.console);
            assertTrue(h.waitFor(c -> c.stream().anyMatch(m -> m.contains("ftp rejected: TypeError")), 15),
                    "console: " + h.console);
        }
    }

    @Test
    void timersDoNotSurviveReload() throws Exception {
        try (Harness h = new Harness()) {
            h.load("<script>setTimeout(function () { console.log('stale-timer'); }, 300);</script>");
            h.load("<p>second page</p>");
            Thread.sleep(700);
            assertTrue(h.console.stream().noneMatch(m -> m.contains("stale-timer")),
                    "前の Realm のタイマーは破棄されること: " + h.console);
        }
    }
}
