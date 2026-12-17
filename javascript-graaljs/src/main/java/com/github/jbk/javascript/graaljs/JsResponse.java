package com.github.jbk.javascript.graaljs;

import com.github.jbk.javascript.JsHostBridge;
import org.graalvm.polyglot.HostAccess;

/** Fetch の Response のホスト表現（Phase 5 Step 8）。本文は全量を保持する。 */
public final class JsResponse {

    private final int status;
    private final String statusText;
    private final String url;
    private final java.util.Map<String, String> headers;
    private final String body;

    JsResponse(JsHostBridge.FetchResult result, String url) {
        this.status = result.status();
        this.statusText = result.statusText();
        this.url = url;
        this.headers = result.headers();
        this.body = result.body();
    }

    @HostAccess.Export
    public int getStatus() {
        return status;
    }

    @HostAccess.Export
    public String getStatusText() {
        return statusText;
    }

    @HostAccess.Export
    public boolean isOk() {
        return status >= 200 && status < 300;
    }

    @HostAccess.Export
    public String getUrl() {
        return url;
    }

    @HostAccess.Export
    public String getBodyText() {
        return body;
    }

    @HostAccess.Export
    public Object getHeader(String name) {
        for (var entry : headers.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return null;
    }
}
