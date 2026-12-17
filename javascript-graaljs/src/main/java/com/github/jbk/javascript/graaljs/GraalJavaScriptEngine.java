package com.github.jbk.javascript.graaljs;

import com.github.jbk.core.PageContext;
import com.github.jbk.dom.Document;
import com.github.jbk.dom.Element;
import com.github.jbk.dom.Node;
import com.github.jbk.javascript.JavaScriptEngine;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * GraalJS アダプタ（Phase 4）。
 *
 * <p>PageContext ごとに GraalVM Context を 1 つ生成し、それを Realm とする。
 * 権限は最小化する: HostAccess は EXPLICIT（{@code @HostAccess.Export} の
 * メンバーだけが触れる）、クラス検索は禁止、IO はなし、スレッド生成は禁止。
 * DOM へは {@link JsNode} / {@link JsElement} / {@link JsDocument} の
 * ラッパー経由でのみアクセスできる。</p>
 *
 * <p>ライフサイクル（Phase 4 計画の設計条件）:</p>
 * <ul>
 *   <li>Page の dispose で {@link #close()} が呼ばれ、Context は確実に閉じられる</li>
 *   <li>閉じた後の評価・Proxy アクセスは IllegalStateException で明示的に失敗する</li>
 *   <li>ラッパーは同一 Node に対して同一インスタンスを返し、JS 側の同一性を保つ</li>
 * </ul>
 *
 * <p>実行は Runtime スレッド前提だが、直接呼び出しに備えて評価系は同期する。</p>
 */
public final class GraalJavaScriptEngine implements JavaScriptEngine {

    private final Consumer<String> consoleListener;
    private final Object lock = new Object();
    private final WeakHashMap<Node, JsNode> wrapperCache = new WeakHashMap<>();

    private Context context;
    private PageContext pageContext;
    private JsDocument jsDocument;
    private volatile boolean closed;

    GraalJavaScriptEngine(Consumer<String> consoleListener) {
        this.consoleListener = consoleListener;
    }

    /**
     * DOM バインディングのファサード定義。
     * ホストラッパー（メソッド形式）を、Web 標準のプロパティ形式 API へ変換する。
     * ラッパーの同一性は WeakMap で保持し、=== 比較が成り立つようにする。
     */
    private static final String BOOTSTRAP_JS = """
            (function () {
              const hostDoc = globalThis.__jbk_document__;
              // ホストオブジェクトは WeakMap のキーにできないため通常の Map を使う
              // （キャッシュの寿命は Realm = Page の寿命に一致する）
              const cache = new Map();
              function wrapAll(list) {
                const out = [];
                for (let i = 0; i < list.length; i++) out.push(wrapNode(list[i]));
                return out;
              }
              function wrapNode(h) {
                if (h === null || h === undefined) return null;
                let w = cache.get(h);
                if (w) return w;
                w = {
                  get nodeType() { return h.getNodeType(); },
                  get nodeName() { return h.getNodeName(); },
                  get parentNode() { return wrapNode(h.getParentNode()); },
                  get childNodes() { return wrapAll(h.getChildNodes()); },
                  get textContent() { return h.getTextContent(); },
                  set textContent(v) { h.setTextContent(String(v)); },
                  appendChild(child) { return wrapNode(h.appendChild(child.__host)); },
                  removeChild(child) { return wrapNode(h.removeChild(child.__host)); },
                  hasChildNodes() { return h.hasChildNodes(); },
                };
                Object.defineProperty(w, '__host', { value: h });
                if (typeof h.getTagName === 'function') {
                  Object.defineProperties(w, {
                    tagName: { get() { return h.getTagName(); } },
                    id: { get() { return h.getId(); }, set(v) { h.setId(String(v)); } },
                    className: { get() { return h.getClassName(); }, set(v) { h.setClassName(String(v)); } },
                  });
                  w.getAttribute = function (n) { return h.getAttribute(n); };
                  w.setAttribute = function (n, v) { h.setAttribute(n, String(v)); };
                  w.hasAttribute = function (n) { return h.hasAttribute(n); };
                  w.removeAttribute = function (n) { h.removeAttribute(n); };
                  w.querySelector = function (s) { return wrapNode(h.querySelector(s)); };
                  w.querySelectorAll = function (s) { return wrapAll(h.querySelectorAll(s)); };
                }
                cache.set(h, w);
                return w;
              }
              globalThis.document = {
                createElement(t) { return wrapNode(hostDoc.createElement(t)); },
                createTextNode(t) { return wrapNode(hostDoc.createTextNode(t)); },
                get documentElement() { return wrapNode(hostDoc.getDocumentElement()); },
                get body() { return wrapNode(hostDoc.getBody()); },
                getElementById(id) { return wrapNode(hostDoc.getElementById(id)); },
                querySelector(s) { return wrapNode(hostDoc.querySelector(s)); },
                querySelectorAll(s) { return wrapAll(hostDoc.querySelectorAll(s)); },
              };
            })();
            """;

    @Override
    public void initialize(PageContext context) {
        synchronized (lock) {
            if (this.context != null) {
                throw new IllegalStateException("Engine is already initialized");
            }
            this.pageContext = context;
            this.context = Context.newBuilder("js")
                    .allowHostAccess(HostAccess.EXPLICIT)
                    .allowHostClassLookup(className -> false)
                    .allowIO(org.graalvm.polyglot.io.IOAccess.NONE)
                    .allowCreateThread(false)
                    .allowNativeAccess(false)
                    .option("engine.WarnInterpreterOnly", "false")
                    .build();
            this.jsDocument = new JsDocument(this, context);
            Value bindings = this.context.getBindings("js");
            bindings.putMember("__jbk_document__", jsDocument);
            bindings.putMember("console", new JsConsole(this, consoleListener));
            // window はグローバル自身を指す（Web の慣例に合わせる最小限の形）
            this.context.eval("js", "globalThis.window = globalThis;");
            // HostAccess はメソッド名でしかメンバーを公開しないため、
            // プロパティ形式（document.body、el.textContent 等）の DOM API は
            // ブートストラップ JS でファサードとして定義する
            this.context.eval("js", BOOTSTRAP_JS);
            bindings.removeMember("__jbk_document__");
        }
    }

    @Override
    public Object evaluate(String source) {
        synchronized (lock) {
            checkRealmOpen();
            Value result = context.eval("js", source);
            return convert(result);
        }
    }

    @Override
    public void execute(String source) {
        synchronized (lock) {
            checkRealmOpen();
            context.eval("js", source);
        }
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (closed) return;
            closed = true;
            if (context != null) {
                context.close(true);
                context = null;
            }
            wrapperCache.clear();
        }
    }

    /** Realm が開いていることを確認する。閉じていれば明示的に失敗する。 */
    void checkRealmOpen() {
        if (closed || context == null) {
            throw new IllegalStateException("JavaScript realm is closed");
        }
    }

    /** Node に対応するラッパーを返す。同一 Node には同一ラッパーを返す。 */
    JsNode wrap(Node node) {
        if (node instanceof Document) {
            throw new IllegalArgumentException("Document is wrapped by JsDocument, not JsNode");
        }
        synchronized (lock) {
            JsNode cached = wrapperCache.get(node);
            if (cached != null) return cached;
            JsNode wrapper = node instanceof Element element
                    ? new JsElement(this, element)
                    : new JsNode(this, node);
            wrapperCache.put(node, wrapper);
            return wrapper;
        }
    }

    private Object convert(Value value) {
        if (value == null || value.isNull()) return null;
        if (value.isBoolean()) return value.asBoolean();
        if (value.isString()) return value.asString();
        if (value.isNumber()) {
            // JS の数値は double。整数値は Long として返す
            double d = value.asDouble();
            if (d == Math.rint(d) && Math.abs(d) <= 9007199254740992.0) {
                return (long) d;
            }
            return d;
        }
        if (value.isHostObject()) return value.asHostObject();
        // オブジェクト・配列・関数などは文字列表現を返す（MVP の範囲）
        return value.toString();
    }
}
