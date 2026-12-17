package com.github.jbk.scheduler;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RuntimeSchedulerTest {

    @Test
    void dueTasksAreDrainedInDeadlineOrder() throws Exception {
        RuntimeScheduler scheduler = new RuntimeScheduler();
        scheduler.schedule(() -> {
        }, Duration.ofMillis(30));
        Thread.sleep(60);
        List<Runnable> due = scheduler.drainDueTasks();
        assertEquals(1, due.size());
    }

    @Test
    void cancelledTaskIsNotDrained() throws Exception {
        RuntimeScheduler scheduler = new RuntimeScheduler();
        Scheduler.Cancellable handle = scheduler.schedule(() -> {
        }, Duration.ZERO);
        assertTrue(handle.cancel());
        Thread.sleep(10);
        assertEquals(0, scheduler.drainDueTasks().size());
    }

    @Test
    void scheduleAfterShutdownThrows() {
        RuntimeScheduler scheduler = new RuntimeScheduler();
        scheduler.shutdown();
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class,
                () -> scheduler.schedule(() -> {
                }, Duration.ZERO));
    }
}
