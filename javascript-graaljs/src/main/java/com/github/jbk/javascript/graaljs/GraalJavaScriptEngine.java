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
    // 値がキーを強参照すると WeakHashMap のキーが回収されないため、
    // ラッパーは WeakReference で保持する（Issue #5）
    private final WeakHashMap<Node, java.lang.ref.WeakReference<JsNode>> wrapperCache = new WeakHashMap<>();
    // ノードごとの安定した ID。値は Node を参照しないため WeakHashMap が機能する。
    // JS 側ファサードの同一性はこの ID で管理する。
    private final WeakHashMap<Node, Long> bindingIds = new WeakHashMap<>();
    private long nextBindingId;

    private Context context;
    private PageContext pageContext;
    private JsDocument jsDocument;
    private volatile boolean closed;

    // ---- Phase 5: タイマーとイベントリスナーの登録台帳 ----
    // Realm の close 時にすべて解除し、破棄済み Realm の参照を残さない

    private final java.util.Map<Long, Value> timerCallbacks = new java.util.HashMap<>();
    private final java.util.List<JsListenerRegistration> jsListeners = new java.util.ArrayList<>();

    private record JsListenerRegistration(com.github.jbk.dom.Node node, String type,
                                          com.github.jbk.dom.EventListener wrapper,
                                          boolean capture, Value function) {
    }

    private com.github.jbk.javascript.JsHostBridge requireBridge() {
        checkRealmOpen();
        return pageContext.getJsHostBridge().orElseThrow(() ->
                new IllegalStateException("JsHostBridge is not available for this page"));
    }

    com.github.jbk.javascript.JsHostBridge requireBridgeForFetch() {
        return requireBridge();
    }

    java.util.Optional<java.net.URI> pageLocation() {
        return pageContext == null ? java.util.Optional.empty() : pageContext.getLocation();
    }

    boolean isClosed() {
        return closed;
    }

    long startTimer(Value callback, double delayMs, boolean repeat) {
        synchronized (lock) {
            checkRealmOpen();
            if (callback == null || !callback.canExecute()) {
                throw new IllegalArgumentException("Timer callback must be a function");
            }
            var bridge = requireBridge();
            long[] idHolder = new long[1];
            long id = bridge.scheduleTimer(() -> fireTimer(idHolder[0], repeat),
                    Math.max(0, (long) delayMs), repeat);
            idHolder[0] = id;
            timerCallbacks.put(id, callback);
            return id;
        }
    }

    private void fireTimer(long id, boolean repeat) {
        Value callback;
        synchronized (lock) {
            callback = timerCallbacks.get(id);
            if (!repeat) {
                timerCallbacks.remove(id);
            }
        }
        if (callback == null) return; // キャンセル済み
        callback.executeVoid();
    }

    // ---- requestAnimationFrame（Step 7） ----

    private final java.util.Map<Long, Value> animationFrameCallbacks = new java.util.HashMap<>();
    private final long realmStartNanos = System.nanoTime();

    long startAnimationFrame(Value callback) {
        synchronized (lock) {
            checkRealmOpen();
            if (callback == null || !callback.canExecute()) {
                throw new IllegalArgumentException("Animation frame callback must be a function");
            }
            var bridge = requireBridge();
            long[] idHolder = new long[1];
            long id = bridge.requestAnimationFrame(() -> fireAnimationFrame(idHolder[0]));
            idHolder[0] = id;
            animationFrameCallbacks.put(id, callback);
            return id;
        }
    }

    private void fireAnimationFrame(long id) {
        Value callback;
        synchronized (lock) {
            callback = animationFrameCallbacks.remove(id);
        }
        if (callback == null) return; // キャンセル済み
        // DOMHighResTimeStamp 相当: Realm 生成からの経過ミリ秒
        double timestamp = (System.nanoTime() - realmStartNanos) / 1_000_000.0;
        callback.execute(timestamp);
    }

    void stopAnimationFrame(long id) {
        synchronized (lock) {
            animationFrameCallbacks.remove(id);
            if (pageContext != null) {
                pageContext.getJsHostBridge().ifPresent(b -> b.cancelAnimationFrame(id));
            }
        }
    }

    void stopTimer(long id) {
        synchronized (lock) {
            timerCallbacks.remove(id);
            if (pageContext != null) {
                pageContext.getJsHostBridge().ifPresent(b -> b.cancelTimer(id));
            }
        }
    }

    void addJsListener(com.github.jbk.dom.Node node, String type, Value function, boolean capture) {
        synchronized (lock) {
            checkRealmOpen();
            if (function == null || !function.canExecute()) {
                throw new IllegalArgumentException("Event listener must be a function");
            }
            for (var reg : jsListeners) {
                if (reg.node() == node && reg.type().equals(type)
                        && reg.capture() == capture && reg.function().equals(function)) {
                    return; // 重複登録は無視
                }
            }
            com.github.jbk.dom.EventListener wrapper = event -> {
                JsEvent jsEvent = new JsEvent(this, event);
                try {
                    function.executeVoid(jsEvent);
                } catch (RuntimeException e) {
                    // リスナー例外は伝播を止めず、コンソールへ報告する
                    consoleListener.accept("error: " + e.getMessage());
                }
            };
            jsListeners.add(new JsListenerRegistration(node, type, wrapper, capture, function));
            node.addEventListener(type, wrapper, capture);
        }
    }

    void removeJsListener(com.github.jbk.dom.Node node, String type, Value function, boolean capture) {
        synchronized (lock) {
            jsListeners.removeIf(reg -> {
                boolean match = reg.node() == node && reg.type().equals(type)
                        && reg.capture() == capture && reg.function().equals(function);
                if (match) {
                    node.removeEventListener(type, reg.wrapper(), capture);
                }
                return match;
            });
        }
    }

    /** イベントの target / currentTarget を JS へ渡す形に変換する。 */
    Object wrapTarget(com.github.jbk.dom.EventTarget target) {
        if (target == null) return null;
        if (target instanceof Document) return jsDocument;
        if (target instanceof Node node) return wrap(node);
        return null;
    }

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
              const hostTimers = globalThis.__jbk_timers__;
              const hostRaf = globalThis.__jbk_raf__;
              const hostFetch = globalThis.__jbk_fetch__;
              const hostEvents = globalThis.__jbk_events__;
              // ファサードの同一性はホスト側の binding ID で管理し、
              // 到達不能になったファサードは WeakRef + FinalizationRegistry で
              // 保持し続けない（Issue #5）。未対応環境では強参照にフォールバックする。
              const cache = new Map();
              const registry = typeof FinalizationRegistry !== 'undefined'
                ? new FinalizationRegistry(function (id) {
                    // finalizer は非同期のため、同じ ID に新しいファサードが
                    // 再登録されている可能性がある。現在の WeakRef を確認し、
                    // 新しいファサードが生存していれば削除しない（Issue #9）
                    const ref = cache.get(id);
                    if (ref && !ref.deref()) cache.delete(id);
                  })
                : { register: function () {}, unregister: function () {} };
              function weakHold(w) {
                return typeof WeakRef !== 'undefined' ? new WeakRef(w) : { deref: function () { return w; } };
              }
              function wrapAll(list) {
                const out = [];
                for (let i = 0; i < list.length; i++) out.push(wrapNode(list[i]));
                return out;
              }
              function wrapTarget(t) {
                if (t === null || t === undefined) return null;
                if (t === hostDoc) return globalThis.document;
                return wrapNode(t);
              }
              function wrapEvent(he) {
                return {
                  get type() { return he.getType(); },
                  get target() { return wrapTarget(he.getTarget()); },
                  get currentTarget() { return wrapTarget(he.getCurrentTarget()); },
                  get bubbles() { return he.getBubbles(); },
                  get cancelable() { return he.getCancelable(); },
                  get defaultPrevented() { return he.getDefaultPrevented(); },
                  get eventPhase() { return he.getEventPhase(); },
                  get clientX() { return he.getClientX(); },
                  get clientY() { return he.getClientY(); },
                  get button() { return he.getButton(); },
                  get key() { return he.getKey(); },
                  get code() { return he.getCode(); },
                  get ctrlKey() { return he.getCtrlKey(); },
                  get altKey() { return he.getAltKey(); },
                  get shiftKey() { return he.getShiftKey(); },
                  get metaKey() { return he.getMetaKey(); },
                  preventDefault() { he.preventDefault(); },
                  stopPropagation() { he.stopPropagation(); },
                  stopImmediatePropagation() { he.stopImmediatePropagation(); },
                  __hostEvent: he,
                };
              }
              // リスナー登録の同一性管理（ファサードごとに保持する）
              function attachListenerApi(w, host) {
                const reg = new Map();
                w.addEventListener = function (type, fn, capture) {
                  const cap = !!capture;
                  const key = String(type) + '|' + cap;
                  let byKey = reg.get(fn);
                  if (!byKey) { byKey = new Map(); reg.set(fn, byKey); }
                  if (byKey.has(key)) return;
                  const closure = function (hostEv) { fn(wrapEvent(hostEv)); };
                  byKey.set(key, closure);
                  host.addEventListener(String(type), closure, cap);
                };
                w.removeEventListener = function (type, fn, capture) {
                  const cap = !!capture;
                  const key = String(type) + '|' + cap;
                  const byKey = reg.get(fn);
                  if (!byKey || !byKey.has(key)) return;
                  host.removeEventListener(String(type), byKey.get(key), cap);
                  byKey.delete(key);
                };
                w.dispatchEvent = function (ev) { return host.dispatchEvent(ev.__hostEvent); };
              }
              function wrapNode(h) {
                if (h === null || h === undefined) return null;
                const id = h.getBindingId();
                const ref = cache.get(id);
                if (ref) {
                  const existing = ref.deref();
                  if (existing) return existing;
                  cache.delete(id);
                }
                let w;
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
                attachListenerApi(w, h);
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
                  w.focus = function () { h.focus(); };
                  w.blur = function () { h.blur(); };
                  w.querySelector = function (s) { return wrapNode(h.querySelector(s)); };
                  w.querySelectorAll = function (s) { return wrapAll(h.querySelectorAll(s)); };
                }
                cache.set(id, weakHold(w));
                registry.register(w, id);
                return w;
              }
              const documentFacade = {
                createElement(t) { return wrapNode(hostDoc.createElement(t)); },
                createTextNode(t) { return wrapNode(hostDoc.createTextNode(t)); },
                get documentElement() { return wrapNode(hostDoc.getDocumentElement()); },
                get body() { return wrapNode(hostDoc.getBody()); },
                getElementById(id) { return wrapNode(hostDoc.getElementById(id)); },
                get activeElement() { return wrapNode(hostDoc.getActiveElement()); },
                querySelector(s) { return wrapNode(hostDoc.querySelector(s)); },
                querySelectorAll(s) { return wrapAll(hostDoc.querySelectorAll(s)); },
              };
              attachListenerApi(documentFacade, hostDoc);
              globalThis.document = documentFacade;
              // --- Phase 5: タイマーと Event コンストラクタ ---
              globalThis.setTimeout = function (cb, ms) { return hostTimers.setTimeout(cb, ms === undefined ? 0 : Number(ms)); };
              globalThis.setInterval = function (cb, ms) { return hostTimers.setInterval(cb, ms === undefined ? 0 : Number(ms)); };
              globalThis.clearTimeout = function (id) { hostTimers.clearTimeout(id); };
              globalThis.clearInterval = function (id) { hostTimers.clearInterval(id); };
              globalThis.requestAnimationFrame = function (cb) { return hostRaf.requestAnimationFrame(cb); };
              globalThis.cancelAnimationFrame = function (id) { hostRaf.cancelAnimationFrame(id); };
              // --- Step 8: Fetch ---
              globalThis.fetch = function (input, init) {
                const url = String(input);
                const method = init && init.method ? String(init.method) : 'GET';
                return new Promise(function (resolve, reject) {
                  hostFetch.start(url, method,
                    function (hostResponse) { resolve(wrapResponse(hostResponse)); },
                    function (message) { reject(new TypeError(String(message))); });
                });
              };
              function wrapResponse(hr) {
                return {
                  get status() { return hr.getStatus(); },
                  get statusText() { return hr.getStatusText(); },
                  get ok() { return hr.isOk(); },
                  get url() { return hr.getUrl(); },
                  headers: {
                    get(name) { return hr.getHeader(String(name)); },
                  },
                  text() { return Promise.resolve(hr.getBodyText()); },
                  json() { return this.text().then(function (t) { return JSON.parse(t); }); },
                };
              }
              globalThis.Event = class Event {
                constructor(type, options) {
                  const o = options || {};
                  Object.defineProperty(this, '__hostEvent', {
                    value: hostEvents.create(String(type), !!o.bubbles, !!o.cancelable),
                  });
                }
                get type() { return this.__hostEvent.getType(); }
                get target() { return wrapTarget(this.__hostEvent.getTarget()); }
                get currentTarget() { return wrapTarget(this.__hostEvent.getCurrentTarget()); }
                get bubbles() { return this.__hostEvent.getBubbles(); }
                get cancelable() { return this.__hostEvent.getCancelable(); }
                get defaultPrevented() { return this.__hostEvent.getDefaultPrevented(); }
                get eventPhase() { return this.__hostEvent.getEventPhase(); }
                get clientX() { return this.__hostEvent.getClientX(); }
                get clientY() { return this.__hostEvent.getClientY(); }
                get button() { return this.__hostEvent.getButton(); }
                get key() { return this.__hostEvent.getKey(); }
                get code() { return this.__hostEvent.getCode(); }
                get ctrlKey() { return this.__hostEvent.getCtrlKey(); }
                get altKey() { return this.__hostEvent.getAltKey(); }
                get shiftKey() { return this.__hostEvent.getShiftKey(); }
                get metaKey() { return this.__hostEvent.getMetaKey(); }
                preventDefault() { this.__hostEvent.preventDefault(); }
                stopPropagation() { this.__hostEvent.stopPropagation(); }
                stopImmediatePropagation() { this.__hostEvent.stopImmediatePropagation(); }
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
            try {
                this.jsDocument = new JsDocument(this, context);
                Value bindings = this.context.getBindings("js");
                bindings.putMember("__jbk_document__", jsDocument);
                bindings.putMember("__jbk_timers__", new JsTimers(this));
                bindings.putMember("__jbk_raf__", new JsAnimationFrame(this));
                bindings.putMember("__jbk_fetch__", new JsFetch(this));
                bindings.putMember("__jbk_events__", new JsEventFactory(this));
                bindings.putMember("console", new JsConsole(this, consoleListener));
                // window はグローバル自身を指す（Web の慣例に合わせる最小限の形）
                this.context.eval("js", "globalThis.window = globalThis;");
                // HostAccess はメソッド名でしかメンバーを公開しないため、
                // プロパティ形式（document.body、el.textContent 等）の DOM API は
                // ブートストラップ JS でファサードとして定義する
                this.context.eval("js", BOOTSTRAP_JS);
                bindings.removeMember("__jbk_document__");
                bindings.removeMember("__jbk_timers__");
                bindings.removeMember("__jbk_raf__");
                bindings.removeMember("__jbk_fetch__");
                bindings.removeMember("__jbk_events__");
            } catch (RuntimeException e) {
                // 初期化途中の失敗で Context を残さない（Issue #6）。
                // Page 側にも登録されないため、ここで解放しないと回収されない。
                try {
                    this.context.close(true);
                } catch (RuntimeException ignored) {
                    // 解放時の失敗は元の例外に隠す
                }
                this.context = null;
                closed = true;
                throw e;
            }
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
            // Phase 5: この Realm が登録したタイマーとリスナーをすべて解除し、
            // 破棄済み Realm の Value が DOM や Scheduler に残らないようにする
            if (pageContext != null) {
                pageContext.getJsHostBridge().ifPresent(bridge -> {
                    for (Long id : java.util.List.copyOf(timerCallbacks.keySet())) {
                        try {
                            bridge.cancelTimer(id);
                        } catch (RuntimeException ignored) {
                            // 世代が変わっている場合は既に無効
                        }
                    }
                });
            }
            timerCallbacks.clear();
            if (pageContext != null) {
                pageContext.getJsHostBridge().ifPresent(bridge -> {
                    for (Long id : java.util.List.copyOf(animationFrameCallbacks.keySet())) {
                        try {
                            bridge.cancelAnimationFrame(id);
                        } catch (RuntimeException ignored) {
                            // 世代が変わっている場合は既に無効
                        }
                    }
                });
            }
            animationFrameCallbacks.clear();
            for (var reg : jsListeners) {
                try {
                    reg.node().removeEventListener(reg.type(), reg.wrapper(), reg.capture());
                } catch (RuntimeException ignored) {
                    // ノード側の状態に依存せず解除を試みる
                }
            }
            jsListeners.clear();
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

    /** Node に対応する安定した binding ID を返す（同一 Node には常に同じ ID）。 */
    long bindingId(Node node) {
        synchronized (lock) {
            Long id = bindingIds.get(node);
            if (id == null) {
                id = ++nextBindingId;
                bindingIds.put(node, id);
            }
            return id;
        }
    }

    /**
     * Node に対応するラッパーを返す。生存している間は同一 Node に同一ラッパーを返す。
     * ラッパーが GC された後は新しいラッパーが作られうるが、JS 側の同一性は
     * binding ID で保たれるため問題にならない。
     */
    JsNode wrap(Node node) {
        if (node instanceof Document) {
            throw new IllegalArgumentException("Document is wrapped by JsDocument, not JsNode");
        }
        synchronized (lock) {
            var ref = wrapperCache.get(node);
            JsNode cached = ref == null ? null : ref.get();
            if (cached != null) return cached;
            JsNode wrapper = node instanceof Element element
                    ? new JsElement(this, element)
                    : new JsNode(this, node);
            wrapperCache.put(node, new java.lang.ref.WeakReference<>(wrapper));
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
