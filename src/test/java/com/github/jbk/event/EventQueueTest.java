package com.github.jbk.event;

import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EventQueueTest {

    @Test
    void offerAndPollInOrder() throws Exception {
        EventQueue queue = new EventQueue();
        queue.offer(new Events.ResizeEvent(1024, 768));
        queue.offer(Events.KeyboardEvent.press("Enter"));

        Event first = queue.poll(1, TimeUnit.SECONDS);
        Event second = queue.poll(1, TimeUnit.SECONDS);
        assertEquals("resize", first.type());
        assertEquals("key-press", second.type());
    }

    @Test
    void offerAfterCloseThrows() {
        EventQueue queue = new EventQueue();
        queue.close();
        assertThrows(IllegalStateException.class,
                () -> queue.offer(new Events.ResizeEvent(1, 1)));
    }
}
