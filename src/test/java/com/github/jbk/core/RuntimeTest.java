package com.github.jbk.core;

import com.github.jbk.event.Event;
import com.github.jbk.event.Events;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeTest {

    /** テスト用の最小 Canvas 実装（Host の描画環境の代わり）。 */
    private static final class TestCanvas implements Canvas {
        private final AtomicInteger invalidateCount = new AtomicInteger();

        @Override
        public int getWidth() {
            return 800;
        }

        @Override
        public int getHeight() {
            return 600;
        }

        @Override
        public void invalidate() {
            invalidateCount.incrementAndGet();
        }
    }

    private Runtime newRuntime(TestCanvas canvas, List<Event> received, CountDownLatch latch) {
        return new Runtime(RuntimeConfiguration.builder(canvas)
                .eventHandler(event -> {
                    received.add(event);
                    latch.countDown();
                })
                .build());
    }

    @Test
    void lifecycleTransitions() {
        Runtime runtime = newRuntime(new TestCanvas(), new CopyOnWriteArrayList<>(), new CountDownLatch(0));
        assertEquals(RuntimeState.CREATED, runtime.getState());

        runtime.start();
        assertEquals(RuntimeState.RUNNING, runtime.getState());

        runtime.pause();
        assertEquals(RuntimeState.PAUSED, runtime.getState());

        runtime.resume();
        assertEquals(RuntimeState.RUNNING, runtime.getState());

        runtime.stop();
        assertEquals(RuntimeState.TERMINATED, runtime.getState());
    }

    @Test
    void terminatedRuntimeCannotRestart() {
        Runtime runtime = newRuntime(new TestCanvas(), new CopyOnWriteArrayList<>(), new CountDownLatch(0));
        runtime.start();
        runtime.stop();
        assertThrows(IllegalStateException.class, runtime::start);
    }

    @Test
    void hostCanSubmitInputEventsAndRuntimeProcessesThem() throws Exception {
        List<Event> received = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(2);
        Runtime runtime = newRuntime(new TestCanvas(), received, latch);
        runtime.start();
        try {
            runtime.eventQueue().offer(Events.MouseEvent.click(10, 20, 1));
            runtime.eventQueue().offer(Events.KeyboardEvent.press("a"));
            assertTrue(latch.await(5, TimeUnit.SECONDS), "イベントが Runtime スレッドで処理されること");
            assertEquals(2, received.size());
            assertEquals("mouse-click", received.get(0).type());
            assertEquals("key-press", received.get(1).type());
        } finally {
            runtime.stop();
        }
    }

    @Test
    void pageLoadReachesReadyAndInvalidatesCanvas() throws Exception {
        TestCanvas canvas = new TestCanvas();
        Runtime runtime = newRuntime(canvas, new CopyOnWriteArrayList<>(), new CountDownLatch(0));
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            assertEquals(PageState.CREATED, page.getState());

            page.load("<!DOCTYPE html><html><body><p>Hello JBK</p></body></html>");
            awaitState(page, PageState.READY);
            assertTrue(canvas.invalidateCount.get() >= 1, "ロード完了で Canvas が invalidate されること");
        } finally {
            runtime.stop();
        }
    }

    @Test
    void pageLoadFromFileUri() throws Exception {
        Path file = Files.createTempFile("jbk-test", ".html");
        Files.writeString(file, "<html><body>from file</body></html>");
        Runtime runtime = newRuntime(new TestCanvas(), new CopyOnWriteArrayList<>(), new CountDownLatch(0));
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load(file.toUri());
            awaitState(page, PageState.READY);
            assertEquals(file.toUri(), page.getLocation().orElseThrow());
        } finally {
            runtime.stop();
            Files.deleteIfExists(file);
        }
    }

    @Test
    void disposedPageRejectsLoad() throws Exception {
        Runtime runtime = newRuntime(new TestCanvas(), new CopyOnWriteArrayList<>(), new CountDownLatch(0));
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<p>x</p>");
            awaitState(page, PageState.READY);
            page.dispose();
            awaitState(page, PageState.DISPOSED);
            assertThrows(IllegalStateException.class, () -> page.load("<p>y</p>"));
        } finally {
            runtime.stop();
        }
    }

    private static void awaitState(JbkPage page, PageState expected) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            if (page.getState() == expected) return;
            Thread.sleep(10);
        }
        assertEquals(expected, page.getState());
    }
}
