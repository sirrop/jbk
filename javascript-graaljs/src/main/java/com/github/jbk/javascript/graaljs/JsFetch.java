package com.github.jbk.javascript.graaljs;

import com.github.jbk.javascript.JsHostBridge;
import org.graalvm.polyglot.HostAccess;
import org.graalvm.polyglot.Value;

/**
 * fetch() のホスト実装（Phase 5 Step 8）。
 * 相対 URL の解決とブリッジへの委譲を行い、完了を Promise の
 * resolve / reject コールバックへつなぐ。
 */
public final class JsFetch {

    private final GraalJavaScriptEngine engine;

    JsFetch(GraalJavaScriptEngine engine) {
        this.engine = engine;
    }

    @HostAccess.Export
    public void start(String url, String method, Value resolve, Value reject) {
        engine.checkRealmOpen();
        String resolved = resolveUrl(url);
        if (resolved == null) {
            reject.executeVoid("Cannot resolve relative URL without a base: " + url);
            return;
        }
        JsHostBridge bridge;
        try {
            bridge = engine.requireBridgeForFetch();
        } catch (IllegalStateException e) {
            reject.executeVoid(e.getMessage());
            return;
        }
        bridge.fetch(new JsHostBridge.FetchRequest(resolved, method), result -> {
            if (engine.isClosed()) return;
            if (result.isSuccess()) {
                resolve.executeVoid(new JsResponse(result, resolved));
            } else {
                reject.executeVoid(result.error());
            }
        });
    }

    /** Page の現在位置を基底に相対 URL を解決する。解決できなければ null。 */
    private String resolveUrl(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            if (uri.isAbsolute()) {
                return url;
            }
            var location = engine.pageLocation();
            if (location.isEmpty()) {
                return null;
            }
            return location.get().resolve(uri).toString();
        } catch (RuntimeException e) {
            return null;
        }
    }
}
