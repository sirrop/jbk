package com.github.jbk.core;

import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.javascript.JavaScriptEngineFactory;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 4: Page がロード時に script を文書順に実行することの検証（フェイクエンジン）。 */
class ScriptExecutionTest {

    private static final class RecordingEngine implements JavaScriptEngine {
        final List<String> executed = new CopyOnWriteArrayList<>();
        volatile boolean failOnSecond;
        volatile boolean closed;

        @Override
        public void initialize(PageContext context) {
        }

        @Override
        public Object evaluate(String source) {
            return null;
        }

        @Override
        public void execute(String source) {
            executed.add(source.trim());
            if (failOnSecond && executed.size() == 2) {
                throw new RuntimeException("script error");
            }
        }

        @Override
        public void close() {
            closed = true;
        }
    }

    @Test
    void reloadCreatesFreshRealmAndClosesPrevious() throws Exception {
        List<RecordingEngine> created = new CopyOnWriteArrayList<>();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(NOOP_CANVAS)
                .javaScriptEngineFactory(() -> {
                    RecordingEngine engine = new RecordingEngine();
                    created.add(engine);
                    return engine;
                })
                .errorHandler(errors::add)
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<script>pageOne()</script>");
            assertTrue(awaitReady(page));
            page.load("<script>pageTwo()</script>");
            // 状態は READY のまま遷移しないことがあるため、2 つ目のエンジンの
            // 生成とスクリプト実行そのものを待つ
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                if (created.size() == 2 && created.get(1).executed.contains("pageTwo()")) break;
                Thread.sleep(10);
            }
            // ロードごとに新しい Realm（エンジン）が作られ、前のものは閉じられる
            assertEquals(2, created.size());
            assertTrue(created.get(0).closed, "前のエンジンが閉じられること");
            assertEquals(List.of("pageOne()"), created.get(0).executed);
            assertEquals(List.of("pageTwo()"), created.get(1).executed);
        } finally {
            runtime.stop();
        }
    }

    private static boolean awaitReady(JbkPage page) throws InterruptedException {
        long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (page.getState() == PageState.READY) return true;
            if (page.getState() == PageState.FAILED) return false;
            Thread.sleep(10);
        }
        return false;
    }

    private static final com.github.jbk.rendering.Canvas NOOP_CANVAS =
            new com.github.jbk.rendering.Canvas() {
                @Override public int getWidth() { return 800; }
                @Override public int getHeight() { return 600; }
                @Override public void invalidate() { }
            };

    private Runtime runtimeWith(RecordingEngine engine, List<Throwable> errors) {
        RuntimeConfiguration config = RuntimeConfiguration.builder(NOOP_CANVAS)
                .javaScriptEngineFactory(() -> engine)
                .errorHandler(errors::add)
                .build();
        Runtime runtime = new Runtime(config);
        runtime.start();
        return runtime;
    }

    @Test
    void scriptsRunInDocumentOrderAndSrcIsSkipped() throws Exception {
        RecordingEngine engine = new RecordingEngine();
        Runtime runtime = runtimeWith(engine, new ArrayList<>());
        try {
            JbkPage page = runtime.createPage();
            page.load("<script>first()</script><p>x</p>"
                    + "<script src=\"external.js\">skipped()</script>"
                    + "<script type=\"text/plain\">notJs()</script>"
                    + "<script>second()</script>");
            assertTrue(awaitReady(page));
            assertEquals(List.of("first()", "second()"), engine.executed);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void scriptErrorDoesNotFailLoadAndLaterScriptsRun() throws Exception {
        RecordingEngine engine = new RecordingEngine();
        engine.failOnSecond = true;
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        Runtime runtime = runtimeWith(engine, errors);
        try {
            JbkPage page = runtime.createPage();
            page.load("<script>a()</script><script>boom()</script><script>c()</script>");
            assertTrue(awaitReady(page), "スクリプト例外でロードが失敗しないこと");
            assertEquals(List.of("a()", "boom()", "c()"), engine.executed);
            assertEquals(1, errors.size());
        } finally {
            runtime.stop();
        }
    }

    @Test
    void unavailableEngineSkipsScriptsSilently() throws Exception {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(NOOP_CANVAS).build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<script>never()</script><p>ok</p>");
            assertTrue(awaitReady(page));
        } finally {
            runtime.stop();
        }
    }
}
