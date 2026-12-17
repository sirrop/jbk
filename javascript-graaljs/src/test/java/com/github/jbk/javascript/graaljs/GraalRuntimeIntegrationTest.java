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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 4 統合テスト: Runtime 経由で script が実行され、変更が描画へ反映される。 */
class GraalRuntimeIntegrationTest {

    private static final Canvas CANVAS = new Canvas() {
        @Override public int getWidth() { return 800; }
        @Override public int getHeight() { return 600; }
        @Override public void invalidate() { }
    };

    private boolean awaitReady(JbkPage page) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (page.getState() == PageState.READY) return true;
            if (page.getState() == PageState.FAILED) return false;
            Thread.sleep(10);
        }
        return false;
    }

    @Test
    void scriptMutationIsRendered() throws Exception {
        AtomicReference<DisplayList> received = new AtomicReference<>();
        List<String> console = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .renderer((canvas, displayList) -> received.set(displayList))
                .javaScriptEngineFactory(new GraalJavaScriptEngineFactory(console::add))
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<style>body { margin: 0; }</style><p id=\"msg\">before</p>"
                    + "<script>"
                    + "document.getElementById('msg').textContent = 'changed by JS';"
                    + "var div = document.createElement('div');"
                    + "div.textContent = 'added by JS';"
                    + "document.body.appendChild(div);"
                    + "console.log('script done');"
                    + "</script>");
            assertTrue(awaitReady(page));
            DisplayList displayList = received.get();
            assertTrue(displayList != null);
            var texts = displayList.commands().stream()
                    .filter(c -> c instanceof DisplayList.DrawCommand.DrawText)
                    .map(c -> ((DisplayList.DrawCommand.DrawText) c).text())
                    .toList();
            assertTrue(texts.stream().anyMatch(t -> t.contains("changed by JS")), "texts: " + texts);
            assertTrue(texts.stream().anyMatch(t -> t.contains("added by JS")), "texts: " + texts);
            assertTrue(console.stream().anyMatch(m -> m.contains("script done")));
        } finally {
            runtime.stop();
        }
    }

    @Test
    void globalsDoNotLeakAcrossLoads() throws Exception {
        List<String> console = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .javaScriptEngineFactory(new GraalJavaScriptEngineFactory(console::add))
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<script>var leaked = 42; globalThis.alsoLeaked = 'x';</script>");
            assertTrue(awaitReady(page));
            page.load("<script>console.log('leaked=' + typeof leaked"
                    + " + ',also=' + typeof alsoLeaked);</script>");
            // 2 回目のロードのスクリプト実行（コンソール出力）そのものを待つ
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (System.nanoTime() < deadline) {
                if (console.stream().anyMatch(m -> m.contains("leaked="))) break;
                Thread.sleep(10);
            }
            assertTrue(console.stream().anyMatch(m -> m.contains("leaked=undefined")
                    && m.contains("also=undefined")), "console: " + console);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void scriptErrorDoesNotFailPage() throws Exception {
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .errorHandler(errors::add)
                .javaScriptEngineFactory(new GraalJavaScriptEngineFactory())
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<p>ok</p><script>throw new Error('boom');</script>");
            assertTrue(awaitReady(page), "JS 例外でページが FAILED にならないこと");
            assertEquals(1, errors.size());
        } finally {
            runtime.stop();
        }
    }
}
