package com.github.jbk.dom;

import com.github.jbk.html.parser.HtmlParser;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** DOM の単体テスト（WPT dom/nodes の観点を参考にした最小サブセット）。 */
class DomTest {

    @Test
    void createAndAppend() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        div.setAttribute("id", "app");
        Element p = doc.createElement("p");
        p.setTextContent("Hello JBK");
        div.appendChild(p);

        assertEquals(div, p.getParentNode());
        assertEquals(p, div.getFirstChild());
        assertEquals("Hello JBK", div.getTextContent());
        assertEquals("DIV", div.getTagName());
    }

    @Test
    void appendMovesNodeFromOldParent() {
        DocumentImpl doc = new DocumentImpl();
        Element a = doc.createElement("div");
        Element b = doc.createElement("div");
        Element child = doc.createElement("span");
        a.appendChild(child);
        b.appendChild(child);
        assertEquals(0, a.getChildNodes().getLength());
        assertEquals(b, child.getParentNode());
    }

    @Test
    void removeAndReplace() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        Element old = doc.createElement("p");
        Element replacement = doc.createElement("span");
        div.appendChild(old);
        div.replaceChild(replacement, old);
        assertEquals(replacement, div.getFirstChild());
        assertNull(old.getParentNode());
        div.removeChild(replacement);
        assertEquals(0, div.getChildNodes().getLength());
        assertThrows(IllegalArgumentException.class, () -> div.removeChild(replacement));
    }

    @Test
    void documentFragmentChildrenAreMoved() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        DocumentFragment fragment = doc.createDocumentFragment();
        fragment.appendChild(doc.createElement("p"));
        fragment.appendChild(doc.createElement("p"));
        div.appendChild(fragment);
        assertEquals(2, div.getChildNodes().getLength());
        assertEquals(0, fragment.getChildNodes().getLength());
    }

    @Test
    void attributesIdAndClass() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        div.setId("main");
        div.setClassName("a b");
        assertEquals("main", div.getAttribute("id"));
        assertTrue(div.hasAttribute("class"));
        div.removeAttribute("class");
        assertEquals("", div.getClassName());
    }

    @Test
    void textContentSetReplacesChildren() {
        DocumentImpl doc = new HtmlParser().parse("<div><p>a</p><p>b</p></div>");
        Element div = doc.querySelector("div");
        div.setTextContent("only text");
        assertEquals(1, div.getChildNodes().getLength());
        assertEquals("only text", div.getTextContent());
    }

    @Test
    void getElementByIdAndTagName() {
        DocumentImpl doc = new HtmlParser().parse(
                "<div id=\"x\"><p>1</p><p>2</p></div>");
        assertNotNull(doc.getElementById("x"));
        assertNull(doc.getElementById("missing"));
        assertEquals(2, doc.getElementsByTagName("p").getLength());
    }

    @Test
    void innerHtmlRoundTrip() {
        DocumentImpl doc = new HtmlParser().parse("<div id=\"a\"><p class=\"t\">x &amp; y</p><br></div>");
        Element div = doc.getElementById("a");
        assertEquals("<p class=\"t\">x &amp; y</p><br>", div.getInnerHTML());
    }

    @Test
    void innerHtmlSetterParsesFragment() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        ((ElementImpl) div).setInnerHTML("<span>one</span><span>two</span>");
        assertEquals(2, div.getChildren().size());
        assertEquals("two", div.getChildren().get(1).getTextContent());
    }

    @Test
    void cycleInsertionIsRejected() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        Element child = doc.createElement("p");
        div.appendChild(child);
        assertThrows(IllegalArgumentException.class, () -> child.appendChild(div));
    }

    @Test
    void siblingNavigation() {
        DocumentImpl doc = new HtmlParser().parse("<div><p>1</p><p>2</p></div>");
        List<Element> ps = doc.querySelectorAll("p");
        assertEquals(ps.get(1), ps.get(0).getNextSibling());
        assertEquals(ps.get(0), ps.get(1).getPreviousSibling());
    }
}
