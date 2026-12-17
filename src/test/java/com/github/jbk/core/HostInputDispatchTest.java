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
