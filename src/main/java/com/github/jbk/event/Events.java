package com.github.jbk.event;

import java.util.Map;

/**
 * 標準イベントの定義（仕様書 5.1 の想定イベント）。
 * 座標・キーなどの詳細は record のコンポーネントとして保持する。
 */
public final class Events {

    private Events() {
    }

    /** マウスイベント。action は "mouse-down" / "mouse-up" / "mouse-move" / "mouse-click" 等。 */
    public record MouseEvent(String type, int x, int y, int button) implements Event {
        public MouseEvent {
            if (type == null || type.isBlank()) type = "mouse-event";
        }

        public static MouseEvent click(int x, int y, int button) {
            return new MouseEvent("mouse-click", x, y, button);
        }
    }

    /** キーボードイベント。action は "key-down" / "key-up" / "key-press" 等。 */
    public record KeyboardEvent(String type, String key, String text, boolean ctrl, boolean alt,
                                boolean shift, boolean meta) implements Event {
        public KeyboardEvent {
            if (type == null || type.isBlank()) type = "key-press";
        }

        public static KeyboardEvent press(String key) {
            return new KeyboardEvent("key-press", key, key, false, false, false, false);
        }
    }

    /** サイズ変更イベント。 */
    public record ResizeEvent(int width, int height) implements Event {
        @Override
        public String type() {
            return "resize";
        }
    }

    /** スケジューラから発火するタイマーイベント。 */
    public record TimerEvent(String timerId) implements Event {
        @Override
        public String type() {
            return "timer";
        }
    }

    /** Host や拡張が自由に使えるカスタムイベント。 */
    public record CustomEvent(String type, Map<String, Object> data) implements Event {
        public CustomEvent {
            if (type == null || type.isBlank()) {
                throw new IllegalArgumentException("type must not be blank");
            }
            data = data == null ? Map.of() : Map.copyOf(data);
        }
    }
}
