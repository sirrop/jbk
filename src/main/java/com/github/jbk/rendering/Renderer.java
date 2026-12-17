package com.github.jbk.rendering;

/**
 * 描画処理を担当する抽象インターフェース（仕様書 4.3）。
 *
 * <p>具体的な UI フレームワークには依存しない。
 * 実際の描画は Host 側の実装が {@link DisplayList} を解釈して行う。</p>
 *
 * <p>render は原則として Runtime スレッドから呼ばれる。
 * GUI フレームワークが特定スレッドでの描画を要求する場合は、
 * Host 側の Renderer 実装が自スレッドへの転送を行うこと。</p>
 */
public interface Renderer {

    /**
     * DisplayList を Canvas へ描画する。
     *
     * @param canvas      描画対象
     * @param displayList 描画命令の列
     */
    void render(Canvas canvas, DisplayList displayList);

    /** 何も描画しない Renderer。Host が描画を必要としない場合のデフォルト。 */
    Renderer NO_OP = (canvas, displayList) -> {
    };
}
