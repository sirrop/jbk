/**
 * JBK の GraalJS アダプタ（Phase 4）。
 * 本体（com.github.jbk）とは別モジュールとして提供し、
 * GraalVM への依存はこのモジュールに閉じる。
 */
module com.github.jbk.javascript.graaljs {
    requires com.github.jbk;
    requires org.graalvm.polyglot;

    exports com.github.jbk.javascript.graaljs;
}
