package com.github.jbk.rendering;

/**
 * 描画対象を抽象化するインターフェース（仕様書 4.2）。
 *
 * <p>JavaFX、Swing、独自 Canvas など、異なる描画環境への接続点となる。
 * Canvas は DI によって Runtime に注入される。
 * Canvas はイベントキューの責務を持たない。</p>
 *
 * <p>実際の描画命令は {@link Renderer} が {@link DisplayList} を通じて受け取る。
 * Canvas 自体はサイズと再描画要求だけを担う。</p>
 */
public interface Canvas {

    int getWidth();

    int getHeight();

    /** 再描画が必要であることを Host の描画環境へ通知する。 */
    void invalidate();
}
