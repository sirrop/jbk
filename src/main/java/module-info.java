/**
 * Java Browser Kit (JBK) — JVM 上で動作する汎用 Web ランタイム。
 *
 * <p>Host に公開するのは core（Facade と構成）、event、rendering のみ。
 * dom は JavaScript バインディング等の SPI 向け、javascript / scheduler は
 * エンジン差し替えのための SPI として公開する。
 * Page 本体などの内部実装は公開しない。</p>
 */
module com.github.jbk {
    exports com.github.jbk.core;
    exports com.github.jbk.event;
    exports com.github.jbk.rendering;
    exports com.github.jbk.dom;
    exports com.github.jbk.html.tokenizer;
    exports com.github.jbk.html.parser;
    exports com.github.jbk.css.selector;
    exports com.github.jbk.javascript;
    exports com.github.jbk.scheduler;
    exports com.github.jbk.utils;
}
