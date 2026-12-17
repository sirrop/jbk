package com.github.jbk.css.selector;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.dom.Element;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Selector の単体テスト（仕様書 7.3 の Phase 2 対応範囲）。 */
class SelectorTest {

    private final DocumentImpl doc = new HtmlParser().parse("""
            <div id="app" class="container main">
              <p class="lead">first</p>
              <section data-kind="sub">
                <p>second</p>
              </section>
              <p>third</p>
              <a href="https://example.com/page">link</a>
            </div>
            """);

    @Test
    void typeClassId() {
        assertEquals(3, doc.querySelectorAll("p").size());
        assertEquals(1, doc.querySelectorAll(".lead").size());
        assertEquals("app", doc.querySelector("#app").getId());
        assertEquals(1, doc.querySelectorAll("div.container.main").size());
        // html, head, body, div, p, section, p, p, a の 9 要素
        assertEquals(9, doc.querySelectorAll("*").size());
    }

    @Test
    void descendantAndChild() {
        assertEquals(3, doc.querySelectorAll("#app p").size());
        assertEquals(2, doc.querySelectorAll("#app > p").size());
        assertEquals(1, doc.querySelectorAll("section > p").size());
    }

    @Test
    void siblingCombinators() {
        assertEquals(1, doc.querySelectorAll("section + p").size());
        // .lead の後続兄弟で p なのは "third" のみ（"second" は section の子）
        assertEquals(1, doc.querySelectorAll(".lead ~ p").size());
    }

    @Test
    void attributeSelectors() {
        assertEquals(1, doc.querySelectorAll("[data-kind]").size());
        assertEquals(1, doc.querySelectorAll("[data-kind=\"sub\"]").size());
        assertEquals(1, doc.querySelectorAll("a[href^=\"https://\"]").size());
        assertEquals(1, doc.querySelectorAll("a[href$=\"page\"]").size());
        assertEquals(0, doc.querySelectorAll("[data-kind=\"other\"]").size());
    }

    @Test
    void selectorList() {
        assertEquals(2, doc.querySelectorAll("section, a").size());
    }

    @Test
    void querySelectorReturnsFirstInDocumentOrder() {
        Element first = doc.querySelector("p");
        assertEquals("first", first.getTextContent());
        assertNull(doc.querySelector("table"));
    }

    @Test
    void unsupportedPseudoClassIsExplicit() {
        // :hover 等の未対応擬似クラスは独自挙動にせず例外で明示する
        assertThrows(IllegalArgumentException.class, () -> doc.querySelectorAll("p:hover"));
    }
}
