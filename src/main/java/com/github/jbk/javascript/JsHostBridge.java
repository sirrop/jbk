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

    // ---- Fetch（Step 8） ----

    /** Fetch のリクエスト。メソッドは GET / HEAD のみ対応する。 */
    record FetchRequest(String url, String method) {
    }

    /**
     * Fetch の結果。error が非 null の場合はネットワークレベルの失敗
     * （Promise の reject 理由）。HTTP エラーステータスは成功として返す。
     */
    record FetchResult(int status, String statusText,
                       java.util.Map<String, String> headers, String body, String error) {

        public static FetchResult success(int status, String statusText,
                                          java.util.Map<String, String> headers, String body) {
            return new FetchResult(status, statusText, headers, body, null);
        }

        public static FetchResult failure(String error) {
            return new FetchResult(0, "", java.util.Map.of(), "", error);
        }

        public boolean isSuccess() {
            return error == null;
        }
    }

    /**
     * ネットワーク取得を I/O スレッドで実行し、完了を Runtime スレッドで
     * completion へ渡す。ロード世代が変わっていたら完了は破棄される。
     */
    void fetch(FetchRequest request, java.util.function.Consumer<FetchResult> completion);

    /** このブリッジが現行のロード世代のものかどうか。 */
    boolean isCurrentGeneration();
}
