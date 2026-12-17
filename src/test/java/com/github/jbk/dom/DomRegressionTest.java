package com.github.jbk.dom;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * コードレビュー指摘（DOM 基本操作の標準準拠）の再現・回帰テスト。
 * DOM Standard の pre-insert / replace の帰結を検証する。
 */
class DomRegressionTest {

    @Test
    void insertBeforeSelfIsNoOp() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        Element a = doc.createElement("a");
        Element b = doc.createElement("b");
        div.appendChild(a);
        div.appendChild(b);

        div.insertBefore(a, a);

        assertEquals(2, div.getChildNodes().getLength());
        assertSame(a, div.getChildNodes().item(0));
        assertSame(b, div.getChildNodes().item(1));
    }

    @Test
    void replaceChildSelfIsNoOp() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        Element a = doc.createElement("a");
        div.appendChild(a);

        Node returned = div.replaceChild(a, a);

        assertSame(a, returned);
        assertEquals(1, div.getChildNodes().getLength());
        assertSame(div, a.getParentNode());
    }

    @Test
    void insertBeforeMovesExistingChild() {
        DocumentImpl doc = new DocumentImpl();
        Element div = doc.createElement("div");
        Element a = doc.createElement("a");
        Element b = doc.createElement("b");
        Element c = doc.createElement("c");
        div.appendChild(a);
        div.appendChild(b);
        div.appendChild(c);

        div.insertBefore(c, a);

        assertSame(c, div.getChildNodes().item(0));
        assertSame(a, div.getChildNodes().item(1));
        assertSame(b, div.getChildNodes().item(2));
    }

    @Test
    void documentRejectsSecondElement() {
        DocumentImpl doc = new DocumentImpl();
        doc.appendChild(doc.createElement("html"));
        assertThrows(IllegalArgumentException.class,
                () -> doc.appendChild(doc.createElement("html")));
    }

    @Test
    void documentRejectsTextNode() {
        DocumentImpl doc = new DocumentImpl();
        assertThrows(IllegalArgumentException.class,
                () -> doc.appendChild(doc.createTextNode("text")));
    }

    @Test
    void textNodeCannotHaveChildren() {
        DocumentImpl doc = new DocumentImpl();
        Text text = doc.createTextNode("t");
        assertThrows(IllegalStateException.class,
                () -> text.appendChild(doc.createElement("b")));
    }

    @Test
    void ownerDocumentIsAdoptedForWholeSubtree() {
        DocumentImpl doc1 = new DocumentImpl();
        Element subtree = doc1.createElement("div");
        Element child = doc1.createElement("p");
        Element grandChild = doc1.createElement("span");
        child.appendChild(grandChild);
        subtree.appendChild(child);

        DocumentImpl doc2 = new DocumentImpl();
        Element host = doc2.createElement("section");
        host.appendChild(subtree);

        assertSame(doc2, subtree.getOwnerDocument());
        assertSame(doc2, child.getOwnerDocument());
        assertSame(doc2, grandChild.getOwnerDocument());
    }
}
