package com.github.jbk.core;

import com.github.jbk.rendering.Canvas;
import com.github.jbk.rendering.DisplayList;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration Test: Runtime 経由のページロードで
 * Rendering Pipeline が走り、Host の Renderer へ DisplayList が渡ること。
 */
class RenderingIntegrationTest {

    @Test
    void pageLoadDeliversDisplayListToHostRenderer() throws Exception {
        AtomicReference<DisplayList> received = new AtomicReference<>();
        Canvas canvas = new Canvas() {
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
        Runtime runtime = new Runtime(RuntimeConfiguration.builder(canvas)
                .renderer((c, displayList) -> received.set(displayList))
                .build());
        runtime.start();
        try {
            JbkPage page = runtime.createPage();
            page.load("<style>body { margin: 0; } div { background: red; }</style>"
                    + "<div>Rendered text</div>");

            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline) {
                if (page.getState() == PageState.READY && received.get() != null) break;
                Thread.sleep(10);
            }
            assertEquals(PageState.READY, page.getState());
            DisplayList displayList = received.get();
            assertTrue(displayList != null && !displayList.isEmpty(),
                    "DisplayList が Renderer へ渡ること");
            assertTrue(displayList.commands().stream().anyMatch(c ->
                    c instanceof DisplayList.DrawCommand.DrawText text
                            && text.text().equals("Rendered text")));
        } finally {
            runtime.stop();
        }
    }
}
