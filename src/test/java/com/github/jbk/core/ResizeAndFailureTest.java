package com.github.jbk.core;

import com.github.jbk.rendering.Canvas;
import com.github.jbk.rendering.DisplayList;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 第2回レビュー指摘の回帰テスト:
 * resize 後の再レイアウト・再描画、FAILED 時のリソース解放、
 * 停止後のタスク投入の原子性。
 */
class ResizeAndFailureTest {

    private Canvas testCanvas(int width, int height) {
        return new Canvas() {
            @Override
            public int getWidth() {
                return width;
            }

            @Override
            public int getHeight() {
                return height;
            }

            @Override
            public void invalidate() {
            }
        };
    }

    @Test
    void resizeTriggersRelayout() throws Exception {
        List<DisplayList> renders = new CopyOnWriteArrayList<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas(800, 600))
                .renderer((canvas, displayList) -> renders.add(displayList))
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<style>body { margin: 0; } div { width: 50%; height: 10px; background: red; }</style>"
                    + "<div></div>");
            awaitCondition(() -> renders.stream().anyMatch(dl -> fillWidth(dl) == 400), 5);

            page.resize(400, 600);
            awaitCondition(() -> renders.stream().anyMatch(dl -> fillWidth(dl) == 200), 5);
        } finally {
            runtime.stop();
        }
    }

    private double fillWidth(DisplayList displayList) {
        return displayList.commands().stream()
                .filter(c -> c instanceof DisplayList.DrawCommand.FillRect)
                .map(c -> ((DisplayList.DrawCommand.FillRect) c).width())
                .findFirst().orElse(-1.0);
    }

    @Test
    void failedRuntimeReleasesResources() throws Exception {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas(800, 600)).build());
        runtime.start();
        // ループスレッドを割り込んで異常終了させる（FAILED 遷移の再現）
        Field field = Runtime.class.getDeclaredField("loopThread");
        field.setAccessible(true);
        Thread loopThread = (Thread) field.get(runtime);
        loopThread.interrupt();

        awaitCondition(() -> runtime.getState() == RuntimeState.FAILED, 5);
        // リソースが解放されていること: キューは閉じ、スケジューラは停止している
        assertTrue(runtime.eventQueue().isClosed());
        assertThrows(IllegalStateException.class,
                () -> runtime.eventQueue().offer(new com.github.jbk.event.Events.CustomEvent("x",
                        java.util.Map.of())));
        assertThrows(IllegalStateException.class, runtime::createPage);
    }

    @Test
    void enqueueAfterStopThrowsAtomically() {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas(800, 600)).build());
        runtime.start();
        runtime.stop();
        assertEquals(RuntimeState.TERMINATED, runtime.getState());
        assertThrows(IllegalStateException.class, () -> runtime.enqueueTask(() -> {
        }));
    }

    private void awaitCondition(java.util.function.BooleanSupplier condition, long seconds)
            throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (condition.getAsBoolean()) return;
            Thread.sleep(10);
        }
        assertTrue(condition.getAsBoolean());
    }
}
