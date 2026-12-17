package com.github.jbk.core;

import java.net.URI;
import java.util.Optional;

/**
 * Host に公開する Page の Facade（仕様書 3.5）。
 *
 * <p>内部の Page 本体や PageContext は Host へ公開しない。
 * Host がページに対して行える操作は、このインターフェースに限定される。</p>
 *
 * <p>すべてのロード処理は Runtime スレッド上で非同期に実行される。
 * 状態の変化は {@link #getState()} で確認する。</p>
 */
public interface JbkPage {

    /**
     * HTML 文字列をロードする。
     *
     * @param html HTML ソース（null 不可）
     */
    void load(String html);

    /**
     * URI からコンテンツをロードする。
     * Phase 1 では {@code file:} と {@code http(s):} の読み込みに対応する。
     * ネットワーク制御の本格対応は後のフェーズで行う。
     *
     * @param uri ロード先（null 不可）
     */
    void load(URI uri);

    /** 最後にロードした内容を再ロードする。未ロードの場合は何もしない。 */
    void reload();

    /**
     * ページを破棄し、関連リソース（JavaScript エンジン等）を解放する。
     * 破棄後の操作は {@link IllegalStateException} になる。
     */
    void dispose();

    /** 現在のページ状態を返す。 */
    PageState getState();

    /** 現在のロケーション。URI ロードの場合のみ値を持つ。 */
    Optional<URI> getLocation();

    /**
     * 表示サイズの変更を Runtime に通知する（ResizeEvent として処理される）。
     *
     * @param width  新しい幅（0 以上）
     * @param height 新しい高さ（0 以上）
     */
    void resize(int width, int height);
}
