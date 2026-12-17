package com.github.jbk.css.selector;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 擬似クラスの単体テスト（仕様書 7.3、Phase 3 で対応）。 */
class PseudoSelectorTest {

    private final DocumentImpl doc = new HtmlParser().parse("""
            <ul id="list">
              <li>one</li>
              <li class="skip">two</li>
              <li>three</li>
              <li>four</li>
            </ul>
            """);

    @Test
    void root() {
        assertEquals("HTML", doc.querySelector(":root").getTagName());
    }

    @Test
    void firstAndLastChild() {
        assertEquals("one", doc.querySelector("li:first-child").getTextContent());
        assertEquals("four", doc.querySelector("li:last-child").getTextContent());
    }

    @Test
    void nthChild() {
        assertEquals("two", doc.querySelector("li:nth-child(2)").getTextContent());
        assertEquals(2, doc.querySelectorAll("li:nth-child(odd)").size());
        assertEquals(2, doc.querySelectorAll("li:nth-child(even)").size());
        assertEquals(2, doc.querySelectorAll("li:nth-child(2n)").size());
        assertEquals(3, doc.querySelectorAll("li:nth-child(-n+3)").size());
        assertEquals(4, doc.querySelectorAll("li:nth-child(n)").size());
    }

    @Test
    void notIsWhere() {
        assertEquals(3, doc.querySelectorAll("li:not(.skip)").size());
        assertEquals(1, doc.querySelectorAll("li:is(.skip)").size());
        assertEquals(4, doc.querySelectorAll("li:where(.skip, :first-child, :nth-child(3), :last-child)").size());
    }
}
