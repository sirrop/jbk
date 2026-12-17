package com.github.jbk.javascript.graaljs;

import com.github.jbk.dom.Event;
import org.graalvm.polyglot.HostAccess;

/**
 * DOM Event の JavaScript バインディング（Phase 5）。
 * JS 側ではブートストラップの wrapEvent がプロパティ形式に変換する。
 */
public final class JsEvent {

    private final GraalJavaScriptEngine engine;
    private final Event event;

    JsEvent(GraalJavaScriptEngine engine, Event event) {
        this.engine = engine;
        this.event = event;
    }

    Event event() {
        return event;
    }

    @HostAccess.Export
    public String getType() {
        return event.getType();
    }

    @HostAccess.Export
    public Object getTarget() {
        return engine.wrapTarget(event.getTarget());
    }

    @HostAccess.Export
    public Object getCurrentTarget() {
        return engine.wrapTarget(event.getCurrentTarget());
    }

    @HostAccess.Export
    public int getEventPhase() {
        return event.getEventPhase();
    }

    @HostAccess.Export
    public boolean getBubbles() {
        return event.getBubbles();
    }

    @HostAccess.Export
    public boolean getCancelable() {
        return event.getCancelable();
    }

    @HostAccess.Export
    public boolean getDefaultPrevented() {
        return event.isDefaultPrevented();
    }

    @HostAccess.Export
    public Object getClientX() {
        return event instanceof com.github.jbk.dom.MouseEvent mouse ? mouse.getClientX() : null;
    }

    @HostAccess.Export
    public Object getClientY() {
        return event instanceof com.github.jbk.dom.MouseEvent mouse ? mouse.getClientY() : null;
    }

    @HostAccess.Export
    public Object getButton() {
        return event instanceof com.github.jbk.dom.MouseEvent mouse ? mouse.getButton() : null;
    }

    @HostAccess.Export
    public Object getKey() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard ? keyboard.getKey() : null;
    }

    @HostAccess.Export
    public Object getCode() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard ? keyboard.getCode() : null;
    }

    @HostAccess.Export
    public boolean getCtrlKey() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard && keyboard.getCtrlKey();
    }

    @HostAccess.Export
    public boolean getAltKey() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard && keyboard.getAltKey();
    }

    @HostAccess.Export
    public boolean getShiftKey() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard && keyboard.getShiftKey();
    }

    @HostAccess.Export
    public boolean getMetaKey() {
        return event instanceof com.github.jbk.dom.KeyboardEvent keyboard && keyboard.getMetaKey();
    }

    @HostAccess.Export
    public void preventDefault() {
        event.preventDefault();
    }

    @HostAccess.Export
    public void stopPropagation() {
        event.stopPropagation();
    }

    @HostAccess.Export
    public void stopImmediatePropagation() {
        event.stopImmediatePropagation();
    }
}
