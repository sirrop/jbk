package com.github.jbk.html.parser;

import com.github.jbk.dom.DocumentImpl;
import com.github.jbk.dom.Element;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tree Construction の単体テスト。
 * 観点は WPT html/syntax/parsing および html5lib-tests の
 * tree-construction 系ケースを参考にした JBK の最小サブセット。
 */
class HtmlParserTest {

    private DocumentImpl parse(String html) {
        return new HtmlParser().parse(html);
    }

    @Test
    void specSampleDocument() {
        // 仕様書 Phase 2 の受け入れ条件サンプル
        DocumentImpl doc = parse("""
                <!DOCTYPE html>
                <html>
                <body>
                  <div id="app">
                    <p>Hello JBK</p>
                  </div>
                </body>
                </html>
                """);
        assertNotNull(doc.getDoctype());
        assertEquals("html", doc.getDoctype().getName());
        Element app = doc.getElementById("app");
        assertNotNull(app);
        assertEquals("DIV", app.getTagName());
        Element p = app.getChildren().get(0);
        assertEquals("Hello JBK", p.getTextContent());
    }

    @Test
    void impliedHtmlHeadBody() {
        DocumentImpl doc = parse("<p>hi</p>");
        assertNotNull(doc.getDocumentElement());
        assertNotNull(doc.getHead());
        assertNotNull(doc.getBody());
        assertEquals("hi", doc.getBody().getTextContent());
    }

    @Test
    void titleGoesToHead() {
        DocumentImpl doc = parse("<title>T</title><p>body text</p>");
        assertEquals("T", doc.getHead().getChildren().get(0).getTextContent());
        assertEquals("body text", doc.getBody().getTextContent().trim());
    }

    @Test
    void voidElementsHaveNoChildren() {
        DocumentImpl doc = parse("<p>a<br>b</p><img src=\"x.png\">");
        Element p = doc.querySelector("p");
        assertEquals("ab", p.getTextContent());
        Element img = doc.querySelector("img");
        assertEquals("x.png", img.getAttribute("src"));
        assertEquals(0, img.getChildNodes().getLength());
        // img が p の中に入っていないこと（void の後に兄弟として配置）
        assertEquals(doc.getBody(), img.getParentNode());
    }

    @Test
    void autoCloseParagraph() {
        DocumentImpl doc = parse("<p>one<p>two");
        assertEquals(2, doc.querySelectorAll("body > p").size());
        assertEquals("one", doc.querySelectorAll("p").get(0).getTextContent());
        assertEquals("two", doc.querySelectorAll("p").get(1).getTextContent());
    }

    @Test
    void autoCloseListItems() {
        DocumentImpl doc = parse("<ul><li>a<li>b<li>c</ul>");
        assertEquals(3, doc.querySelectorAll("li").size());
    }

    @Test
    void blockElementClosesParagraph() {
        DocumentImpl doc = parse("<p>text<div>block</div>");
        Element body = doc.getBody();
        assertEquals(2, body.getChildren().size());
        assertEquals("P", body.getChildren().get(0).getTagName());
        assertEquals("DIV", body.getChildren().get(1).getTagName());
    }

    @Test
    void misnestedTagsRecover() {
        DocumentImpl doc = parse("<b><i>text</b>after</i>");
        // </b> で i も閉じられ、"after" は body 直下のテキストになる
        assertEquals("textafter", doc.getBody().getTextContent());
        assertNotNull(doc.querySelector("b > i"));
    }

    @Test
    void unmatchedEndTagIsIgnored() {
        DocumentImpl doc = parse("<div>x</span>y</div>");
        assertEquals("xy", doc.querySelector("div").getTextContent());
    }

    @Test
    void endBrBecomesBr() {
        DocumentImpl doc = parse("<p>a</br>b</p>");
        assertNotNull(doc.querySelector("p > br"));
    }

    @Test
    void scriptContentIsNotParsedAsMarkup() {
        DocumentImpl doc = parse("<body><script>var s = \"<p>fake</p>\";</script></body>");
        assertNull(doc.querySelector("p"));
        assertEquals("var s = \"<p>fake</p>\";", doc.querySelector("script").getTextContent());
    }

    @Test
    void commentsArePreserved() {
        DocumentImpl doc = parse("<p>x</p><!-- note -->");
        String bodyHtml = doc.getBody().getInnerHTML();
        assertTrue(bodyHtml.contains("<!-- note -->"));
    }
}
