package com.github.jbk.core;

import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.javascript.JavaScriptEngineFactory;
import com.github.jbk.javascript.JsHostBridge;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Issue #10 の回帰テスト: PageJsBridge のタイマー登録競合。
 * ゼロ遅延タイマーを大量に登録し、実行漏れがないことを検証する。
 */
class JsHostBridgeTimerTest {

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

        @Override public void initialize(PageContext context) {
            contextRef.set(context);
        }

        @Override public Object evaluate(String script) { return null; }
        @Override public void execute(String source) { }
        @Override public void close() { }
    }

    @Test
    void manyZeroDelayTimersAllFire() throws Exception {
        AtomicReference<PageContext> contextRef = new AtomicReference<>();
        JavaScriptEngineFactory factory = () -> new ProbeEngine(contextRef);
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .javaScriptEngineFactory(factory)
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
            JsHostBridge bridge = contextRef.get().getJsHostBridge().orElseThrow();
            assertTrue(bridge.isCurrentGeneration());

            int count = 200;
            CountDownLatch latch = new CountDownLatch(count);
            AtomicInteger fired = new AtomicInteger();
            for (int i = 0; i < count; i++) {
                bridge.scheduleTimer(() -> {
                    fired.incrementAndGet();
                    latch.countDown();
                }, 0, false);
            }
            assertTrue(latch.await(10, TimeUnit.SECONDS),
                    "0ms タイマーが全て実行されること（実行数=" + fired.get() + "）");
            assertEquals(count, fired.get());

            // キャンセルしたタイマーは発火しない
            AtomicInteger cancelledFired = new AtomicInteger();
            long id = bridge.scheduleTimer(cancelledFired::incrementAndGet, 50, false);
            bridge.cancelTimer(id);
            // 繰り返しタイマーはキャンセルで止まる
            // （200 件のタイマーに伴う再描画タスクが Runtime スレッドに残っている
            // 可能性があるため、固定 sleep ではなくポーリングで待つ）
            AtomicInteger ticks = new AtomicInteger();
            long intervalId = bridge.scheduleTimer(ticks::incrementAndGet, 10, true);
            long tickDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (ticks.get() < 2 && System.nanoTime() < tickDeadline) {
                Thread.sleep(10);
            }
            bridge.cancelTimer(intervalId);
            assertTrue(ticks.get() >= 2, "interval が複数回発火すること: " + ticks.get());
            Thread.sleep(200);
            int ticksAtCancel = ticks.get();
            Thread.sleep(200);
            assertEquals(0, cancelledFired.get());
            assertEquals(ticksAtCancel, ticks.get(), "キャンセル後は発火しないこと");

            // 再ロードすると旧ブリッジは世代遅れになる
            // （READY は前回ロードのまま残るため、世代遅れになるまでポーリングする）
            page.load("<p>y</p>");
            deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            while (bridge.isCurrentGeneration() && System.nanoTime() < deadline) {
                Thread.sleep(10);
            }
            assertFalse(bridge.isCurrentGeneration());
        } finally {
            runtime.stop();
        }
    }

    @Test
    void bridgeFetchReadsFileAndRejectsBadRequests() throws Exception {
        AtomicReference<PageContext> contextRef = new AtomicReference<>();
        JavaScriptEngineFactory factory = () -> new ProbeEngine(contextRef);
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(CANVAS)
                .javaScriptEngineFactory(factory)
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
            JsHostBridge bridge = contextRef.get().getJsHostBridge().orElseThrow();

            java.nio.file.Path file = java.nio.file.Files.createTempFile("jbk-fetch", ".json");
            java.nio.file.Files.writeString(file, "{\"name\":\"jbk\"}");
            try {
                var latch = new CountDownLatch(1);
                var resultRef = new AtomicReference<JsHostBridge.FetchResult>();
                bridge.fetch(new JsHostBridge.FetchRequest(file.toUri().toString(), "GET"),
                        result -> {
                            resultRef.set(result);
                            latch.countDown();
                        });
                assertTrue(latch.await(10, TimeUnit.SECONDS), "fetch の完了が届くこと");
                var result = resultRef.get();
                assertTrue(result.isSuccess(), "error: " + result.error());
                assertEquals(200, result.status());
                assertTrue(result.body().contains("\"jbk\""), "body: " + result.body());

                var failLatch = new CountDownLatch(1);
                var failRef = new AtomicReference<JsHostBridge.FetchResult>();
                bridge.fetch(new JsHostBridge.FetchRequest("ftp://example.test/x", "GET"),
                        r -> {
                            failRef.set(r);
                            failLatch.countDown();
                        });
                assertTrue(failLatch.await(10, TimeUnit.SECONDS));
                assertFalse(failRef.get().isSuccess(), "未対応スキームは失敗になること");

                var postRef = new AtomicReference<JsHostBridge.FetchResult>();
                var postLatch = new CountDownLatch(1);
                bridge.fetch(new JsHostBridge.FetchRequest(file.toUri().toString(), "POST"),
                        r -> {
                            postRef.set(r);
                            postLatch.countDown();
                        });
                assertTrue(postLatch.await(10, TimeUnit.SECONDS));
                assertFalse(postRef.get().isSuccess(), "POST は未実装として失敗になること");
            } finally {
                java.nio.file.Files.deleteIfExists(file);
            }
        } finally {
            runtime.stop();
        }
    }
}
