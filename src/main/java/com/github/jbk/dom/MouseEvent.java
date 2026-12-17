package com.github.jbk.dom;

/**
 * DOM MouseEvent（Phase 5 Step 5 の部分実装）。
 * 座標とボタンのみを持ち、関連ターゲットや修飾キーは未対応。
 */
public class MouseEvent extends Event {

    private final int clientX;
    private final int clientY;
    private final int button;

    public MouseEvent(String type, boolean bubbles, boolean cancelable,
                      int clientX, int clientY, int button) {
        super(type, bubbles, cancelable);
        this.clientX = clientX;
        this.clientY = clientY;
        this.button = button;
    }

    public int getClientX() {
        return clientX;
    }

    public int getClientY() {
        return clientY;
    }

    public int getButton() {
        return button;
    }
}
