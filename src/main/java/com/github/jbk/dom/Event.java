package com.github.jbk.dom;

/**
 * DOM イベント（Phase 5、DOM Standard の部分実装）。
 *
 * <p>Host 向けの入力イベント記録型 {@code com.github.jbk.event.Event} とは別物。
 * こちらは Web の Event であり、伝播（capture / target / bubble）の状態を持つ。</p>
 */
public class Event {

    public static final short NONE = 0;
    public static final short CAPTURING_PHASE = 1;
    public static final short AT_TARGET = 2;
    public static final short BUBBLING_PHASE = 3;

    private final String type;
    private final boolean bubbles;
    private final boolean cancelable;
    private final long timeStamp;

    private EventTarget target;
    private EventTarget currentTarget;
    private short eventPhase = NONE;
    private boolean defaultPrevented;
    private boolean stopPropagation;
    private boolean stopImmediatePropagation;
    private boolean dispatching;

    public Event(String type) {
        this(type, false, false);
    }

    public Event(String type, boolean bubbles, boolean cancelable) {
        if (type == null || type.isEmpty()) {
            throw new IllegalArgumentException("Event type must not be empty");
        }
        this.type = type;
        this.bubbles = bubbles;
        this.cancelable = cancelable;
        this.timeStamp = System.currentTimeMillis();
    }

    public String getType() {
        return type;
    }

    public boolean getBubbles() {
        return bubbles;
    }

    public boolean getCancelable() {
        return cancelable;
    }

    public EventTarget getTarget() {
        return target;
    }

    public EventTarget getCurrentTarget() {
        return currentTarget;
    }

    public short getEventPhase() {
        return eventPhase;
    }

    public boolean isDefaultPrevented() {
        return defaultPrevented;
    }

    public long getTimeStamp() {
        return timeStamp;
    }

    public void preventDefault() {
        if (cancelable) {
            defaultPrevented = true;
        }
    }

    public void stopPropagation() {
        stopPropagation = true;
    }

    public void stopImmediatePropagation() {
        stopImmediatePropagation = true;
        stopPropagation = true;
    }

    // ---- dispatch 内部用（NodeImpl から使う） ----

    boolean isStopPropagation() {
        return stopPropagation;
    }

    boolean isStopImmediatePropagation() {
        return stopImmediatePropagation;
    }

    boolean isDispatching() {
        return dispatching;
    }

    void beginDispatch(EventTarget target) {
        this.target = target;
        this.dispatching = true;
        this.eventPhase = NONE;
        // 再 dispatch に備えて伝播停止フラグを解除する（DOM Standard）。
        // defaultPrevented はリセットしない
        this.stopPropagation = false;
        this.stopImmediatePropagation = false;
    }

    void setCurrent(EventTarget currentTarget, short phase) {
        this.currentTarget = currentTarget;
        this.eventPhase = phase;
    }

    void endDispatch() {
        this.currentTarget = null;
        this.eventPhase = NONE;
        this.dispatching = false;
    }
}
