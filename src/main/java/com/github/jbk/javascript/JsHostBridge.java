package com.github.jbk.javascript;

/**
 * JavaScript エンジンから Runtime の機能へアクセスするための SPI（Phase 5）。
 *
 * <p>アダプタは Scheduler や Page の内部に直接触れず、このブリッジ経由で
 * タイマー登録と再描画要求を行う。実装は Page が持ち、PageContext 経由で
 * エンジンへ渡される。</p>
 *
 * <p>ブリッジはロード世代ごとに作り直される。古い Realm のコールバックは
 * {@link #isCurrentGeneration()} が false を返すため、実装側で破棄される。</p>
 */
public interface JsHostBridge {

    /**
     * Runtime スレッドで delayMs 後に callback を実行する。
     * repeat が true の場合は cancelTimer まで繰り返す。
     *
     * @return タイマー ID（clearTimeout / clearInterval で使う数値）
     */
    long scheduleTimer(Runnable callback, long delayMs, boolean repeat);

    /** タイマーを取り消す。存在しない ID は無視する。 */
    void cancelTimer(long timerId);

    /**
     * 次のフレーム（描画直前）に callback を実行する（Step 7）。
     * 同一フレームに登録されたコールバックはまとめて実行される。
     *
     * @return requestAnimationFrame の ID
     */
    long requestAnimationFrame(Runnable callback);

    /** requestAnimationFrame を取り消す。存在しない ID は無視する。 */
    void cancelAnimationFrame(long frameId);

    /** 描画パイプラインの再実行を要求する。 */
    void requestRender();

    /** このブリッジが現行のロード世代のものかどうか。 */
    boolean isCurrentGeneration();
}
