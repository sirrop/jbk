package com.github.jbk.dom;

/** DOM イベントリスナー（Phase 5）。 */
@FunctionalInterface
public interface EventListener {

    void handleEvent(Event event);
}
