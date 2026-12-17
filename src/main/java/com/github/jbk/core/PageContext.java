package com.github.jbk.core;

import com.github.jbk.dom.Document;
import com.github.jbk.javascript.JavaScriptEngine;
import com.github.jbk.javascript.JsHostBridge;

import java.net.URI;
import java.util.Optional;

/**
 * Page に関連する実行環境（仕様書 3.4）。
 *
 * <p>Document、JavaScript Realm、ページ固有の状態を保持する。
 * 将来的な複数ページや iframe への拡張を妨げないよう、
 * 状態はすべて Page 単位で分離する（初期実装は単一 Page 前提でよい）。</p>
 *
 * <p>このクラスは JavaScript バインディング等の SPI 実装が参照するものであり、
 * Host へは {@link JbkPage} 経由でのみ間接的に公開される。
 * 変更系メソッドはパッケージ内（Runtime スレッド）専用である。</p>
 */
public final class PageContext {

    private Document document;
    private JavaScriptEngine javaScriptEngine;
    private JsHostBridge jsHostBridge;
    private String sourceHtml;
    private URI location;
    private int width;
    private int height;

    PageContext(int width, int height) {
        this.width = width;
        this.height = height;
    }

    /** 現在の Document。HTML パーサー実装（Phase 2）までは null のことがある。 */
    public Document getDocument() {
        return document;
    }

    /** この Page の JavaScript エンジン。未生成なら empty。 */
    public Optional<JavaScriptEngine> getJavaScriptEngine() {
        return Optional.ofNullable(javaScriptEngine);
    }

    /** JavaScript エンジン向けのホストブリッジ（Phase 5）。未設定なら empty。 */
    public Optional<JsHostBridge> getJsHostBridge() {
        return Optional.ofNullable(jsHostBridge);
    }

    /** 最後にロードされた HTML ソース。 */
    public Optional<String> getSourceHtml() {
        return Optional.ofNullable(sourceHtml);
    }

    public Optional<URI> getLocation() {
        return Optional.ofNullable(location);
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    // ---- Runtime スレッド専用の変更系（package-private） ----

    void setDocument(Document document) {
        this.document = document;
    }

    void setJavaScriptEngine(JavaScriptEngine engine) {
        this.javaScriptEngine = engine;
    }

    void setJsHostBridge(JsHostBridge bridge) {
        this.jsHostBridge = bridge;
    }

    void setSourceHtml(String sourceHtml) {
        this.sourceHtml = sourceHtml;
    }

    void setLocation(URI location) {
        this.location = location;
    }

    void setSize(int width, int height) {
        this.width = width;
        this.height = height;
    }
}
