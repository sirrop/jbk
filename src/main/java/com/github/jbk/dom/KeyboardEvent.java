package com.github.jbk.dom;

/**
 * DOM KeyboardEvent（Phase 5 Step 6 の部分実装）。
 * key と修飾キーを持ち、code は Host 側に情報がないため空文字。
 * relatedTarget 等は未対応。
 */
public class KeyboardEvent extends Event {

    private final String key;
    private final boolean ctrlKey;
    private final boolean altKey;
    private final boolean shiftKey;
    private final boolean metaKey;

    public KeyboardEvent(String type, boolean bubbles, boolean cancelable, String key,
                           boolean ctrlKey, boolean altKey, boolean shiftKey, boolean metaKey) {
        super(type, bubbles, cancelable);
        this.key = key == null ? "" : key;
        this.ctrlKey = ctrlKey;
        this.altKey = altKey;
        this.shiftKey = shiftKey;
        this.metaKey = metaKey;
    }

    public String getKey() {
        return key;
    }

    /** Host 入力には code が含まれないため常に空文字（未実装）。 */
    public String getCode() {
        return "";
    }

    public boolean getCtrlKey() {
        return ctrlKey;
    }

    public boolean getAltKey() {
        return altKey;
    }

    public boolean getShiftKey() {
        return shiftKey;
    }

    public boolean getMetaKey() {
        return metaKey;
    }
}
