package com.github.jbk.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * コードレビュー指摘（Scheduler の停止競合と起床機構）の回帰テスト。
 */
class SchedulerConcurrencyTest {

    @Test
    void scheduleAfterShutdownThrows() {
        RuntimeScheduler scheduler = new RuntimeScheduler();
        scheduler.shutdown();
        assertThrows(IllegalStateException.class,
                () -> scheduler.schedule(() -> {
                }, Duration.ofMillis(10)));
        assertTrue(scheduler.isShutdown());
    }

    @Test
    void wakeupListenerIsInvokedOnSchedule() {
        RuntimeScheduler scheduler = new RuntimeScheduler();
        AtomicInteger wakeups = new AtomicInteger();
        scheduler.setWakeupListener(wakeups::incrementAndGet);
        scheduler.schedule(() -> {
        }, Duration.ofMinutes(1));
        assertEquals(1, wakeups.get());
    }
}
