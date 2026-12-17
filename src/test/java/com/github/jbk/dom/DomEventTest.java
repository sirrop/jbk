package com.github.jbk.dom;

import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Phase 5 Step 2: DOM イベント伝播の単体テスト。 */
class DomEventTest {

    private DocumentImpl doc() {
        return new HtmlParser().parse(
                "<body><div id=\"outer\"><p id=\"inner\">x</p></div></body>");
    }

    @Test
    void captureTargetBubbleOrder() {
        DocumentImpl doc = doc();
        Element outer = doc.getElementById("outer");
        Element inner = doc.getElementById("inner");
        List<String> order = new ArrayList<>();
        doc.addEventListener("click", e -> order.add("doc-capture"), true);
        doc.addEventListener("click", e -> order.add("doc-bubble"));
        outer.addEventListener("click", e -> order.add("outer-capture"), true);
        outer.addEventListener("click", e -> order.add("outer-bubble"));
        inner.addEventListener("click", e -> order.add("inner-bubble"));
        inner.addEventListener("click", e -> order.add("inner-capture"), true);

        inner.dispatchEvent(new Event("click", true, true));
        assertEquals(List.of("doc-capture", "outer-capture",
                "inner-capture", "inner-bubble", // target では capture → non-capture（Issue #12）
                "outer-bubble", "doc-bubble"), order);
    }

    @Test
    void redispatchResetsStopFlagsButNotDefaultPrevented() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        List<String> calls = new ArrayList<>();
        boolean[] first = {true};
        inner.addEventListener("click", e -> {
            if (first[0]) {
                e.stopPropagation();
                e.preventDefault();
            }
        });
        doc.addEventListener("click", e -> calls.add("doc"));
        Event event = new Event("click", true, true);
        inner.dispatchEvent(event);
        assertEquals(List.of(), calls); // 1 回目は伝播停止
        first[0] = false;
        boolean notPrevented = inner.dispatchEvent(event); // 同じ Event を再 dispatch
        assertEquals(List.of("doc"), calls, "2 回目は伝播停止フラグが解除されていること");
        assertFalse(notPrevented, "defaultPrevented はリセットされないこと");
    }

    @Test
    void listenerRemovedDuringDispatchIsNotInvoked() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        List<String> calls = new ArrayList<>();
        EventListener second = e -> calls.add("second");
        inner.addEventListener("click", e -> {
            calls.add("first");
            inner.removeEventListener("click", second);
        });
        inner.addEventListener("click", second);
        inner.dispatchEvent(new Event("click"));
        assertEquals(List.of("first"), calls,
                "dispatch 中に削除されたリスナーは実行されないこと（Issue #13）");
    }

    @Test
    void nonBubblingEventSkipsBubblePhase() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        List<String> order = new ArrayList<>();
        doc.addEventListener("focus", e -> order.add("doc-capture"), true);
        doc.addEventListener("focus", e -> order.add("doc-bubble"));
        inner.dispatchEvent(new Event("focus", false, false));
        assertEquals(List.of("doc-capture"), order);
    }

    @Test
    void stopPropagationAndImmediate() {
        DocumentImpl doc = doc();
        Element outer = doc.getElementById("outer");
        Element inner = doc.getElementById("inner");
        List<String> order = new ArrayList<>();
        outer.addEventListener("click", e -> {
            order.add("outer");
            e.stopPropagation();
        });
        doc.addEventListener("click", e -> order.add("doc"));
        inner.dispatchEvent(new Event("click", true, false));
        assertEquals(List.of("outer"), order);

        order.clear();
        inner.addEventListener("click", e -> {
            order.add("first");
            e.stopImmediatePropagation();
        });
        inner.addEventListener("click", e -> order.add("second"));
        inner.dispatchEvent(new Event("click", true, false));
        assertEquals(List.of("first"), order);
    }

    @Test
    void preventDefaultOnlyWhenCancelable() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        inner.addEventListener("click", Event::preventDefault);
        assertFalse(inner.dispatchEvent(new Event("click", true, true)));
        assertTrue(inner.dispatchEvent(new Event("click", true, false)),
                "cancelable でない場合は preventDefault が効かない");
    }

    @Test
    void onceAndRemoveAndDuplicate() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        List<String> calls = new ArrayList<>();
        EventListener once = e -> calls.add("once");
        inner.addOnceEventListener("click", once, false);
        inner.dispatchEvent(new Event("click"));
        inner.dispatchEvent(new Event("click"));
        assertEquals(List.of("once"), calls);

        EventListener normal = e -> calls.add("normal");
        inner.addEventListener("click", normal);
        inner.addEventListener("click", normal); // 重複登録は無視
        inner.dispatchEvent(new Event("click"));
        assertEquals(List.of("once", "normal"), calls);
        inner.removeEventListener("click", normal);
        inner.dispatchEvent(new Event("click"));
        assertEquals(List.of("once", "normal"), calls);
    }

    @Test
    void listenerExceptionContinuesAndRethrows() {
        DocumentImpl doc = doc();
        Element inner = doc.getElementById("inner");
        List<String> calls = new ArrayList<>();
        inner.addEventListener("click", e -> {
            throw new RuntimeException("listener boom");
        });
        inner.addEventListener("click", e -> calls.add("after"));
        EventDispatchException ex = assertThrows(EventDispatchException.class,
                () -> inner.dispatchEvent(new Event("click")));
        assertEquals(List.of("after"), calls);
        assertEquals("listener boom", ex.getCause().getMessage());
    }

    @Test
    void targetAndCurrentTarget() {
        DocumentImpl doc = doc();
        Element outer = doc.getElementById("outer");
        Element inner = doc.getElementById("inner");
        List<String> seen = new ArrayList<>();
        outer.addEventListener("click", e -> seen.add(
                "target=" + ((Element) e.getTarget()).getId()
                        + ",current=" + ((Element) e.getCurrentTarget()).getId()
                        + ",phase=" + e.getEventPhase()));
        inner.dispatchEvent(new Event("click", true, false));
        assertEquals(List.of("target=inner,current=outer,phase=3"), seen);
    }
}
