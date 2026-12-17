package com.github.jbk.core;

/**
 * Page のロード状態。Host は {@link JbkPage#getState()} 経由で取得する。
 */
public enum PageState {
    /** 生成直後。まだ何もロードしていない。 */
    CREATED,
    /** ロード処理中（Runtime スレッド上で処理されている）。 */
    LOADING,
    /** ロード完了。コンテンツが保持されている。 */
    READY,
    /** ロードに失敗した。 */
    FAILED,
    /** 破棄済み。これ以降の操作は例外になる。 */
    DISPOSED
}
