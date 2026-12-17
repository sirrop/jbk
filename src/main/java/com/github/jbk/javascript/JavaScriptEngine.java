package com.github.jbk.javascript;

import com.github.jbk.core.PageContext;

/**
 * JavaScript エンジンの抽象化（仕様書 8.2）。
 *
 * <p>JBK は JavaScript の言語仕様を独自実装しない。初期実装では
 * GraalJS 等の既存エンジンをアダプタ経由で利用する（Phase 4）。
 * 特定エンジンの型を DOM や Core の公開 API に持ち込んではならない。</p>
 *
 * <p>エンジンのインスタンスは Page 単位で生成され、
 * 実行は Runtime スレッド上で行われる前提とする。</p>
 */
public interface JavaScriptEngine {

    /** Page の実行環境（Realm）で初期化する。 */
    void initialize(PageContext context);

    /**
     * このエンジンが実際に JavaScript を実行できるか。
     * 未設定エンジン（UNAVAILABLE）は false を返し、
     * Page はスクリプト実行を静かにスキップする。
     */
    default boolean isAvailable() {
        return true;
    }

    /**
     * ソースを評価し、結果を返す。
     * 結果の型はバインディング層が Web 標準に沿って変換したものとする。
     */
    Object evaluate(String source);

    /** 戻り値を必要としないソースを実行する。 */
    void execute(String source);

    /** エンジンを閉じ、Realm のリソースを解放する。 */
    void close();
}
