package com.github.jbk.core;

import com.github.jbk.event.Events;
import com.github.jbk.rendering.Canvas;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * コードレビュー指摘（Page の非同期 I/O とセキュリティ）の再現・回帰テスト。
 *
 * <ul>
 *   <li>低速なネットワーク取得中も Runtime のイベント処理が止まらないこと</li>
 *   <li>許可されていないスキームは FAILED になること</li>
 *   <li>レスポンスサイズ上限を超えると FAILED になること</li>
 * </ul>
 */
class PageAsyncLoadTest {

    private Canvas testCanvas() {
        return new Canvas() {
            @Override
            public int getWidth() {
                return 800;
            }

            @Override
            public int getHeight() {
                return 600;
            }

            @Override
            public void invalidate() {
            }
        };
    }

    private void awaitState(JbkPage page, PageState expected, long seconds) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (System.nanoTime() < deadline) {
            if (page.getState() == expected) return;
            Thread.sleep(10);
        }
        assertEquals(expected, page.getState());
    }

    /**
     * http: の取得を「1.5 秒かかる遅いストリーム」に差し替える。
     * この開発サンドボックスでは loopback TCP が制限され実 HTTP が不安定なため、
     * プロトコルハンドラで遅延 I/O を再現する（取得経路・非同期性は実物と同じ）。
     */
    @org.junit.jupiter.api.BeforeAll
    static void installSlowHttpHandler() {
        try {
            java.net.URL.setURLStreamHandlerFactory(protocol -> {
                if (!protocol.equals("http")) return null;
                return new java.net.URLStreamHandler() {
                    @Override
                    protected java.net.URLConnection openConnection(java.net.URL url) {
                        return new java.net.URLConnection(url) {
                            @Override
                            public void connect() {
                            }

                            @Override
                            public java.io.InputStream getInputStream() throws java.io.IOException {
                                try {
                                    Thread.sleep(1500);
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    throw new java.io.IOException("interrupted", e);
                                }
                                return new java.io.ByteArrayInputStream(
                                        "<p>slow</p>".getBytes(StandardCharsets.UTF_8));
                            }

                            @Override
                            public String getContentType() {
                                return "text/html; charset=UTF-8";
                            }
                        };
                    }
                };
            });
        } catch (Error alreadySet) {
            // ファクトリ設定済みの場合はそのまま使う
        }
    }

    @Test
    void slowNetworkDoesNotBlockEventLoop() throws Exception {
        CountDownLatch eventHandled = new CountDownLatch(1);
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas())
                .eventHandler(event -> eventHandled.countDown())
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load(URI.create("http://slow.test/slow"));
            // 取得の完了（約1.5秒）を待たずにイベントが処理されること
            runtime.eventQueue().offer(new Events.CustomEvent("ping", java.util.Map.of()));
            assertTrue(eventHandled.await(1, TimeUnit.SECONDS),
                    "取得中もイベントループが応答すること");
            awaitState(page, PageState.READY, 5);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void unsupportedSchemeFails() throws Exception {
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas()).build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load(URI.create("ftp://127.0.0.1/resource"));
            awaitState(page, PageState.FAILED, 5);
        } finally {
            runtime.stop();
        }
    }

    @Test
    void oversizedContentFails() throws Exception {
        // サイズ上限の検証は file: スキームで行う
        // （この開発サンドボックスでは loopback TCP が制限され HTTP が不安定なため。
        //  取得経路はスキームによらず共通の読み取り処理を通る）
        java.nio.file.Path file = java.nio.file.Files.createTempFile("jbk-big", ".html");
        try {
            byte[] chunk = new byte[8192];
            java.util.Arrays.fill(chunk, (byte) 'a');
            try (OutputStream out = java.nio.file.Files.newOutputStream(file)) {
                int remaining = Page.MAX_CONTENT_BYTES + 1024;
                while (remaining > 0) {
                    int n = Math.min(remaining, chunk.length);
                    out.write(chunk, 0, n);
                    remaining -= n;
                }
            }
            AtomicReference<Throwable> error = new AtomicReference<>();
            Runtime runtime = new Runtime(RuntimeConfiguration.builder(testCanvas())
                    .errorHandler(error::set)
                    .build());
            runtime.start();
            try {
                JbkPage page = runtime.createPage();
                page.load(file.toUri());
                awaitState(page, PageState.FAILED, 10);
                assertTrue(error.get() != null
                        && String.valueOf(error.get().getMessage()).contains("size limit"),
                        "サイズ上限エラーが報告されること: " + error.get());
            } finally {
                runtime.stop();
            }
        } finally {
            java.nio.file.Files.deleteIfExists(file);
        }
    }
}
