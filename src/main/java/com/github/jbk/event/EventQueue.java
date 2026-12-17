package com.github.jbk.event;

import java.util.Objects;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Runtime が保持するイベントキュー（仕様書 5.1）。
 *
 * <p>スレッドセーフであり、Host は任意のスレッドからイベントを投入できる。
 * ただし、イベントの処理（DOM 操作・JavaScript 実行）は
 * Runtime スレッド上でのみ行われる。任意スレッドから DOM を
 * 直接操作できるという意味ではない。</p>
 *
 * <p>Canvas はイベントキューの責務を持たない（仕様書 4.4）。
 * 入力イベントの投入先はこのキューである。</p>
 */
public final class EventQueue {

    private final BlockingQueue<Event> queue = new LinkedBlockingQueue<>();
    /** closed の確認と投入を原子的にするためのロック。 */
    private final Object lock = new Object();
    private boolean closed = false;

    /**
     * イベントを投入する。Runtime 停止（close）後の投入は例外になる。
     * close と競合しても、閉鎖後にイベントが投入されることはない。
     *
     * @return 投入できた場合は true
     */
    public boolean offer(Event event) {
        Objects.requireNonNull(event, "event");
        synchronized (lock) {
            if (closed) {
                throw new IllegalStateException("EventQueue is closed");
            }
            return queue.offer(event);
        }
    }

    /** イベントを最大で timeout まで待って取り出す。なければ null。 */
    public Event poll(long timeout, TimeUnit unit) throws InterruptedException {
        return queue.poll(timeout, unit);
    }

    /** キューを閉じる。以降の投入は例外になる。 */
    public void close() {
        synchronized (lock) {
            closed = true;
        }
    }

    public boolean isClosed() {
        synchronized (lock) {
            return closed;
        }
    }

    public int size() {
        return queue.size();
    }
}
