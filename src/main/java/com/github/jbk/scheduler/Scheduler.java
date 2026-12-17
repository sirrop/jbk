package com.github.jbk.scheduler;

import java.time.Duration;

/**
 * タイマーや非同期処理を管理するスケジューラ（仕様書 5.2）。
 *
 * <p>スケジュールされたタスクは Runtime スレッド上で実行される。
 * I/O などの別スレッド処理の完了結果も、最終的にはこの機構または
 * EventQueue を通じて Runtime スレッドへ戻される。</p>
 */
public interface Scheduler {

    /** キャンセル可能なスケジュール済みタスクのハンドル。 */
    interface Cancellable {
        /** まだ実行されていなければ取り消す。 */
        boolean cancel();

        boolean isCancelled();
    }

    /**
     * delay 経過後に Runtime スレッド上で task を実行する。
     *
     * @param task  実行するタスク
     * @param delay 遅延（0 以下は即時）
     * @return キャンセル用ハンドル
     */
    Cancellable schedule(Runnable task, Duration delay);
}
