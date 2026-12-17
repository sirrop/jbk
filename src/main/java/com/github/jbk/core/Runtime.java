package com.github.jbk.core;

import com.github.jbk.event.Event;
import com.github.jbk.event.EventQueue;
import com.github.jbk.rendering.Canvas;
import com.github.jbk.scheduler.RuntimeScheduler;
import com.github.jbk.scheduler.Scheduler;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * JBK の実行基盤（仕様書 3.1）。
 *
 * <p>Runtime は Host から独立して動作し、自身のイベントループを
 * 専用スレッド（Runtime スレッド）で管理する。Host が毎回内部処理を
 * 呼び出さなければ動かない設計にはなっていない。</p>
 *
 * <p>保持するサービス:</p>
 * <ul>
 *   <li>Canvas / Renderer（構成経由で DI）</li>
 *   <li>EventQueue（入力イベントの投入先として公開）</li>
 *   <li>Scheduler（内部。タスクは Runtime スレッドで実行）</li>
 *   <li>JavaScriptEngineFactory（構成経由で DI）</li>
 * </ul>
 *
 * <p>内部サービスを Host に直接公開しない。Host が触れるのは
 * {@link #eventQueue()}、{@link #createPage()}、ライフサイクル操作のみ。</p>
 *
 * <p>スレッドモデル（仕様書 11）: DOM 操作、JavaScript 実行、
 * イベント処理は原則として Runtime スレッド上で行う。</p>
 */
public final class Runtime {

    /** スケジューラからイベントループを起こすための内部イベント。Host には配送しない。 */
    private static final class WakeupEvent implements Event {
        @Override
        public String type() {
            return "jbk-internal-wakeup";
        }
    }

    private final RuntimeConfiguration configuration;
    private final EventQueue eventQueue = new EventQueue();
    private final RuntimeScheduler scheduler = new RuntimeScheduler();
    private final BlockingQueue<Runnable> taskQueue = new LinkedBlockingQueue<>();
    private final Set<Page> pages = ConcurrentHashMap.newKeySet();
    /** 入力イベントの配送先（最後に生成された未破棄の Page）。複数 Page のフォーカス管理は未実装。 */
    private volatile Page activePage;
    /** 生成順の Page 一覧。アクティブ Page の復旧（Issue #16）に使う。 */
    private final java.util.List<Page> pageCreationOrder = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** ネットワーク等のブロッキング I/O 専用（Runtime スレッドを占有しない）。 */
    private final java.util.concurrent.ExecutorService ioExecutor;

    private final Object stateLock = new Object();
    private volatile RuntimeState state = RuntimeState.CREATED;
    private Thread loopThread;

    public Runtime(RuntimeConfiguration configuration) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.ioExecutor = java.util.concurrent.Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, configuration.getName() + "-io");
            thread.setDaemon(true);
            return thread;
        });
        // スケジューリングされたらイベントループを明示的に起床させる
        scheduler.setWakeupListener(() -> {
            try {
                eventQueue.offer(new WakeupEvent());
            } catch (IllegalStateException ignored) {
                // 停止処理中は起床イベントを破棄する
            }
        });
    }

    // ---------------------------------------------------------------
    // ライフサイクル
    // ---------------------------------------------------------------

    /**
     * Runtime を起動し、イベントループを開始する。
     * CREATED からのみ起動できる。TERMINATED / FAILED からの再起動は不可。
     */
    public void start() {
        synchronized (stateLock) {
            if (state != RuntimeState.CREATED) {
                throw new IllegalStateException("Runtime can only be started from CREATED, but state is " + state);
            }
            state = RuntimeState.RUNNING;
            loopThread = new Thread(this::runLoop, configuration.getName());
            loopThread.setDaemon(true);
            loopThread.start();
        }
    }

    /** イベントループを一時停止する（RUNNING → PAUSED）。 */
    public void pause() {
        synchronized (stateLock) {
            if (state != RuntimeState.RUNNING) {
                throw new IllegalStateException("Runtime can only be paused from RUNNING, but state is " + state);
            }
            state = RuntimeState.PAUSED;
        }
    }

    /** 一時停止を解除する（PAUSED → RUNNING）。 */
    public void resume() {
        synchronized (stateLock) {
            if (state != RuntimeState.PAUSED) {
                throw new IllegalStateException("Runtime can only be resumed from PAUSED, but state is " + state);
            }
            state = RuntimeState.RUNNING;
            stateLock.notifyAll();
        }
    }

    /**
     * Runtime を停止し、関連リソースを解放する。
     * STOPPING 中は新規タスクを受け付けず、未実行タスクは破棄される。
     * Runtime スレッド自身から呼ばれた場合は、ループ終了後に TERMINATED になる。
     */
    public void stop() {
        Thread threadToJoin;
        synchronized (stateLock) {
            if (state == RuntimeState.TERMINATED || state == RuntimeState.FAILED
                    || state == RuntimeState.STOPPING) {
                return;
            }
            state = RuntimeState.STOPPING;
            stateLock.notifyAll();
            threadToJoin = loopThread;
        }
        cleanupResources();

        if (threadToJoin == null) {
            // 一度も start() されていない場合: ループは存在しないので即座に終了する
            synchronized (stateLock) {
                state = RuntimeState.TERMINATED;
            }
            return;
        }
        if (threadToJoin == Thread.currentThread()) {
            // Runtime スレッド自身からの停止: ループ終了時に finally で TERMINATED へ遷移する
            return;
        }
        threadToJoin.interrupt();
        try {
            threadToJoin.join(5_000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (threadToJoin.isAlive()) {
            // 停止を確認できないうちは TERMINATED と宣言しない
            reportError(new IllegalStateException(
                    "Runtime thread did not stop within the timeout; state remains STOPPING"));
            return;
        }
        synchronized (stateLock) {
            if (state == RuntimeState.STOPPING) {
                state = RuntimeState.TERMINATED;
            }
        }
    }

    public RuntimeState getState() {
        return state;
    }

    // ---------------------------------------------------------------
    // Host 向け公開 API
    // ---------------------------------------------------------------

    /**
     * 入力イベントの投入先（仕様書 4.4）。
     * Host はマウス・キーボード等の入力を JBK のイベント形式に変換し、
     * このキューへ投入する。投入は任意スレッドから行える。
     */
    public EventQueue eventQueue() {
        return eventQueue;
    }

    /**
     * 新しい Page を生成し、その Facade を返す。
     * Page 本体は返さない（仕様書 3.5）。
     * 初期実装では単一 Page を前提とするが、複数生成も妨げない。
     */
    public JbkPage createPage() {
        // 状態確認と生成を原子的に行う（停止処理との競合対策）
        synchronized (stateLock) {
            if (state == RuntimeState.STOPPING || state == RuntimeState.TERMINATED
                    || state == RuntimeState.FAILED) {
                throw new IllegalStateException("Runtime is not available: " + state);
            }
            Canvas canvas = configuration.getCanvas();
            Page page = new Page(this, new PageContext(canvas.getWidth(), canvas.getHeight()));
            pages.add(page);
            pageCreationOrder.add(page);
            activePage = page; // Step 5: 最後に生成された Page が入力の配送先
            return page.facade();
        }
    }

    // ---------------------------------------------------------------
    // Runtime 内部（package-private）
    // ---------------------------------------------------------------

    RuntimeConfiguration configuration() {
        return configuration;
    }

    Scheduler scheduler() {
        return scheduler;
    }

    /** ブロッキング I/O 用 Executor（Page のネットワーク取得が使用）。 */
    java.util.concurrent.ExecutorService ioExecutor() {
        return ioExecutor;
    }

    /** 内部タスクを Runtime スレッドで実行させる。STOPPING 以降は受け付けない。 */
    void enqueueTask(Runnable task) {
        // 状態確認と投入を原子的に行う（停止処理との競合対策:
        // 状態遷移も同じ stateLock で行われるため、停止後にタスクが
        // 静かに積まれることはない）
        synchronized (stateLock) {
            if (state == RuntimeState.STOPPING || state == RuntimeState.TERMINATED
                    || state == RuntimeState.FAILED) {
                throw new IllegalStateException("Runtime is stopping or terminated: " + state);
            }
            taskQueue.offer(Objects.requireNonNull(task, "task"));
        }
    }

    void unregisterPage(Page page) {
        pages.remove(page);
        pageCreationOrder.remove(page);
        if (activePage == page) {
            // 配送先を直近の未破棄 Page へ復旧する（Issue #16）
            activePage = pageCreationOrder.isEmpty()
                    ? null
                    : pageCreationOrder.get(pageCreationOrder.size() - 1);
        }
    }

    /** 回復可能なエラーを Host のエラーハンドラへ通知する。 */
    void reportError(Throwable error) {
        try {
            configuration.getErrorHandler().accept(error);
        } catch (RuntimeException ignored) {
            // エラーハンドラ自身の例外で Runtime を落とさない
        }
    }

    private void fail(Throwable error) {
        synchronized (stateLock) {
            if (state != RuntimeState.TERMINATED) {
                state = RuntimeState.FAILED;
            }
        }
        // 異常停止でも正常停止と同じリソース解放を通す
        cleanupResources();
        reportError(error);
    }

    /**
     * Runtime が保持するリソースの解放。冪等であり、
     * 正常停止（stop）と異常停止（fail）の双方から呼ばれる。
     */
    private void cleanupResources() {
        eventQueue.close();
        scheduler.shutdown();
        ioExecutor.shutdownNow();
    }

    // ---------------------------------------------------------------
    // イベントループ
    // ---------------------------------------------------------------

    /**
     * イベントループ本体（Runtime スレッド）。
     *
     * <ol>
     *   <li>キューからイベントを取得する</li>
     *   <li>イベント処理（ハンドラ）を実行する</li>
     *   <li>内部タスクと期限到来したスケジュール済みタスクを実行する</li>
     *   <li>次のタスクへ進む</li>
     * </ol>
     *
     * 無制限なビジーウェイトは行わず、EventQueue の poll と
     * スケジューラの次回期限に合わせた待ちでブロックする。
     * DOM / レイアウト / 描画の反映は Phase 2 以降でこのループに接続する。
     */
    private void runLoop() {
        try {
            while (true) {
                synchronized (stateLock) {
                    while (state == RuntimeState.PAUSED) {
                        stateLock.wait();
                    }
                    if (state == RuntimeState.STOPPING || state == RuntimeState.TERMINATED
                            || state == RuntimeState.FAILED) {
                        return;
                    }
                }

                long waitMs = Math.min(50, scheduler.millisUntilNextTask(50));
                Event event = eventQueue.poll(waitMs, TimeUnit.MILLISECONDS);
                if (event != null) {
                    dispatch(event);
                }

                Runnable task;
                while ((task = taskQueue.poll()) != null) {
                    runSafely(task);
                }
                for (Runnable due : scheduler.drainDueTasks()) {
                    runSafely(due);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // stop() からの interrupt は正常終了。それ以外もループを抜ける。
            if (state != RuntimeState.STOPPING) {
                fail(e);
            }
        } catch (Throwable e) {
            // RuntimeException だけでなく Error 系の異常終了も FAILED にする
            fail(e);
        } finally {
            cleanupResources();
            synchronized (stateLock) {
                if (state == RuntimeState.STOPPING) {
                    state = RuntimeState.TERMINATED;
                }
            }
            // ページの破棄と JS エンジンの解放
            for (Page page : List.copyOf(pages)) {
                try {
                    page.context().getJavaScriptEngine().ifPresent(engine -> {
                        try {
                            engine.close();
                        } catch (RuntimeException ignored) {
                        }
                    });
                } catch (RuntimeException ignored) {
                }
            }
            pages.clear();
            pageCreationOrder.clear();
            activePage = null;
        }
    }

    private void dispatch(Event event) {
        if (event instanceof WakeupEvent) {
            return; // 内部の起床イベントは Host へ配送しない
        }
        // Phase 5 Step 5: Mouse / Keyboard / Resize はアクティブ Page へも
        // 配送する（Page → Host の順）。Host ハンドラは従来どおり併存する
        if (event instanceof com.github.jbk.event.Events.MouseEvent
                || event instanceof com.github.jbk.event.Events.KeyboardEvent
                || event instanceof com.github.jbk.event.Events.ResizeEvent) {
            Page target = activePage;
            if (target != null) {
                try {
                    target.handleHostEvent(event);
                } catch (Throwable e) {
                    reportError(e);
                }
            }
        }
        try {
            configuration.getEventHandler().handle(event);
        } catch (Throwable e) {
            // ページ内処理のエラーで Runtime 全体を止めない（仕様書 12）
            reportError(e);
        }
    }

    private void runSafely(Runnable task) {
        try {
            task.run();
        } catch (Throwable e) {
            reportError(e);
        }
    }
}
