package com.github.jbk.event;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * コードレビュー指摘（EventQueue の close / offer 競合）の回帰テスト。
 * 閉鎖後の投入は必ず例外になり、キューに残らない。
 */
class EventQueueConcurrencyTest {

    @Test
    void offerAfterCloseThrowsAndQueuesNothing() {
        EventQueue queue = new EventQueue();
        queue.close();
        assertThrows(IllegalStateException.class,
                () -> queue.offer(new Events.CustomEvent("x", java.util.Map.of())));
        assertEquals(0, queue.size());
    }
}
