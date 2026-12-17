package com.github.jbk.core;

import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import com.github.jbk.event.Events;
import com.github.jbk.html.parser.HtmlParser;
import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5 Step 6: Focus Model と KeyboardEvent のテスト。 */
class FocusModelTest {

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

    // ---- DOM 層 ----

    @Test
    void focusFiresEventsInOrderAndTracksActiveElement() {
        Document doc = new HtmlParser().parse(
                "<button id=\"a\">A</button><button id=\"b\">B</button>");
        Element a = doc.getElementById("a");
        Element b = doc.getElementById("b");
        List<String> events = new CopyOnWriteArrayList<>();
        a.addEventListener("blur", e -> events.add("a-blur"));
        a.addEventListener("focusout", e -> events.add("a-focusout"));
        b.addEventListener("focus", e -> events.add("b-focus"));
        b.addEventListener("focusin", e -> events.add("b-focusin"));
        a.focus();
        assertEquals("a", doc.getActiveElement().getId());
        b.focus();
        assertEquals("b", doc.getActiveElement().getId());
        assertEquals(List.of("a-blur", "a-focusout", "b-focus", "b-focusin"), events);
        b.blur();
        assertEquals("body", doc.getActiveElement().getTagName().toLowerCase());
    }

    @Test
    void tabOrderRespectsPositiveTabindex() {
        Document doc = new HtmlParser().parse(
                "<input id=\"i3\" tabindex=\"3\"><input id=\"i1\" tabindex=\"1\">"
                        + "<button id=\"natural\">B</button><input id=\"neg\" tabindex=\"-1\">"
                        + "<div id=\"plain\">x</div>");
        var impl = (com.github.jbk.dom.DocumentImpl) doc;
        List<String> order = impl.tabOrder().stream().map(Element::getId).toList();
        assertEquals(List.of("i1", "i3", "natural"), order);
        // フォーカス不可の要素は focus() しても移らない
        doc.getElementById("plain").focus();
        assertEquals("body", doc.getActiveElement().getTagName().toLowerCase());
    }

    // ---- Page 層（Host 入力との統合） ----

    @Test
    void clickFocusesAndKeyboardGoesToFocusedElement() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load(
                    "<button id=\"btn\" style=\"display:block;width:100px;height:40px\">B</button>"
                            + "<input id=\"field\">");
            List<String> calls = new CopyOnWriteArrayList<>();
            doc.getElementById("btn").addEventListener("keydown",
                    e -> calls.add("btn-key:" + ((com.github.jbk.dom.KeyboardEvent) e).getKey()));
            doc.getElementById("field").addEventListener("keydown",
                    e -> calls.add("field-key:" + ((com.github.jbk.dom.KeyboardEvent) e).getKey()));
            // ボタンをクリック → フォーカスが移る
            h.runtime.eventQueue().offer(Events.MouseEvent.click(50, 20, 0));
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!"btn".equals(doc.getActiveElement().getId())
                    && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals("btn", doc.getActiveElement().getId());
            // キー入力はフォーカス中のボタンへ
            h.runtime.eventQueue().offer(
                    new Events.KeyboardEvent("key-down", "x", "x", false, false, false, false));
            assertTrue(waitFor(calls, "btn-key:x"), "calls: " + calls);
            // Tab で input へ移動し、次のキーは input へ
            h.runtime.eventQueue().offer(
                    new Events.KeyboardEvent("key-down", "Tab", "", false, false, false, false));
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (!"field".equals(doc.getActiveElement().getId())
                    && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertEquals("field", doc.getActiveElement().getId());
            h.runtime.eventQueue().offer(
                    new Events.KeyboardEvent("key-down", "y", "y", false, false, false, false));
            assertTrue(waitFor(calls, "field-key:y"), "calls: " + calls);
        }
    }

    @Test
    void tabPreventDefaultKeepsFocus() throws Exception {
        try (Harness h = new Harness()) {
            Document doc = h.load(
                    "<button id=\"btn\" style=\"display:block;width:100px;height:40px\">B</button>"
                            + "<input id=\"field\">");
            Element btn = doc.getElementById("btn");
            btn.addEventListener("keydown", e -> {
                if (e instanceof com.github.jbk.dom.KeyboardEvent kb && kb.getKey().equals("Tab")) {
                    e.preventDefault();
                }
            });
            btn.focus();
            h.runtime.eventQueue().offer(
                    new Events.KeyboardEvent("key-down", "Tab", "", false, false, false, false));
            Thread.sleep(300);
            assertEquals("btn", doc.getActiveElement().getId(),
                    "preventDefault された Tab ではフォーカスが移らないこと");
        }
    }
}
