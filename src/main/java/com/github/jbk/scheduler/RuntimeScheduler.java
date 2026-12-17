package com.github.jbk.scheduler;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.DelayQueue;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Runtime のイベントループと協調する Scheduler の実装。
 *
 * <p>タスク自体は専用スレッドでは実行しない。期限が来たタスクを
 * イベントループが {@link #drainDueTasks()} で取り出し、
 * Runtime スレッド上で実行する。これにより DOM 操作や
 * JavaScript 実行のスレッドが Runtime スレッドに一本化される。</p>
 *
 * <p>このクラスは Runtime 内部の実装であり、Host が直接使うものではない。</p>
 */
public final class RuntimeScheduler implements Scheduler {

    private static final class ScheduledTask implements Delayed, Cancellable {
        private final Runnable task;
        private final long deadlineNanos;
        private final long sequence;
        private volatile boolean cancelled = false;

        ScheduledTask(Runnable task, long deadlineNanos, long sequence) {
            this.task = task;
            this.deadlineNanos = deadlineNanos;
            this.sequence = sequence;
        }

        @Override
        public long getDelay(TimeUnit unit) {
            return unit.convert(deadlineNanos - System.nanoTime(), TimeUnit.NANOSECONDS);
        }

        @Override
        public int compareTo(Delayed other) {
            if (other == this) return 0;
            long diff = getDelay(TimeUnit.NANOSECONDS) - other.getDelay(TimeUnit.NANOSECONDS);
            if (diff != 0) return diff < 0 ? -1 : 1;
            return Long.compare(sequence, ((ScheduledTask) other).sequence);
        }

        @Override
        public boolean cancel() {
            if (cancelled) return false;
            cancelled = true;
            return true;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }
    }

    private final DelayQueue<ScheduledTask> queue = new DelayQueue<>();
    private final AtomicLong sequence = new AtomicLong();
    /** schedule と shutdown の競合を防ぐロック。 */
    private final Object lock = new Object();
    private boolean shutdown = false;
    private volatile Runnable wakeupListener;

    /** タスクがスケジュールされたときに呼ばれる起床コールバックを設定する。 */
    public void setWakeupListener(Runnable listener) {
        this.wakeupListener = listener;
    }

    @Override
    public Cancellable schedule(Runnable task, Duration delay) {
        Objects.requireNonNull(task, "task");
        Objects.requireNonNull(delay, "delay");
        ScheduledTask scheduled;
        synchronized (lock) {
            if (shutdown) {
                throw new IllegalStateException("Scheduler is shut down");
            }
            long deadline = System.nanoTime() + Math.max(0, delay.toNanos());
            scheduled = new ScheduledTask(task, deadline, sequence.getAndIncrement());
            queue.put(scheduled);
        }
        Runnable listener = wakeupListener;
        if (listener != null) {
            listener.run();
        }
        return scheduled;
    }

    /** 期限が到来したタスクをすべて取り出す（イベントループ専用）。 */
    public List<Runnable> drainDueTasks() {
        List<Runnable> due = new ArrayList<>();
        ScheduledTask next;
        while ((next = queue.poll()) != null) {
            if (!next.isCancelled()) {
                due.add(next.task);
            }
        }
        return due;
    }

    /** 次のタスクまでの待ち時間（ミリ秒）。タスクがなければ defaultMs。 */
    public long millisUntilNextTask(long defaultMs) {
        ScheduledTask next = queue.peek();
        if (next == null) return defaultMs;
        return Math.max(0, next.getDelay(TimeUnit.MILLISECONDS));
    }

    /** 停止する。以降の schedule は例外になり、未実行タスクは破棄される。 */
    public void shutdown() {
        synchronized (lock) {
            shutdown = true;
            queue.clear();
        }
    }

    public boolean isShutdown() {
        synchronized (lock) {
            return shutdown;
        }
    }
}
