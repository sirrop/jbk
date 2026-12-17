package com.github.jbk.core;

/**
 * Runtime のライフサイクル状態（仕様書 3.2）。
 *
 * <pre>
 * CREATED
 *    |
 *    v
 * RUNNING &lt;----&gt; PAUSED
 *    |
 *    v
 * STOPPING
 *    |
 *    v
 * TERMINATED
 * </pre>
 *
 * 致命的な例外による終了は {@link #FAILED} とする。
 * TERMINATED / FAILED から RUNNING へは遷移できない。
 * 再起動が必要な場合は新しい Runtime インスタンスを生成すること。
 */
public enum RuntimeState {
    CREATED,
    RUNNING,
    PAUSED,
    STOPPING,
    TERMINATED,
    FAILED
}
