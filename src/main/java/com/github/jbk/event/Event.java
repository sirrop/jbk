package com.github.jbk.event;

/**
 * JBK のイベントの共通インターフェース（仕様書 5）。
 *
 * <p>Host からの入力イベントも、Runtime 内部のイベントも、
 * すべてこの形式で EventQueue に投入され、Runtime スレッド上で処理される。</p>
 */
public interface Event {

    /** イベント種別を表す名前（例: "mouse-down", "key-press", "resize"）。 */
    String type();
}
