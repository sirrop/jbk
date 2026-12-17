package com.github.jbk.html.parser;

import com.github.jbk.dom.DocumentImpl;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * コードレビュー指摘（自己終了タグ）の再現・回帰テスト。
 * HTML 名前空間では自己終了スラッシュは無視される（HTML Living Standard）。
 */
class SelfClosingTagTest {

    @Test
    void divSelfClosingSlashIsIgnored() {
        DocumentImpl doc = new HtmlParser().parse("<div/>Hello");
        assertEquals("Hello", doc.querySelector("div").getTextContent());
    }

    @Test
    void nestedContentAfterSelfClosingSyntax() {
        DocumentImpl doc = new HtmlParser().parse("<div/><p>inside</p>");
        assertEquals("inside", doc.querySelector("div > p").getTextContent());
    }

    @Test
    void voidElementsStillDoNotNest() {
        DocumentImpl doc = new HtmlParser().parse("<div><br/>after</div>");
        assertEquals("after", doc.querySelector("div").getTextContent());
        assertEquals(0, doc.querySelector("br").getChildNodes().getLength());
    }
}
