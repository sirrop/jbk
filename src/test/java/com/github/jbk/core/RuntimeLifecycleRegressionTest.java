package com.github.jbk.core;

import com.github.jbk.event.Events;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * コードレビュー指摘（Runtime ライフサイクル）の再現・回帰テスト。
 *
 * <ul>
 *   <li>start() 前の stop() で STOPPING のまま残らないこと</li>
 *   <li>Runtime スレッド自身からの stop() で TERMINATED へ遷移すること</li>
 * </ul>
 */
class RuntimeLifecycleRegressionTest {

    private Canvas testCanvas() {
        return new Canvas() {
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
            }
        };
    }

    @Test
    void stopWithoutStartTerminates() {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas()).build());
        runtime.stop();
        assertEquals(RuntimeState.TERMINATED, runtime.getState());
    }

    @Test
    void stopFromRuntimeThreadTerminates() throws Exception {
        AtomicReference<Runtime> self = new AtomicReference<>();
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas())
                .eventHandler(event -> self.get().stop())
                .build());
        self.set(runtime);
        runtime.start();
        runtime.eventQueue().offer(new Events.CustomEvent("stop-request", java.util.Map.of()));

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline && runtime.getState() != RuntimeState.TERMINATED) {
            Thread.sleep(10);
        }
        assertEquals(RuntimeState.TERMINATED, runtime.getState());
    }

    @Test
    void startAfterStopIsRejected() {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas()).build());
        runtime.stop();
        boolean thrown = false;
        try {
            runtime.start();
        } catch (IllegalStateException expected) {
            thrown = true;
        }
        assertTrue(thrown);
    }
}
